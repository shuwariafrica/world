scalaVersion := Libraries.scala3
organization := "africa.shuwari"
description := "Real-world concepts - civil time, places and jurisdictions, identifiers, quantities, and network names - as Scala types"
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

val `world-core` =
  projectMatrix
    .in(file("modules/core"))
    .settings(description := "Civil time and zones, calendars and counting, exact ratios, identifier schemes, places and jurisdictions, and statutory rules.")
    .settings(compilerSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(Compat.compatBaselines := List("0.2.0-alpha.1"))
    .settings(libraryDependencies += Libraries.boilerplate)
    .settings(libraryDependencies += Libraries.`boilerplate-testkit` % Test)
    .settings(Budgets(classfiles = 2354000L, nir = 2581000L))
    .settings(CaseFold.settings)
    .settings(Invisible.settings)
    // The locale suite sets the JVM's default locale.
    .jvmPlatform(Seq(Libraries.scala3), Isolated("world.LocaleDigitsSuite"))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-net` =
  projectMatrix
    .in(file("modules/net"))
    .dependsOn(`world-core`)
    .settings(
      description := "Internet addresses, zones, ports, endpoints, networks, MAC addresses, domain names, hosts, origins, and media types.")
    .settings(compilerSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(Compat.compatBaselines := List("0.2.0-alpha.1"))
    .settings(libraryDependencies += Libraries.`boilerplate-testkit` % Test)
    .settings(Budgets(classfiles = 527000L, nir = 619000L))
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-ip4s` =
  projectMatrix
    .in(file("modules/ip4s"))
    .dependsOn(`world-net`)
    .settings(description := "Lossless conversions between world-net's values and ip4s's.")
    .settings(compilerSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(Compat.compatBaselines := List("0.2.0-alpha.1"))
    .settings(libraryDependencies += Libraries.ip4s)
    .settings(Budgets(classfiles = 28000L, nir = 32000L))
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-quantity` =
  projectMatrix
    .in(file("modules/quantity"))
    .dependsOn(`world-core`)
    .settings(description := "Kinds of quantity, measures and their code lists, and exact quantity arithmetic.")
    .settings(compilerSettings)
    .settings(unitTestSettings)
    .settings(publishSettings)
    .settings(Compat.settings)
    .settings(Compat.compatBaselines := List("0.2.0-alpha.1"))
    .settings(libraryDependencies += Libraries.`boilerplate-testkit` % Test)
    .settings(Budgets(classfiles = 180000L, nir = 188000L))
    .jvmPlatform(Seq(Libraries.scala3))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)

val `world-site` =
  project
    .in(file("docs"))
    .enablePlugins(WorldUnidocPlugin)
    .settings(publish / skip := true)
    .settings(scalaVersion := Libraries.scala3)
    // sbt-mdoc 2.10.0 resolves only `-Xplugin:` virtual paths, so a SemanticDB target reaches mdoc's
    // compiler as a literal `${OUT}/...` and lands in the working directory. Nothing reads the site's
    // SemanticDB. Retire once sbt-mdoc resolves every virtual path it passes on.
    .settings(semanticdbEnabled := false)
    .dependsOn(
      `world-core`.jvm(Libraries.scala3),
      `world-net`.jvm(Libraries.scala3),
      `world-ip4s`.jvm(Libraries.scala3),
      `world-quantity`.jvm(Libraries.scala3)
    )
    .settings(
      ScalaUnidoc / unidoc / unidocProjectFilter := inProjects(
        `world-core`.jvm(Libraries.scala3),
        `world-net`.jvm(Libraries.scala3),
        `world-ip4s`.jvm(Libraries.scala3),
        `world-quantity`.jvm(Libraries.scala3)
      )
    )

val `world-jvm` =
  projectMatrix
    .in(file(".jvm"))
    .jvmPlatform(Seq(Libraries.scala3))
    .settings(publish / skip := true)
    .aggregate(`world-core`, `world-net`, `world-ip4s`, `world-quantity`)

val `world-js` =
  projectMatrix
    .in(file(".js"))
    .jsPlatform(Seq(Libraries.scala3), jsSettings)
    .defaultAxes(VirtualAxis.js, VirtualAxis.scalaABIVersion(Libraries.scala3))
    .settings(publish / skip := true)
    .aggregate(`world-core`, `world-net`, `world-ip4s`, `world-quantity`)

val `world-native` =
  projectMatrix
    .in(file(".native"))
    .snxPlatform(Seq(Libraries.scala3), nativeSettings)
    .defaultAxes(SNX.axis, VirtualAxis.scalaABIVersion(Libraries.scala3))
    .settings(publish / skip := true)
    .aggregate(`world-core`, `world-net`, `world-ip4s`, `world-quantity`)

// Programs linked as a consumer's release build links world's NIR, which `world-linked/linked`
// holds to world's own code linking no formatter, no arbitrary-precision arithmetic and no regular-
// expression engine, and to bounds on each program's reach.
val `world-linked` =
  projectMatrix
    .in(file("modules/linked"))
    .dependsOn(`world-net`, `world-quantity`)
    .settings(compilerSettings)
    .settings(headerSettings)
    .settings(publish / skip := true)
    .snxPlatform(
      Seq(Libraries.scala3),
      Linked(
        floor = "linked.floor",
        // Each program's classes and methods over the floor, as measured; `Reach.measured` adds the headroom.
        programs = List(
          Linked.Program("linked.endpoint", Linked.Reach.measured(46, 178)),
          Linked.Program("linked.mac", Linked.Reach.measured(8, 28)),
          Linked.Program("linked.host", Linked.Reach.measured(34, 134)),
          Linked.Program("linked.guard", Linked.Reach.measured(32, 132)),
          Linked.Program("linked.origin", Linked.Reach.measured(44, 176)),
          Linked.Program("linked.media", Linked.Reach.measured(37, 170)),
          Linked.Program("linked.all", Linked.Reach.measured(128, 595)),
          Linked.Program("linked.texts", Linked.Reach.measured(221, 1178)),
          Linked.Program("linked.sets", Linked.Reach.measured(250, 1271)),
          Linked.Program("linked.reads", Linked.Reach.measured(333, 2025)),
          Linked.Program("linked.zones", Linked.Reach.measured(221, 1520)),
          // A quantity's amount is an exact ratio of two `BigInt`s, so every program over world-quantity
          // links `java.math.BigInteger`; the program holds its paths to the other two refusals.
          Linked.Program("linked.quantity", Linked.Reach.measured(162, 808), List("java.math.BigInteger"))
        )
      )
    )
    .defaultAxes(SNX.axis, VirtualAxis.scalaABIVersion(Libraries.scala3))

// world-ip4s's conversions as a consumer links them, measured over a floor linked from the same
// classpath, since ip4s's own dependencies weigh on every program that has them.
val `world-linked-ip4s` =
  projectMatrix
    .in(file("modules/linked-ip4s"))
    .dependsOn(`world-ip4s`)
    .settings(compilerSettings)
    .settings(headerSettings)
    .settings(publish / skip := true)
    .snxPlatform(
      Seq(Libraries.scala3),
      // ip4s's companions build their regular expressions when first touched, so every program converting to
      // its types links the engine. `linked.reads` holds world-net's own address readers, without ip4s, to none.
      // Its reach is measured as world-linked's are.
      Linked(
        floor = "linked.floor",
        programs = List(Linked.Program("linked.conversion", Linked.Reach.measured(260, 1126), List("java.util.regex")))
      )
    )
    .defaultAxes(SNX.axis, VirtualAxis.scalaABIVersion(Libraries.scala3))

val `world-root` =
  projectMatrix
    .in(file("."))
    .settings(publish / skip := true)
    .aggregate(`world-jvm`, `world-js`, `world-native`, `world-linked`, `world-linked-ip4s`)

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
) ++ Rewrite.platform

// The fully optimised stage is the one a consumer's production bundle is linked with.
def jsSettings: List[Setting[?]] = List(
  Test / scalaJSStage := FullOptStage
) ++ Rewrite.platform

def formattingSettings = List(
  scalafmtDetailedError := true,
  scalafmtPrintDiff := true
)

def unitTestSettings: List[Setting[?]] = List(
  libraryDependencies += Libraries.munit % Test,
  testFrameworks += new TestFramework("munit.Framework")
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

def headerSettings: List[Setting[?]] =
  import java.time.Year
  List(
    headerLicense := {
      val start = startYear.value.get
      val current: Int = Year.now.getValue
      val developmentTimeline = if start == current then s"$current" else s"$start, $current"
      Some(HeaderLicense.ALv2(developmentTimeline, "Ali Rashid."))
    },
    headerEmptyLine := false
  )

def publishSettings = licenceSettings ++ headerSettings ++
  List[Setting[?]](
    manifestSettings,
    publishTo := {
      if isSnapshot.value then Some("central-snapshots".at("https://central.sonatype.com/repository/maven-snapshots/"))
      else localStaging.value
    },
    pomIncludeRepository := (_ => false),
    publishMavenStyle := true
  )

addCommandAlias("format", "scalafixAll --no-cache; scalafmtAll; scalafmtSbt; headerCreateAll")

addCommandAlias("check", "scalafixAll --check; scalafmtCheckAll; scalafmtSbtCheck; headerCheckAll")
