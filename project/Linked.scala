import scala.scalanative.build.Build
import scala.scalanative.build.BuildTarget
import scala.scalanative.build.Config
import scala.scalanative.build.Logger as NativeLogger
import scala.scalanative.build.Mode
import scala.scalanative.build.NativeConfig
import scala.scalanative.nir.Versions
import scala.scalanative.util.Scope

import java.util.concurrent.atomic.AtomicReference
import scala.concurrent.Await
import scala.concurrent.ExecutionContext
import scala.concurrent.duration.Duration
import scala.sys.process.Process

import sbt.*
import sbt.Keys.*
import snx.sbt.SNXImports.SNX

/** Programs as a consumer's release build links them from world's NIR. Each must run with its expected output, link no
  * `java.util.Formatter`, `java.math.BigInteger` or `java.util.regex` but a class the program admits, and reach no
  * more classes and methods after Scala Native's optimization, over the floor program's in the same run, than its
  * bounds. The counts follow the program on every toolchain, where a binary's bytes follow the host's clang, so bytes
  * are reported and never gated. The bounds are derived on [[Linked.derivedOn]]'s target and Scala Native version:
  * another target reports its counts and gates on the symbols alone, and another Scala Native version on that target
  * fails until the bounds are derived for it. The symbols are read with `nm`.
  */
object Linked:

  val linked =
    taskKey[Unit]("Link each program in release-full mode, run it, and check its symbols and its reach.")

  /** The target and the Scala Native version the bounds are derived on. */
  val derivedOn: (String, String) = ("linux-x86_64", "0.5.13")

  /** Classes and methods reachable after optimization, over the floor program's. */
  final case class Reach(classes: Int, methods: Int)

  object Reach:
    /** The bounds over a measured reach: each figure with a fifth more, rounded up, or at least 10 classes and 50
      * methods more.
      */
    def measured(classes: Int, methods: Int): Reach =
      Reach(classes + math.max((classes + 4) / 5, 10), methods + math.max((methods + 4) / 5, 50))

  /** A program by its main class, with its bounds over the floor program and the refused classes it admits: those it
    * links by design, through a dependency or a representation world chose (a quantity's exact ratio of `BigInt`s). It
    * still reports its count of every class.
    */
  final case class Program(main: String, bound: Reach, admits: List[String])

  object Program:
    /** A program that admits no refused class. */
    def apply(main: String, bound: Reach): Program = Program(main, bound, Nil)

  // A class a program must not link, with the library callers that bring it in, so a failure names the
  // path that reached it.
  final private case class Refused(name: String, callers: scala.util.matching.Regex)

  // String interpolation and `format`, a Range's description, and the HashSet node's `toString`.
  private val formatter = Refused(
    "java.util.Formatter",
    "StringOps.*format|java\\.lang\\.String.*format|Range.*(description|fail)|NumericRange|BitmapIndexedSetNode.*toString".r
  )

  // Scala's arbitrary-precision numbers, and ip4s's conversions through them.
  private val bigInteger = Refused("java.math.BigInteger", "scala\\.math\\.Big(Int|Decimal)|toBigInt|fromBigInt".r)

  // The regular-expression engine, which Scala Native's `String.split` and its kin reach whatever their
  // argument.
  private val regex = Refused("java.util.regex", "java\\.lang\\.String.*(split|matches|replace)|StringOps.*split|scala\\.util\\.matching".r)

  private val refused = List(formatter, bigInteger, regex)

  // Scala Native's own report of a link's reach at a stage; a link's last one after optimization is its reach.
  private val discovered = "Discovered (\\d+) classes and (\\d+) methods after optimization".r

  def apply(floor: String, programs: List[Program]): List[Setting[?]] =
    val unknown = programs.flatMap(_.admits).filterNot(a => refused.exists(_.name == a))
    require(unknown.isEmpty, s"not a refused class: ${unknown.mkString(", ")}")
    List(
      SNX.mode := Mode.releaseFull,
      linked := Def.uncached(check(floor, programs).value)
    )

  private def check(floor: String, programs: List[Program]): Def.Initialize[Task[Unit]] =
    Def.uncachedTask {
      val log = streams.value.log
      val converter = fileConverter.value
      val classpath = (Runtime / fullClasspath).value.map(entry => converter.toPath(entry.data))
      // sbt-snx 0.5.1's `Native` offers no public read of the NativeConfig it wraps, so `update` hands
      // it out. Retire once sbt-snx exposes the configuration or links a chosen main class.
      val resolved = new AtomicReference[NativeConfig]()
      val _ = (Compile / SNX.config).value.update { config => resolved.set(config); config }
      val native = resolved.get.withBuildTarget(BuildTarget.application)
      val base = crossTarget.value / "linked"
      val target = SNX.target.value.classifier
      val gating = target == derivedOn._1
      val failures = Vector.newBuilder[String]

      log.info(s"[linked] clang: ${Process(Seq(native.clang.toString, "--version")).!!.linesIterator.nextOption().getOrElse("")}")
      log.info(
        s"[linked] reach bounds derived on ${derivedOn._1} at Scala Native ${derivedOn._2}; this run: $target at " +
          s"Scala Native ${Versions.current}${if gating then "" else ", which has no bounds: reach reported, not gated"}"
      )
      if gating && Versions.current != derivedOn._2 then
        failures += s"the reach bounds are derived at Scala Native ${derivedOn._2}, and this build links with " +
          s"${Versions.current}: derive them again"

      // Each program's binary, linked afresh so Scala Native reports its reach, which a cached link skips.
      def link(main: String): (File, Reach) =
        val reach = new AtomicReference[Option[Reach]](None)
        def info(m: String): Unit =
          m match
            case discovered(c, d) => reach.set(Some(Reach(c.toInt, d.toInt)))
            case _                => ()
          log.info(m)
        val logger = NativeLogger(t => log.trace(t), m => log.debug(m), info, m => log.warn(m), m => log.error(m))
        val config = Config.empty
          .withLogger(logger)
          .withClassPath(classpath)
          .withBaseDir((base / main).toPath)
          .withModuleName(main)
          .withMainClass(Some(main))
          .withTestConfig(false)
          .withCompilerConfig(native)
        val binary = Scope { implicit scope =>
          given ExecutionContext = ExecutionContext.global
          Await.result(Build.build(config), Duration.Inf).toFile
        }
        (binary, reach.get.getOrElse(sys.error(s"$main: Scala Native reported no reach after optimization")))
      end link

      // Each program's size, its reach, its exit status, and the symbols its binary holds.
      def weigh(main: String): (Long, Reach, Int, Vector[String]) =
        val (binary, reach) = link(main)
        val exit = Process(binary.getAbsolutePath).!
        (binary.length, reach, exit, Process(Seq("nm", binary.getAbsolutePath)).!!.linesIterator.toVector)

      def refuse(main: String, symbols: Vector[String], refused: Refused): Unit =
        val count = symbols.count(_.contains(refused.name))
        if count > 0 then
          val found = symbols.filter(s => refused.callers.findFirstIn(s).isDefined).map(_.split(' ').last).distinct.sorted
          failures += s"$main: $count ${refused.name} symbols${listed(found)}"
      def counts(symbols: Vector[String]): String =
        refused.map(r => s"${symbols.count(_.contains(r.name))} ${r.name} symbols").mkString(", ")

      val (floorSize, floorReach, floorExit, floorSymbols) = weigh(floor)
      log.info(
        s"[linked] $floor: ${floorReach.classes} classes and ${floorReach.methods} methods; $floorSize bytes; " +
          counts(floorSymbols)
      )
      if floorExit != 0 then failures += s"$floor: exited $floorExit"
      refused.foreach(refuse(floor, floorSymbols, _))
      programs.foreach { program =>
        val (size, reach, exit, symbols) = weigh(program.main)
        val over = Reach(reach.classes - floorReach.classes, reach.methods - floorReach.methods)
        val within = if !gating then ""
        else if over.classes <= program.bound.classes && over.methods <= program.bound.methods then ", within "
        else ", PAST "
        val bounds = if gating then s"$within${program.bound.classes} and ${program.bound.methods}" else ""
        log.info(
          s"[linked] ${program.main}: ${reach.classes} classes and ${reach.methods} methods, ${over.classes} and " +
            s"${over.methods} over the floor$bounds; $size bytes, ${size - floorSize} over the floor; ${counts(symbols)}"
        )
        if exit != 0 then failures += s"${program.main}: exited $exit"
        refused.filterNot(r => program.admits.contains(r.name)).foreach(refuse(program.main, symbols, _))
        if gating && over.classes > program.bound.classes then
          failures += s"${program.main}: ${over.classes} classes over the floor, past its bound of ${program.bound.classes}"
        if gating && over.methods > program.bound.methods then
          failures += s"${program.main}: ${over.methods} methods over the floor, past its bound of ${program.bound.methods}"
      }
      val failed = failures.result()
      if failed.nonEmpty then sys.error(failed.mkString("linked programs:\n  ", "\n  ", ""))
    }

  private def listed(found: Vector[String]): String =
    if found.isEmpty then "; no listed caller" else found.mkString("; callers:\n    ", "\n    ", "")

end Linked
