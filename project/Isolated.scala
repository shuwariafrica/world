import sbt.*
import sbt.Keys.*

/** Test suites that change process-wide JVM state, each run in a JVM of its own, so that no other
  * suite runs under what it sets.
  */
object Isolated:

  def apply(suites: String*): List[Setting[?]] = List(
    Test / testGrouping := Def.uncached {
      val (own, shared) = (Test / definedTests).value.partition(t => suites.contains(t.name))
      val options = (Test / forkOptions).value
      new Tests.Group("shared", shared, Tests.InProcess) +:
        own.map(t => new Tests.Group(t.name, Seq(t), Tests.SubProcess(options)))
    }
  )
