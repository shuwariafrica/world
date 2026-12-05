addSbtPlugin("africa.shuwari" % "sbt-version" % "0.11.0")
addSbtPlugin("org.scalameta" % "sbt-mdoc" % "2.10.0")
addSbtPlugin("org.scalameta" % "sbt-scalafmt" % "2.6.2")
addSbtPlugin("com.github.sbt" % "sbt-pgp" % "2.4.0")
addSbtPlugin("africa.shuwari.sbt" % "sbt-shuwari" % "0.16.0")

addSbtPlugin("org.scala-js" % "sbt-scalajs" % "1.23.0")
addSbtPlugin("africa.shuwari" % "sbt-snx" % "0.5.1")

addSbtPlugin("ch.epfl.scala" % "sbt-scalafix" % "0.14.10")
addSbtPlugin("com.github.sbt" % "sbt-unidoc" % "0.6.1")

addSbtPlugin("com.typesafe" % "sbt-mima-plugin" % "1.2.1")

// TASTy-MiMa publishes no sbt 2.x plugin. The build definition is itself Scala 3, so the
// engine links directly onto the build classpath (see Compat.scala).
libraryDependencies += "ch.epfl.scala" %% "tasty-mima" % "1.4.1"

val sbtScalaVersion = settingKey[String]("Scala version used by sbt metabuild")
sbtScalaVersion := scalaVersion.value

Compile / sourceGenerators += Def.task {
  val target = (Compile / sourceManaged).value / "world" / "sbt" / "build" / "MetaBuildInfo.scala"
  IO.write(
    target,
    s"""package world.sbt.build
       |
       |object MetaBuildInfo:
       |  inline val sbtScalaVersion = "${scalaVersion.value}"
       |""".stripMargin
  )
  Seq(target)
}.taskValue
