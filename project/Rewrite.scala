import org.scalafmt.sbt.ScalafmtPlugin.autoImport.*
import sbt.*
import sbt.Keys.*
import sbtheader.HeaderPlugin.autoImport.*
import scalafix.sbt.ScalafixPlugin.autoImport.*

/** Each source file rewritten by one matrix row. Every row of a module reads the module's common source directories
  * beside its own platform's, and the plugins do each row's `scalafmt`, `scalafix` and `headerCreate` in inner tasks
  * that no tag on the outer key orders, so two rows of one `format` can rewrite a common file at once and leave it
  * corrupt. The JVM row, or the one row of a module built for one platform, rewrites the common directories with its
  * own; a JS or Scala Native row beside it rewrites its own platform's alone. Each plugin's check reads its rewrite's
  * inputs, so a file is checked on the row that rewrites it.
  */
object Rewrite:

  /** A JS or Scala Native row's settings where the module has a JVM row: its own platform's directories alone. */
  def platform: List[Setting[?]] = List(Compile, Test).flatMap(config =>
    List(
      config / scalafmt / unmanagedSources := own((config / unmanagedSources).value, (config / unmanagedSourceDirectories).value),
      config / scalafix / unmanagedSources := own((config / unmanagedSources).value, (config / unmanagedSourceDirectories).value),
      config / headerCreate / unmanagedSourceDirectories := (config / unmanagedSourceDirectories).value.filterNot(common),
      config / headerCreate / unmanagedResourceDirectories := (config / unmanagedResourceDirectories).value.filterNot(common)
    ))

  // The sources under the row's own platform's directories.
  private def own(sources: Seq[File], directories: Seq[File]): Seq[File] =
    val platform = directories.filterNot(common)
    sources.filter(source => platform.exists(directory => source.getPath.startsWith(directory.getPath + java.io.File.separator)))

  // A directory every row of a module reads: `scala`, `scala-3`, `java`, `resources` and their kin; a platform's own
  // carry its name (`scalajs`, `javanative`, `resourcesjvm`).
  private def common(directory: File): Boolean =
    val name = directory.getName
    List("scala", "java", "resources").exists(base => name == base || name.startsWith(s"$base-"))

end Rewrite
