addSbtPlugin("africa.shuwari" % "sbt-version" % "0.11.0")
addSbtPlugin("org.scalameta" % "sbt-mdoc" % "2.10.0")
addSbtPlugin("org.scalameta" % "sbt-scalafmt" % "2.6.2")
addSbtPlugin("com.github.sbt" % "sbt-pgp" % "2.4.0")
addSbtPlugin("africa.shuwari.sbt" % "sbt-shuwari" % "0.17.0")

addSbtPlugin("org.scala-js" % "sbt-scalajs" % "1.23.0")
addSbtPlugin("africa.shuwari" % "sbt-snx" % "0.5.1")

addSbtPlugin("ch.epfl.scala" % "sbt-scalafix" % "0.14.10")
addSbtPlugin("com.github.sbt" % "sbt-unidoc" % "0.6.1")

addSbtPlugin("com.typesafe" % "sbt-mima-plugin" % "1.2.1")

// TASTy-MiMa publishes no sbt 2.x plugin. The build definition is itself Scala 3, so the
// engine links directly onto the build classpath (see Compat.scala).
libraryDependencies += "ch.epfl.scala" %% "tasty-mima" % "1.4.1"

// tasty-mima 1.4.1 brings tasty-query 1.6.1, which reads TASTy only to 28.7; Scala 3.9.0 writes
// 28.9. 1.9.0 reads 28.9 on the meta-build's own Scala library, where 1.10.0's 3.10 library is
// refused. Retire once a tasty-mima release brings a tasty-query that reads the compiler's TASTy.
dependencyOverrides += "ch.epfl.scala" %% "tasty-query" % "1.10.0"
