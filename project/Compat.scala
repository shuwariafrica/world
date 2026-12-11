import scala.jdk.CollectionConverters.*

import com.typesafe.tools.mima.plugin.MimaPlugin.autoImport.*
import sbt.*
import sbt.Keys.*

// Every failure path here reports and succeeds by design: compatibility is awareness before
// 1.0.0, never a gate that declines an improvement.
object Compat:

  val compatBaselines =
    settingKey[Seq[String]]("Published versions each module is reported against. Empty until the first release.")

  val compatReport =
    taskKey[Unit]("Print this module's MiMa and TASTy-MiMa compatibility report. Always succeeds.")

  def settings: List[Setting[?]] = List(
    compatBaselines := Nil,
    // Binary only: sbt adds each row's platform tag (`sjs1`, `native0.5`) when it resolves the
    // baseline, so a platform prefix here would name it twice.
    mimaPreviousArtifacts := compatBaselines.value.map(v => organization.value %% moduleName.value % v).toSet,
    // Reporting is a side effect over transient inputs, so it opts out of the build cache.
    compatReport := Def.uncached {
      val log = streams.value.log
      val row = thisProject.value.id

      if mimaPreviousArtifacts.value.isEmpty then log.info(s"[compat] $row: no published baseline.")
      else
        val converter = fileConverter.value
        val classpath = (Compile / dependencyClasspath).value.map(entry => converter.toPath(entry.data))
        val current = mimaCurrentClassfiles.value.toPath

        mimaFindBinaryIssues.value.foreach { case (baseline, (backward, forward)) =>
          log.info(s"[compat] $row vs $baseline - MiMa: ${backward.size} backward, ${forward.size} forward")
          (backward ++ forward).foreach(problem => log.info(s"[compat]   ${problem.description("current")}"))
        }

        mimaPreviousClassfiles.value.foreach { case (baseline, previous) =>
          tastyProblems(classpath, previous.toPath, current) match
            case scala.util.Success(problems) =>
              log.info(s"[compat] $row vs $baseline - TASTy-MiMa: ${problems.size} problems")
              problems.foreach(problem => log.info(s"[compat]   ${problem.getDescription}"))
            case scala.util.Failure(error) =>
              // A baseline compiled by a pre-release compiler carries TASTy marked unstable, which
              // only that compiler's own tooling reads: the report names it and goes on.
              log.warn(s"[compat] $row vs $baseline - TASTy-MiMa could not analyse: $error")
        }
      end if
    }
  )

  private def tastyProblems
      (
        classpath: Seq[java.nio.file.Path],
        previous: java.nio.file.Path,
        current: java.nio.file.Path
      ): scala.util.Try[List[tastymima.intf.Problem]] =
    scala.util.Try {
      // Each analysed entry must itself be an element of the classpath it is read against.
      val before = (classpath :+ previous).asJava
      val after = (classpath :+ current).asJava
      new tastymima.TastyMiMa(new tastymima.intf.Config).analyze(before, previous, after, current).asScala.toList
    }

end Compat
