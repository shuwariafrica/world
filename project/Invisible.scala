import java.nio.charset.StandardCharsets

import sbt.*
import sbt.Keys.*

/** world-core's table of the characters that show as nothing, which a name may neither begin nor end with: Unicode's
  * Default_Ignorable_Code_Point, derived as DerivedCoreProperties.txt states it from the tracked, pinned PropList.txt
  * and DerivedGeneralCategory.txt ([[UnicodeData]], which says how the pin moves), and those of them that may end a
  * name by closing a sequence. `world-core/invisible` writes the table and `world-core/invisibleCheck` regenerates it
  * and fails on any difference from the one the module compiles. Unicode keeps no stability guarantee for
  * Default_Ignorable_Code_Point, so `world-core/invisible --fetch` refuses a version whose DerivedCoreProperties.txt
  * lists other code points than the derivation gives.
  */
object Invisible:

  val invisible = inputKey[Unit]("Write world-core's table of characters that show as nothing from the pinned UCD files.")
  val invisibleCheck = taskKey[Unit]("Fail where world-core's table of characters that show as nothing is not the pinned UCD files'.")

  private val properties = "PropList.txt"
  private val categories = "extracted/DerivedGeneralCategory.txt"

  def settings: List[Setting[?]] = List(
    invisible := {
      val arguments = Def.spaceDelimited("[--fetch]").parsed
      val log = streams.value.log
      val root = (ThisBuild / baseDirectory).value
      val out = UnicodeData.table((Compile / unmanagedSourceDirectories).value, "invisible.scala")
      UnicodeData.writing(log) {
        if UnicodeData.fetching("invisible", arguments) then
          val props = UnicodeData.fetch(root, properties)
          val cats = UnicodeData.fetch(root, categories)
          for f <- List(props, cats) do log.info(s"[invisible] ${f.file} fetched from unicode.org: sha256 ${f.sha256}")
          val derived = derive(props.lines, cats.lines)._1
          val listed = holding(UnicodeData.download(root, "DerivedCoreProperties.txt"), "Default_Ignorable_Code_Point")
          if derived != listed then
            sys.error(
              s"[invisible] the derivation gives ${derived.size} code points where this version's " +
                s"DerivedCoreProperties.txt lists ${listed.size} as Default_Ignorable_Code_Point " +
                s"(${(derived -- listed).size} more, ${(listed -- derived).size} fewer): bring the derivation to that version's"
            )
          log.info(s"[invisible] the derivation is DerivedCoreProperties.txt's Default_Ignorable_Code_Point: ${listed.size}")
        end if
        val (scala, summary) = generate(UnicodeData.read(root, properties), UnicodeData.read(root, categories))
        IO.write(out, scala, StandardCharsets.UTF_8)
        log.info(s"[invisible] $out: $summary")
      }
    },
    // Uncached: what it checks are file contents, which none of its inputs' hashes cover.
    invisibleCheck := Def.uncached {
      val root = (ThisBuild / baseDirectory).value
      val out = UnicodeData.table((Compile / unmanagedSourceDirectories).value, "invisible.scala")
      val (scala, summary) = generate(UnicodeData.read(root, properties), UnicodeData.read(root, categories))
      UnicodeData.compare("invisibleCheck", out, scala, summary, streams.value.log)
    }
  )

  // The code points `lines` give the property or general category `name`, single or as a range.
  private def holding(lines: Vector[String], name: String): Set[Int] =
    lines
      .map(_.takeWhile(_ != '#').split(';').map(_.trim))
      .collect { case Array(points, property, _*) if property == name => points }
      .flatMap {
        case s"$lo..$hi" => Integer.parseInt(lo, 16) to Integer.parseInt(hi, 16)
        case one         => Seq(Integer.parseInt(one, 16))
      }
      .toSet

  // Each run of consecutive code points as its first and last.
  private def ranges(points: Set[Int]): Vector[(Int, Int)] =
    points.toVector.sorted.foldLeft(Vector.empty[(Int, Int)]) {
      case (found :+ ((lo, hi)), cp) if cp == hi + 1 => found :+ (lo -> cp)
      case (found, cp)                               => found :+ (cp -> cp)
    }

  // DerivedCoreProperties.txt's derivation of Default_Ignorable_Code_Point from PropList.txt's and
  // DerivedGeneralCategory.txt's lines, and those of its code points that may end a name: a variation selector ends an
  // emoji's presentation, an ideographic variation or a Mongolian form, and U+E007F CANCEL TAG an emoji tag sequence.
  private def derive(props: Vector[String], cats: Vector[String]): (Set[Int], Set[Int]) =
    val ignorable = (holding(props, "Other_Default_Ignorable_Code_Point") ++ holding(cats, "Cf") ++
      holding(props, "Variation_Selector")) -- holding(props, "White_Space") -- (0xfff9 to 0xfffb) --
      (0x13430 to 0x13440) -- holding(props, "Prepended_Concatenation_Mark")
    val closes = holding(props, "Variation_Selector") + 0xe007f
    require(closes.subsetOf(ignorable), "a closing character is not one that shows as nothing")
    (ignorable, closes)

  private def generate(props: UnicodeData.Source, cats: UnicodeData.Source): (String, String) =
    val (ignorable, closes) = derive(props.lines, cats.lines)
    val (shown, closing) = (ranges(ignorable), ranges(closes))
    def rows(values: Vector[Int]): String =
      values.grouped(12).map(_.map(v => f"0x$v%X").mkString("    ", ", ", "")).mkString(",\n")
    val scala =
      s"""package world
         |
         |// Unicode ${props.version}'s Default_Ignorable_Code_Point, as DerivedCoreProperties.txt derives it from
         |// PropList.txt and DerivedGeneralCategory.txt: ${ignorable.size} code points in ${shown.size} ranges, the
         |// characters that show as nothing, which a name may neither begin nor end with; and those of them that may end
         |// one, closing a sequence (Variation_Selector and U+E007F CANCEL TAG): ${closes.size} code points in
         |// ${closing.size} ranges. Each table holds its ranges' first and last code points, in order. Written by the
         |// build's `invisible` task from the files the pins name; do not edit. Kept as the task writes it, so
         |// `invisibleCheck` compares it whole past the licence header.
         |// format: off
         |private[world] object invisible:
         |  // The files the table is written from: their Unicode version, and each one's date and sha256.
         |  val version: String = "${props.version}"
         |  val propListDate: String = "${props.date}"
         |  val propListSha256: String = "${props.sha256}"
         |  val categoriesDate: String = "${cats.date}"
         |  val categoriesSha256: String = "${cats.sha256}"
         |
         |  private val ignorableFrom: Array[Int] = Array(
         |${rows(shown.map(_._1))}
         |  )
         |
         |  private val ignorableTo: Array[Int] = Array(
         |${rows(shown.map(_._2))}
         |  )
         |
         |  private val closesFrom: Array[Int] = Array(
         |${rows(closing.map(_._1))}
         |  )
         |
         |  private val closesTo: Array[Int] = Array(
         |${rows(closing.map(_._2))}
         |  )
         |
         |  // Whether `cp` lies in one of the ranges: a binary search over their first code points.
         |  private def within(cp: Int, from: Array[Int], to: Array[Int]): Boolean =
         |    @scala.annotation.tailrec
         |    def find(lo: Int, hi: Int): Boolean =
         |      if lo > hi then false
         |      else
         |        val mid = (lo + hi) >>> 1
         |        if cp < from(mid) then find(lo, mid - 1) else if cp > to(mid) then find(mid + 1, hi) else true
         |    find(0, from.length - 1)
         |
         |  // A character that shows as nothing.
         |  def ignorable(cp: Int): Boolean = within(cp, ignorableFrom, ignorableTo)
         |
         |  // One that may end a name: it closes the sequence before it.
         |  def closes(cp: Int): Boolean = within(cp, closesFrom, closesTo)
         |end invisible
         |""".stripMargin
    val summary =
      s"Unicode ${props.version} (PropList ${props.date}, DerivedGeneralCategory ${cats.date}): ${ignorable.size} code " +
        s"points in ${shown.size} ranges, ${closes.size} closing in ${closing.size}"
    (scala, summary)
  end generate

end Invisible
