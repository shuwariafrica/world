import scala.scalanative.build.Build
import scala.scalanative.build.BuildTarget
import scala.scalanative.build.Config
import scala.scalanative.build.Logger as NativeLogger
import scala.scalanative.build.Mode
import scala.scalanative.build.NativeConfig
import scala.scalanative.util.Scope

import java.util.concurrent.atomic.AtomicReference
import scala.sys.process.Process

import sbt.*
import sbt.Keys.*
import snx.sbt.SNXImports.SNX

/** Programs as a consumer's release build links them from world's NIR. Each must run with its
  * expected output, link no `java.util.Formatter`, `java.math.BigInteger` or `java.util.regex` but a
  * class the program admits, and stay within its bound over the floor program's size. The bounds are
  * Linux x86_64 sizes, and the symbols are read with `nm`.
  */
object Linked:

  val linked =
    taskKey[Unit]("Link each program in release-full mode, run it, and check its symbols and its size.")

  /** A program by its main class, with its bound in bytes over the floor program where it has one, and
    * the refused classes it admits: those it links by design, through a dependency or a representation world
    * chose (a quantity's exact ratio of `BigInt`s). It still reports its count of every class.
    */
  final case class Program(main: String, bound: Option[Long], admits: List[String])

  object Program:
    /** A program that admits no refused class. */
    def apply(main: String, bound: Option[Long]): Program = Program(main, bound, Nil)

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
      val logger = NativeLogger(t => log.trace(t), m => log.debug(m), m => log.info(m), m => log.warn(m), m => log.error(m))

      def link(main: String): File =
        val config = Config.empty
          .withLogger(logger)
          .withClassPath(classpath)
          .withBaseDir((base / main).toPath)
          .withModuleName(main)
          .withMainClass(Some(main))
          .withTestConfig(false)
          .withCompilerConfig(native)
        Scope(implicit scope => Build.buildCachedAwait(config).toFile)

      // Each program's size, its exit status, and the symbols its binary holds.
      def weigh(main: String): (Long, Int, Vector[String]) =
        val binary = link(main)
        val exit = Process(binary.getAbsolutePath).!
        (binary.length, exit, Process(Seq("nm", binary.getAbsolutePath)).!!.linesIterator.toVector)

      val failures = Vector.newBuilder[String]
      def refuse(main: String, symbols: Vector[String], refused: Refused): Unit =
        val count = symbols.count(_.contains(refused.name))
        if count > 0 then
          val found = symbols.filter(s => refused.callers.findFirstIn(s).isDefined).map(_.split(' ').last).distinct.sorted
          failures += s"$main: $count ${refused.name} symbols${listed(found)}"
      def counts(symbols: Vector[String]): String =
        refused.map(r => s"${symbols.count(_.contains(r.name))} ${r.name} symbols").mkString(", ")

      val (floorSize, floorExit, floorSymbols) = weigh(floor)
      log.info(s"[linked] $floor: $floorSize bytes, ${counts(floorSymbols)}")
      if floorExit != 0 then failures += s"$floor: exited $floorExit"
      refused.foreach(refuse(floor, floorSymbols, _))
      programs.foreach { program =>
        val (size, exit, symbols) = weigh(program.main)
        val over = size - floorSize
        val bound = program.bound.fold("")(b => s", ${if over <= b then "within" else "PAST"} $b")
        log.info(s"[linked] ${program.main}: $size bytes, $over over the floor$bound, ${counts(symbols)}")
        if exit != 0 then failures += s"${program.main}: exited $exit"
        refused.filterNot(r => program.admits.contains(r.name)).foreach(refuse(program.main, symbols, _))
        program.bound.filter(over > _).foreach(b => failures += s"${program.main}: $over bytes over the floor, past its bound of $b")
      }
      val failed = failures.result()
      if failed.nonEmpty then sys.error(failed.mkString("linked programs:\n  ", "\n  ", ""))
    }

  private def listed(found: Vector[String]): String =
    if found.isEmpty then "; no listed caller" else found.mkString("; callers:\n    ", "\n    ", "")

end Linked
