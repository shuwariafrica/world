import java.nio.charset.StandardCharsets

import sbt.*
import sbt.Keys.*

/** world-core's case folding table, written from the tracked, pinned `CaseFolding.txt` ([[UnicodeData]], which says
  * how the pin moves): statuses C and S, one code point to one, with world's two Turkic additions.
  * `world-core/caseFold` writes the table and `world-core/caseFoldCheck` regenerates it and fails on any difference
  * from the one the module compiles.
  */
object CaseFold:

  val caseFold = inputKey[Unit]("Write world-core's case folding table from the pinned CaseFolding.txt.")
  val caseFoldCheck = taskKey[Unit]("Fail where world-core's case folding table is not the pinned CaseFolding.txt's.")

  private val source = "ucd/CaseFolding.txt"

  def settings: List[Setting[?]] = List(
    caseFold := {
      val arguments = Def.spaceDelimited("[--fetch]").parsed
      val log = streams.value.log
      val root = (ThisBuild / baseDirectory).value
      val out = UnicodeData.table((Compile / unmanagedSourceDirectories).value, "casefold.scala")
      UnicodeData.writing(log) {
        if UnicodeData.fetching("caseFold", arguments) then
          log.info(s"[caseFold] $source fetched from unicode.org: sha256 ${UnicodeData.fetch(root, source).sha256}")
        val (scala, summary) = generate(UnicodeData.read(root, source))
        IO.write(out, scala, StandardCharsets.UTF_8)
        log.info(s"[caseFold] $out: $summary")
      }
    },
    // Uncached: what it checks are file contents, which none of its inputs' hashes cover.
    caseFoldCheck := Def.uncached {
      val out = UnicodeData.table((Compile / unmanagedSourceDirectories).value, "casefold.scala")
      val (scala, summary) = generate(UnicodeData.read((ThisBuild / baseDirectory).value, source))
      UnicodeData.compare("caseFoldCheck", out, scala, summary, streams.value.log)
    }
  )

  // World's two additions: the Turkic dotted capital I (U+0130) and dotless small i (U+0131) fold to i, so a Turkic
  // spelling in capitals finds the same place in small letters. CaseFolding.txt gives the dotless i no row, and folds
  // the dotted capital to i alone only under status T, which also folds I onto the dotless i and so would part I from i.
  private val added = Vector(0x130 -> 0x69, 0x131 -> 0x69)

  private def generate(ucd: UnicodeData.Source): (String, String) =
    import ucd.{date, version, sha256 as digest}
    val unicode = ucd.lines
      .map(_.takeWhile(_ != '#').trim)
      .filter(_.nonEmpty)
      .map(_.split(';').map(_.trim))
      .collect {
        case Array(code, status, mapping, _*) if status == "C" || status == "S" =>
          (Integer.parseInt(code, 16), Integer.parseInt(mapping, 16))
      }
    require(!unicode.exists(p => added.exists(_._1 == p._1)), s"${ucd.file}: Unicode already folds one of world's additions")
    val pairs = (unicode ++ added).sortBy(_._1)
    require(pairs.sliding(2).forall(p => p.size < 2 || p(0)._1 < p(1)._1), s"${ucd.file}: a code point folds twice")
    def rows(values: Vector[Int]): String =
      values.grouped(12).map(_.map(v => f"0x$v%X").mkString("    ", ", ", "")).mkString(",\n")
    val scala =
      s"""package world
         |
         |// Unicode $version's simple case folding, statuses C and S (one code point to one), and world's two Turkic
         |// additions (U+0130 and U+0131 to i): ${pairs.size} code points and what each folds to, in code point order.
         |// Written by the build's `caseFold` task from the CaseFolding.txt the pins name; do not edit. World holds its
         |// own table so a spelling folds the same on every runtime, whose case tables each follow their own Unicode
         |// version. Kept as the task writes it, so `caseFoldCheck` compares it whole past the licence header.
         |// format: off
         |private[world] object casefold:
         |  // The CaseFolding.txt the table is written from: its Unicode version, its date and its sha256.
         |  val version: String = "$version"
         |  val date: String = "$date"
         |  val sha256: String = "$digest"
         |
         |  private val from: Array[Int] = Array(
         |${rows(pairs.map(_._1))}
         |  )
         |
         |  private val to: Array[Int] = Array(
         |${rows(pairs.map(_._2))}
         |  )
         |
         |  // The code point `cp` folds to: itself where the table folds it to nothing else. A binary search.
         |  def apply(cp: Int): Int =
         |    @scala.annotation.tailrec
         |    def find(lo: Int, hi: Int): Int =
         |      if lo > hi then cp
         |      else
         |        val mid = (lo + hi) >>> 1
         |        val at = from(mid)
         |        if at == cp then to(mid) else if at < cp then find(mid + 1, hi) else find(lo, mid - 1)
         |    find(0, from.length - 1)
         |end casefold
         |""".stripMargin
    (scala, s"Unicode $version ($date) and two additions, ${pairs.size} code points, sha256 $digest")
  end generate

end CaseFold
