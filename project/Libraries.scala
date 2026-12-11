import sbt.*

object Libraries extends AutoPlugin:
  val scala3 = "3.9.0"
  val munit = "org.scalameta" %% "munit" % "1.3.6"
  val boilerplate = "africa.shuwari" %% "boilerplate" % "0.17.0"
  val `boilerplate-testkit` = "africa.shuwari" %% "boilerplate-testkit" % "0.17.0"
  val ip4s = "com.comcast" %% "ip4s-core" % "3.8.0"
