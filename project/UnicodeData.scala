import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest

import sbt.*

/** The Unicode Character Database files world-core's generated tables are written from: the case folding table
  * ([[CaseFold]]) and the table of characters that show as nothing ([[Invisible]]). Each file is tracked at
  * `data/unicode/<version>/<name>`, for the version `data/upstream-pins.json` pins for `unicode-ucd` and the sha256 it
  * pins for the file; one whose version line or sha256 differs from the pin's is refused. Nothing here reaches the
  * network but [[UnicodeData.download]], for whoever moves the pin.
  *
  * Both tables share the pinned version. To move it: set the version; run `world-core/caseFold --fetch` and
  * `world-core/invisible --fetch`, which put that version's files in place and name their sha256s (the second also
  * holds its derivation to that version's DerivedCoreProperties.txt); review the files and pin the sha256s; run
  * `world-core/caseFold`, `world-core/invisible` and the `format` alias; remove the earlier version's directory and
  * name the new files in `NOTICE`.
  */
object UnicodeData:

  /** A tracked file that holds to its pin: its path, its Unicode version and date, its sha256 and its lines. */
  final case class Source(file: File, version: String, date: String, sha256: String, lines: Vector[String])

  /** A file fetched into its tracked place: its path, its sha256 and its lines, held to no pin yet. */
  final case class Fetched(file: File, sha256: String, lines: Vector[String])

  /** The Unicode version the pins name for `unicode-ucd`. */
  def version(root: File): String =
    pinned(root, """"pinned"\s*:\s*\{\s*"version"\s*:\s*"([^"]+)"""", "unicode-ucd version")

  /** The tracked file at `path` in the version's directory at unicode.org (`ucd/PropList.txt`,
    * `emoji/emoji-sequences.txt`), read and held to its pin.
    */
  def read(root: File, path: String): Source =
    val name = path.substring(path.lastIndexOf('/') + 1)
    val pin = version(root)
    val file = tracked(root, pin, name)
    if !file.isFile then sys.error(s"$file is missing: the repository tracks the pinned version's $name")
    val bytes = Files.readAllBytes(file.toPath)
    val digest = sha256(bytes)
    val lines = text(bytes)
    val stem = name.stripSuffix(".txt")
    // A file names its version in its first line (`# PropList-18.0.0.txt`) or on a line of its own
    // (`# Version: 18.0.0`); the emoji sequences give the Unicode version's major and minor (`# Version: 18.0`).
    val found = lines
      .collectFirst {
        case s"# $n-$v.txt" if n == stem => v
        case s"# Version: $v"            => v.trim
      }
      .getOrElse(sys.error(s"$file: no version line"))
    if found != pin && !(found.count(_ == '.') == 1 && pin.startsWith(s"$found.")) then
      sys.error(s"$file is Unicode $found's; data/upstream-pins.json pins $pin")
    val sum = pinned(root, s""""${java.util.regex.Pattern.quote(name)}"\\s*:\\s*"([0-9a-f]{64})"""", s"sha256 for $name")
    if digest != sum then sys.error(s"$file has sha256 $digest; data/upstream-pins.json pins $sum")
    val date = lines
      .collectFirst { case s"# Date: $d" => d.takeWhile(c => c.isDigit || c == '-') }
      .getOrElse(sys.error(s"$file: no date line"))
    Source(file, found, date, digest, lines)
  end read

  /** The pinned version's file at `path` in its directory at unicode.org, for whoever moves the pin; a check never
    * calls it.
    */
  def download(root: File, path: String): Vector[String] = text(get(version(root), path))

  /** Puts the pinned version's file at `path` in its directory at unicode.org in its tracked place, for whoever moves
    * the pin to review and pin; a check never calls it.
    */
  def fetch(root: File, path: String): Fetched =
    val pin = version(root)
    val bytes = get(pin, path)
    val file = tracked(root, pin, path.substring(path.lastIndexOf('/') + 1))
    IO.write(file, bytes)
    Fetched(file, sha256(bytes), text(bytes))

  /** world-core's generated source `name`, in the module's shared sources: a matrix row's base directory is sbt's own. */
  def table(directories: Seq[File], name: String): File =
    val separator = java.io.File.separator
    directories
      .find(_.getPath.endsWith(Seq("src", "main", "scala").mkString(separator, separator, "")))
      .getOrElse(sys.error("world-core has no shared source directory")) / "world" / name

  /** Fails, naming the first differing line, where `out` is not `scala` past the licence header the `format` alias
    * adds.
    */
  def compare(task: String, out: File, scala: String, summary: String, log: sbt.util.Logger): Unit =
    val written = IO.read(out, StandardCharsets.UTF_8)
    val body = written.substring(written.indexOf("package world"))
    if body != scala then
      val (a, b) = (body.linesIterator.toVector, scala.linesIterator.toVector)
      val at = a.indices.find(i => i >= b.length || a(i) != b(i)).getOrElse(a.length)
      log.error(s"[$task] first difference at line ${at + 1} after the licence header:")
      log.error(s"  committed: ${a.lift(at).getOrElse("<end>")}")
      log.error(s"  generated: ${b.lift(at).getOrElse("<end>")}")
      sys.error(s"[$task] $out differs from the table its sources give ($summary)")
    log.info(s"[$task] $out is the table its sources give: $summary")

  /** Runs a writer task's `body`, logging a refusal's reason before it fails the task: sbt prints an input task's
    * failure without its message.
    */
  def writing(log: sbt.util.Logger)(body: => Unit): Unit =
    try body
    catch
      case e: RuntimeException =>
        log.error(String.valueOf(e.getMessage))
        throw e

  /** `caseFold --fetch` or `invisible --fetch`: whether the task fetches before it writes. */
  def fetching(task: String, arguments: Seq[String]): Boolean = arguments match
    case Seq()          => false
    case Seq("--fetch") => true
    case other          => sys.error(s"$task takes --fetch or nothing, not ${other.mkString(" ")}")

  private def tracked(root: File, version: String, name: String): File = root / "data" / "unicode" / version / name

  private def get(version: String, path: String): Array[Byte] =
    val url = s"https://www.unicode.org/Public/$version/$path"
    val response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofByteArray())
    if response.statusCode != 200 then sys.error(s"unicode.org answered ${response.statusCode} for $url")
    response.body

  private def text(bytes: Array[Byte]): Vector[String] = new String(bytes, StandardCharsets.UTF_8).linesIterator.toVector

  // The first match of `pattern`, whose group 1 is the value, within the unicode-ucd entry alone: from its name to
  // the next source's.
  private def pinned(root: File, pattern: String, what: String): String =
    val pins = IO.read(root / "data" / "upstream-pins.json", StandardCharsets.UTF_8)
    val start = """"name"\s*:\s*"unicode-ucd"""".r
      .findFirstMatchIn(pins)
      .fold(sys.error("data/upstream-pins.json has no unicode-ucd source"))(_.end)
    val end = """"name"\s*:""".r.findFirstMatchIn(pins.substring(start)).fold(pins.length)(start + _.start)
    s"(?s)$pattern".r
      .findFirstMatchIn(pins.substring(start, end))
      .map(_.group(1))
      .getOrElse(sys.error(s"data/upstream-pins.json pins no $what"))

  private def sha256(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString

end UnicodeData
