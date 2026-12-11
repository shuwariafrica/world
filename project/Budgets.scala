import sbt.*
import sbt.Keys.*
import snx.sbt.SNXImports.SNX

/** Size budgets for each published module's compiled output: its JVM classfiles and, on the Native
  * rows, its NIR, which every consumer's program links.
  */
object Budgets:

  val budgets =
    taskKey[Unit]("Report the compiled size against its recorded budget, failing past it.")

  /** A module's budgets in bytes: its classfiles, and its NIR on the Native rows. Re-derived from a
    * measured run plus a tenth of headroom; never lowered to fit a smaller run.
    */
  def apply(classfiles: Long, nir: Long): List[Setting[?]] = List(
    // Depends on the compile, so it never measures a stale row.
    budgets := Def.uncached(
      Def.taskDyn {
        val _ = (Compile / compile).value
        Def.task(
          measure(
            (Compile / classDirectory).value,
            classfiles,
            nir,
            virtualAxes.value.contains(SNX.axis),
            streams.value.log
          )
        )
      }.value
    )
  )

  private def measure(classes: File, classfiles: Long, nir: Long, native: Boolean, log: Logger): Unit =
    val compiled = (classes ** "*.class").get().map(_.length()).sum
    val linked = (classes ** "*.nir").get().map(_.length()).sum
    val measured = List("classfiles" -> (compiled, classfiles)) ++ Option.when(native)("nir" -> (linked, nir))
    measured.foreach { case (name, (size, limit)) => log.info(s"[budget] $name: $size bytes of $limit") }
    // A zero measurement reads exactly like a gate that passed, so it fails as one that measured
    // nothing.
    val breaches = measured.collect {
      case (name, (0L, _))                       => s"$name: measured zero bytes under $classes, so nothing was measured"
      case (name, (size, limit)) if size > limit => s"$name: $size bytes exceeds the $limit byte budget"
    }
    if breaches.nonEmpty then sys.error(breaches.mkString("size budget exceeded:\n  ", "\n  ", ""))
  end measure

end Budgets
