scalaVersion := Libraries.scala3
organization := "africa.shuwari"
description := "Concepts commerce runs on - civil time, places and locales, money, quantities, etc - in Scala"
homepage := Some(uri("https://github.com/shuwariafrica/world"))
startYear := Some(2023)
semanticdbEnabled := true
scmInfo := ScmInfo(
  uri("https://dev.shuwari.africa/world"),
  "scm:git:https://github.com/shuwariafrica/world.git",
  Some("scm:git:git@github.com:shuwariafrica/world.git")
).some

apacheLicensed
Shuwari.organisationSettings
formattingSettings

// Every matrix row presents the same source files to its own copy of the rewriting tasks;
// causing issues with two rows rewriting one file at once. We attach a tag and limit.
val rewrite = Tags.Tag("rewrite")

Global / concurrentRestrictions += Tags.limit(rewrite, 1)

def rewriteSettings: List[Setting[?]] = List(
  Compile / scalafmt := (Compile / scalafmt).tag(rewrite).value,
  Test / scalafmt := (Test / scalafmt).tag(rewrite).value,
  Compile / scalafix := (Compile / scalafix).tag(rewrite).evaluated,
  Test / scalafix := (Test / scalafix).tag(rewrite).evaluated,
  Compile / headerCreate := (Compile / headerCreate).tag(rewrite).value,
  Test / headerCreate := (Test / headerCreate).tag(rewrite).value
)

val `world-core` =
  projectMatrix
    .in(file("modules/core"))
    .settings(description := "Civil time, exact rationals, calendars, and the scheme concept.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(libraryDependencies += Libraries.boilerplate)
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val world =
  projectMatrix
    .in(file("modules/world"))
    .dependsOn(`world-core`)
    .settings(description := "Places, languages, scripts, locales, and currencies.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(Data.registers)
    .settings(libraryDependencies += Libraries.`boilerplate-testkit` % Test)
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-money` =
  projectMatrix
    .in(file("modules/money"))
    .dependsOn(`world-core`, world)
    .settings(description := "Monetary amounts, rates, tax, and exact allocation.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(Data.monetary)
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-quantity` =
  projectMatrix
    .in(file("modules/quantity"))
    .dependsOn(`world-core`, world, `world-money`)
    .settings(description := "Measurement kinds, units, quantities, unit prices, and tariffs.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-id` =
  projectMatrix
    .in(file("modules/id"))
    .dependsOn(`world-core`, world)
    .settings(description := "Bank, telephone, and internet identifiers.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(Data.identifiers)
    .settings(libraryDependencies += Libraries.`boilerplate-testkit` % Test)
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-address` =
  projectMatrix
    .in(file("modules/address"))
    .dependsOn(`world-core`, world, `world-quantity`)
    .settings(description := "Structured postal addresses and geographic coordinates.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(Data.addressing)
    .settings(libraryDependencies += Libraries.`boilerplate-testkit` % Test)
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-party` =
  projectMatrix
    .in(file("modules/party"))
    .dependsOn(`world-core`, world, `world-id` % "compile->compile;test->test", `world-address`)
    .settings(description := "Names, organisations, and the parties a document addresses.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-text` =
  projectMatrix
    .in(file("modules/text"))
    .dependsOn(
      `world-core`,
      world,
      `world-money`,
      `world-quantity`,
      `world-address`,
      `world-id` % "compile->compile;test->test",
      `world-party`
    )
    .settings(description := "Locale-correct presentation of world's values.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-jdk` =
  projectMatrix
    .in(file("modules/jdk"))
    .dependsOn(`world-core`, world, `world-quantity`)
    .settings(description := "Boundary conversions between world's values and the JDK's own vocabulary.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(Data.boundary)
    .settings(libraryDependencies += Libraries.`boilerplate-testkit` % Test)
    .jvmPlatform(Seq(Libraries.scala3))

val `world-data` =
  projectMatrix
    .in(file("modules/data"))
    .settings(description := "Curated source data compiled into world's artefacts.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(Data.curation)
    .jvmPlatform(Seq(Libraries.scala3))

val `sbt-world` =
  projectMatrix
    .in(file("modules/sbt-world"))
    .enablePlugins(SbtPlugin)
    .settings(description := "Culture, zone, and message code generation for builds that consume world.")
    .settings(compilerSettings)
    .settings(rewriteSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(scriptedSettings)
    .settings(
      Compile / sourceGenerators += Def.task {
        val target = (Compile / sourceManaged).value / "world" / "sbt" / "BuildInfo.scala"
        IO.write(
          target,
          s"""package world.sbt
             |
             |private[sbt] object BuildInfo:
             |  inline val version = "${version.value}"
             |""".stripMargin
        )
        Seq(target)
      }.taskValue
    )
    .jvmPlatform(Seq(_root_.world.sbt.build.MetaBuildInfo.sbtScalaVersion))

val `world-site` =
  project
    .in(file("docs"))
    .enablePlugins(WorldUnidocPlugin)
    .settings(publish / skip := true)
    .settings(rewriteSettings)
    .settings(scalaVersion := Libraries.scala3)
    // sbt-mdoc 2.10.0 resolves only `-Xplugin:` virtual paths, so a SemanticDB target reaches mdoc's
    // compiler as a literal `${OUT}/...` and lands in the working directory. Nothing reads the site's
    // SemanticDB. Retire once sbt-mdoc resolves every virtual path it passes on.
    .settings(semanticdbEnabled := false)
    .dependsOn(
      `world-core`.jvm(Libraries.scala3),
      world.jvm(Libraries.scala3),
      `world-money`.jvm(Libraries.scala3),
      `world-quantity`.jvm(Libraries.scala3),
      `world-id`.jvm(Libraries.scala3),
      `world-address`.jvm(Libraries.scala3),
      `world-party`.jvm(Libraries.scala3),
      `world-text`.jvm(Libraries.scala3),
      `world-jdk`.jvm(Libraries.scala3)
    )
    .settings(
      ScalaUnidoc / unidoc / unidocProjectFilter := inProjects(
        `world-core`.jvm(Libraries.scala3),
        world.jvm(Libraries.scala3),
        `world-money`.jvm(Libraries.scala3),
        `world-quantity`.jvm(Libraries.scala3),
        `world-id`.jvm(Libraries.scala3),
        `world-address`.jvm(Libraries.scala3),
        `world-party`.jvm(Libraries.scala3),
        `world-text`.jvm(Libraries.scala3),
        `world-jdk`.jvm(Libraries.scala3)
      )
    )

val `world-jvm` =
  projectMatrix
    .in(file(".jvm"))
    .jvmPlatform(Seq(Libraries.scala3))
    .settings(publish / skip := true)
    .aggregate(
      `world-core`,
      world,
      `world-money`,
      `world-quantity`,
      `world-id`,
      `world-address`,
      `world-party`,
      `world-text`,
      `world-jdk`,
      `world-data`
    )

val `world-js` =
  projectMatrix
    .in(file(".js"))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .defaultAxes(VirtualAxis.js, VirtualAxis.scalaABIVersion(Libraries.scala3))
    .settings(publish / skip := true)
    .aggregate(
      `world-core`,
      world,
      `world-money`,
      `world-quantity`,
      `world-id`,
      `world-address`,
      `world-party`,
      `world-text`
    )

val `world-native` =
  projectMatrix
    .in(file(".native"))
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)
    .defaultAxes(SNX.axis, VirtualAxis.scalaABIVersion(Libraries.scala3))
    .settings(publish / skip := true)
    .aggregate(
      `world-core`,
      world,
      `world-money`,
      `world-quantity`,
      `world-id`,
      `world-address`,
      `world-party`,
      `world-text`
    )

val `world-root` =
  projectMatrix
    .in(file("."))
    .settings(publish / skip := true)
    .aggregate(`world-jvm`, `world-js`, `world-native`)

def compilerOptions = List(
  "-Yexplicit-nulls",
  "-Wunused:all",
  "-Wall",
  "-Wsafe-init",
  "-Werror",
  "-language:strictEquality"
)

def compilerSettings = List(
  Compile / compile / scalacOptions ++= compilerOptions,
  Test / compile / scalacOptions ++= compilerOptions,
  Compile / doc / scalacOptions := Nil,
  Test / doc / scalacOptions := Nil
)

// world ships NIR, so the program a consumer runs is their release-mode link of it; the suites
// verify that program rather than a debug link of the same NIR.
def nativeSettings: List[Setting[?]] = List(
  Test / SNX.mode := scala.scalanative.build.Mode.releaseFull,
  // On Windows the GC commits its metadata in proportion to the maximum heap, physical memory by default, and every
  // test binary of a run is alive at once. Retire once Scala Native commits that metadata on demand.
  Test / test / envVars += "GC_MAXIMUM_HEAP_SIZE" -> "128m"
)

// The fully optimised stage is the one a consumer's production bundle is linked with.
def jsSettings: List[Setting[?]] = List(
  Test / scalaJSStage := FullOptStage
)

def formattingSettings = List(
  scalafmtDetailedError := true,
  scalafmtPrintDiff := true
)

def unitTestSettings: List[Setting[?]] = List(
  libraryDependencies += Libraries.munit % Test,
  testFrameworks += new TestFramework("munit.Framework")
)

// A scripted fixture resolves the plugin and the library artefacts from the local repository, so every artefact its
// generated code compiles against is published there first. The plugin itself does not depend on the library - it
// writes code that does - so `scriptedDependencies` cannot reach these through the project graph.
def scriptedSettings: List[Setting[?]] = List(
  scriptedBufferLog := false,
  scriptedLaunchOpts ++= List(
    "-Xmx2G",
    "-Xss4M",
    s"-Dplugin.version=${(LocalRootProject / Keys.version).value}",
    s"-Dworld.version=${(LocalRootProject / Keys.version).value}",
    s"-Dworld.scala.version=${Libraries.scala3}",
    s"-Dsbt.boot.directory=${file(sys.props("user.home")) / ".sbt" / "boot"}"
  ),
  scriptedDependencies := {
    scriptedDependencies.value
    (`world-core`.jvm(Libraries.scala3) / publishLocal).value
    (world.jvm(Libraries.scala3) / publishLocal).value
    (`world-money`.jvm(Libraries.scala3) / publishLocal).value
    (`world-quantity`.jvm(Libraries.scala3) / publishLocal).value
    (`world-id`.jvm(Libraries.scala3) / publishLocal).value
    (`world-address`.jvm(Libraries.scala3) / publishLocal).value
    (`world-party`.jvm(Libraries.scala3) / publishLocal).value
    (`world-text`.jvm(Libraries.scala3) / publishLocal).value
    (`world-data`.jvm(Libraries.scala3) / publishLocal).value
  }
)

def manifestSettings = packageOptions += Package.ManifestAttributes(
  "Build-Jdk" -> System.getProperty("java.version"),
  "Specification-Title" -> name.value,
  "Specification-Version" -> Keys.version.value,
  "Specification-Vendor" -> organizationName.value
)

def licenceSettings = List(
  Compile / resourceGenerators += Def.task {
    val root = (ThisBuild / baseDirectory).value
    val meta = (Compile / resourceManaged).value / "META-INF"
    Seq("LICENSE", "NOTICE").map { name =>
      val target = meta / name
      IO.copyFile(root / name, target)
      target
    }
  }.taskValue
)

def publishSettings = licenceSettings ++ {
  import java.time.Year
  List[Setting[?]](
    manifestSettings,
    headerLicense := {
      val start = startYear.value.get
      val current: Int = Year.now.getValue
      val developmentTimeline = if start == current then s"$current" else s"$start, $current"
      Some(HeaderLicense.ALv2(developmentTimeline, "Ali Rashid."))
    },
    headerEmptyLine := false,
    publishTo := {
      if (isSnapshot.value) Some("central-snapshots".at("https://central.sonatype.com/repository/maven-snapshots/"))
      else localStaging.value
    },
    pomIncludeRepository := (_ => false),
    publishMavenStyle := true
  )
}

addCommandAlias("format", "scalafixAll; scalafmtAll; scalafmtSbt; headerCreateAll")

addCommandAlias("check", "scalafixAll --check; scalafmtCheckAll; scalafmtSbtCheck; headerCheckAll")
