import java.nio.charset.StandardCharsets

import sbt.*
import sbt.Keys.*

/** world-core's table of what a name may neither begin nor end with, and of the sequences it may end in, written from
  * the tracked, pinned Unicode files ([[UnicodeData]], which says how the pin moves): the characters that show as
  * nothing, Unicode's Default_Ignorable_Code_Point as DerivedCoreProperties.txt derives it from PropList.txt and
  * DerivedGeneralCategory.txt; and the sequences that close with such characters after the one they modify, the
  * variation sequences of StandardizedVariants.txt and emoji-variation-sequences.txt, an ideographic variation selector
  * after a Unified_Ideograph, and the RGI emoji tag sequences of emoji-sequences.txt. `world-core/invisible` writes the
  * table and `world-core/invisibleCheck` regenerates it and fails on any difference from the one the module compiles.
  * Unicode keeps no stability guarantee for Default_Ignorable_Code_Point, so `world-core/invisible --fetch` refuses a
  * version whose DerivedCoreProperties.txt lists other code points than the derivation gives.
  */
object Invisible:

  val invisible = inputKey[Unit]("Write world-core's table of characters that show as nothing from the pinned UCD files.")
  val invisibleCheck = taskKey[Unit]("Fail where world-core's table of characters that show as nothing is not the pinned UCD files'.")

  private val properties = "ucd/PropList.txt"
  private val categories = "ucd/extracted/DerivedGeneralCategory.txt"
  private val standardized = "ucd/StandardizedVariants.txt"
  private val emojiVariations = "ucd/emoji/emoji-variation-sequences.txt"
  private val emojiSequences = "emoji/emoji-sequences.txt"
  private val sources = List(properties, categories, standardized, emojiVariations, emojiSequences)

  def settings: List[Setting[?]] = List(
    invisible := {
      val arguments = Def.spaceDelimited("[--fetch]").parsed
      val log = streams.value.log
      val root = (ThisBuild / baseDirectory).value
      val out = UnicodeData.table((Compile / unmanagedSourceDirectories).value, "invisible.scala")
      UnicodeData.writing(log) {
        if UnicodeData.fetching("invisible", arguments) then
          val fetched = sources.map(UnicodeData.fetch(root, _))
          for f <- fetched do log.info(s"[invisible] ${f.file} fetched from unicode.org: sha256 ${f.sha256}")
          val derived = ignorable(fetched(0).lines, fetched(1).lines)
          val listed = holding(UnicodeData.download(root, "ucd/DerivedCoreProperties.txt"), "Default_Ignorable_Code_Point")
          if derived != listed then
            sys.error(
              s"[invisible] the derivation gives ${derived.size} code points where this version's " +
                s"DerivedCoreProperties.txt lists ${listed.size} as Default_Ignorable_Code_Point " +
                s"(${(derived -- listed).size} more, ${(listed -- derived).size} fewer): bring the derivation to that version's"
            )
          log.info(s"[invisible] the derivation is DerivedCoreProperties.txt's Default_Ignorable_Code_Point: ${listed.size}")
        end if
        val (scala, summary) = generate(sources.map(UnicodeData.read(root, _)))
        IO.write(out, scala, StandardCharsets.UTF_8)
        log.info(s"[invisible] $out: $summary")
      }
    },
    // Uncached: what it checks are file contents, which none of its inputs' hashes cover.
    invisibleCheck := Def.uncached {
      val root = (ThisBuild / baseDirectory).value
      val out = UnicodeData.table((Compile / unmanagedSourceDirectories).value, "invisible.scala")
      val (scala, summary) = generate(sources.map(UnicodeData.read(root, _)))
      UnicodeData.compare("invisibleCheck", out, scala, summary, streams.value.log)
    }
  )

  // A data line's fields, its comment set aside.
  private def fields(line: String): Array[String] = line.takeWhile(_ != '#').split(';').map(_.trim)

  // The code points `lines` give the property or general category `name`, single or as a range.
  private def holding(lines: Vector[String], name: String): Set[Int] =
    lines
      .map(fields)
      .collect { case Array(points, property, _*) if property == name => points }
      .flatMap {
        case s"$lo..$hi" => Integer.parseInt(lo, 16) to Integer.parseInt(hi, 16)
        case one         => Seq(Integer.parseInt(one, 16))
      }
      .toSet

  // A data line's code points, from its first field.
  private def points(line: String): Vector[Int] =
    fields(line).headOption.toVector.flatMap(_.split(' ').filter(_.nonEmpty).map(Integer.parseInt(_, 16)))

  // Each run of consecutive code points as its first and last.
  private def ranges(points: Set[Int]): Vector[(Int, Int)] =
    points.toVector.sorted.foldLeft(Vector.empty[(Int, Int)]) {
      case (found :+ ((lo, hi)), cp) if cp == hi + 1 => found :+ (lo -> cp)
      case (found, cp)                               => found :+ (cp -> cp)
    }

  // DerivedCoreProperties.txt's derivation of Default_Ignorable_Code_Point from PropList.txt's and
  // DerivedGeneralCategory.txt's lines.
  private def ignorable(props: Vector[String], cats: Vector[String]): Set[Int] =
    (holding(props, "Other_Default_Ignorable_Code_Point") ++ holding(cats, "Cf") ++
      holding(props, "Variation_Selector")) -- holding(props, "White_Space") -- (0xfff9 to 0xfffb) --
      (0x13430 to 0x13440) -- holding(props, "Prepended_Concatenation_Mark")

  private def generate(files: List[UnicodeData.Source]): (String, String) =
    val List(props, cats, standard, emojiVariation, emojiSequence) = files: @unchecked
    val shows = ignorable(props.lines, cats.lines)
    val selectors = holding(props.lines, "Variation_Selector")
    // Each listed variation sequence, a base and the selector after it.
    val pairs = (standard.lines ++ emojiVariation.lines)
      .map(points)
      .filter(_.nonEmpty)
      .map {
        case Vector(base, selector) =>
          require(selectors(selector) && selector <= 0xffff && !shows(base), f"a listed sequence $base%X $selector%X")
          base -> selector
        case other => sys.error(s"a variation sequence of ${other.size} code points")
      }
      .toSet
    // Each RGI emoji tag sequence: its base, then the letters and digits its tag characters tag.
    val tagged = emojiSequence.lines.filter(fields(_).lift(1).contains("RGI_Emoji_Tag_Sequence")).map(points).map { cps =>
      require(cps.last == 0xe007f && cps.init.tail.forall(c => c >= 0xe0020 && c <= 0xe007e), s"a tag sequence $cps")
      cps.head -> cps.init.tail.map(c => (c - 0xe0000).toChar).mkString
    }
    require(tagged.nonEmpty && tagged.map(_._1).distinct.size == 1, "RGI tag sequences on other than one base")
    val ideographs = holding(props.lines, "Unified_Ideograph")
    val (shown, unified) = (ranges(shows), ranges(ideographs))
    val variations = pairs.toVector.sorted.map((base, selector) => f"$base%05X$selector%04X").mkString
    def rows(values: Vector[Int]): String =
      values.grouped(12).map(_.map(v => f"0x$v%X").mkString("    ", ", ", "")).mkString(",\n")
    val provenance = files.map(f => s"${f.file.getName} ${f.date} ${f.sha256}").mkString("\\n")
    val scala =
      s"""package world
         |
         |// Unicode ${props.version}'s Default_Ignorable_Code_Point, as DerivedCoreProperties.txt derives it from
         |// PropList.txt and DerivedGeneralCategory.txt: ${shows.size} code points in ${shown.size} ranges, the characters
         |// that show as nothing, which a name may neither begin nor end with. And the sequences a name may end in after
         |// the character they modify, as Unicode defines them: ${pairs.size} variation sequences
         |// (StandardizedVariants.txt, emoji-variation-sequences.txt), an ideographic variation selector after any of the
         |// ${ideographs.size} unified ideographs (PropList.txt, ${unified.size} ranges), and the ${tagged.size} RGI emoji
         |// tag sequences (emoji-sequences.txt). Each range table holds its ranges' first and last code points, in order.
         |// Written by the build's `invisible` task from the files the pins name; do not edit. Kept as the task writes
         |// it, so `invisibleCheck` compares it whole past the licence header.
         |// format: off
         |private[world] object invisible:
         |  // The files the table is written from, each with its date and its sha256, and their Unicode version.
         |  val version: String = "${props.version}"
         |  val sources: String = "$provenance"
         |
         |  private val ignorableFrom: Array[Int] = Array(
         |${rows(shown.map(_._1))}
         |  )
         |
         |  private val ignorableTo: Array[Int] = Array(
         |${rows(shown.map(_._2))}
         |  )
         |
         |  private val ideographFrom: Array[Int] = Array(
         |${rows(unified.map(_._1))}
         |  )
         |
         |  private val ideographTo: Array[Int] = Array(
         |${rows(unified.map(_._2))}
         |  )
         |
         |  // Every listed variation sequence, base then selector, each as nine hexadecimal digits (five for the base, four
         |  // for the selector), in order: a lookup reads the text in place.
         |  private val variations: String =
         |    "$variations"
         |
         |  // The RGI emoji tag sequences' base, and each one's tag characters as the letters and digits they tag.
         |  val tagBase: Int = 0x${tagged.head._1.toHexString.toUpperCase}
         |  private val tagged: Array[String] = Array(${tagged.map(_._2).sorted.map(s => "\"" + s + "\"").mkString(", ")})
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
         |  // Whether `base` followed by `selector` is a variation sequence Unicode defines: a listed sequence, or an
         |  // ideographic variation selector after a unified ideograph.
         |  def varies(base: Int, selector: Int): Boolean =
         |    if selector >= 0xE0100 && selector <= 0xE01EF then within(base, ideographFrom, ideographTo)
         |    else if !(selector >= 0x180B && selector <= 0x180F || selector >= 0xFE00 && selector <= 0xFE0F) then false
         |    else
         |      val key = base.toLong * 0x10000L + selector
         |      @scala.annotation.tailrec
         |      def find(lo: Int, hi: Int): Boolean =
         |        if lo > hi then false
         |        else
         |          val mid = (lo + hi) >>> 1
         |          val at = keyAt(mid)
         |          if at == key then true else if at < key then find(mid + 1, hi) else find(lo, mid - 1)
         |      find(0, variations.length / 9 - 1)
         |
         |  // The variation sequence at `index`: its nine hexadecimal digits as a number.
         |  private def keyAt(index: Int): Long =
         |    @scala.annotation.tailrec
         |    def read(i: Int, key: Long): Long =
         |      if i == 9 then key
         |      else
         |        val c = variations.charAt(index * 9 + i)
         |        read(i + 1, key * 16 + (if c <= '9' then c - '0' else c - 'A' + 10))
         |    read(0, 0L)
         |
         |  // Whether the tag characters `spec`, as the letters and digits they tag, form an RGI sequence after the base.
         |  def tags(spec: String): Boolean = tagged.contains(spec)
         |end invisible
         |""".stripMargin
    val summary =
      s"Unicode ${props.version}: ${shows.size} code points that show as nothing in ${shown.size} ranges, " +
        s"${pairs.size} variation sequences (${variations.length} characters), ${ideographs.size} unified ideographs in " +
        s"${unified.size} ranges, ${tagged.size} RGI tag sequences"
    (scala, summary)
  end generate

end Invisible
