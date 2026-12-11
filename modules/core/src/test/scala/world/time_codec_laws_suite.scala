/****************************************************************************
 * Copyright 2023, 2026 Ali Rashid.                                         *
 *                                                                          *
 * Licensed under the Apache License, Version 2.0 (the "License");          *
 * you may not use this file except in compliance with the License.         *
 * You may obtain a copy of the License at                                  *
 *                                                                          *
 *     http://www.apache.org/licenses/LICENSE-2.0                           *
 *                                                                          *
 * Unless required by applicable law or agreed to in writing, software      *
 * distributed under the License is distributed on an "AS IS" BASIS,        *
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. *
 * See the License for the specific language governing permissions and      *
 * limitations under the License.                                           *
 ****************************************************************************/
package world

import world.timeGenerators.given

import munit.ScalaCheckSuite

import boilerplate.ValueCodec
import boilerplate.testkit.ValueCodecLaws
import org.scalacheck.Gen

class TimeCodecLawsSuite extends ScalaCheckSuite, ValueCodecLaws:

  valueCodecLaws[Date]("Date")
  valueCodecLaws[Time]("Time")
  valueCodecLaws[DateTime]("DateTime")
  valueCodecLaws[YearMonth]("YearMonth")
  valueCodecLaws[Offset]("Offset")
  valueCodecLaws[Moment]("Moment")
  valueCodecLaws[Stamp]("Stamp")
  valueCodecLaws[Interval]("Interval")
  valueCodecLaws[Zone.Rules]("Zone.Rules")
  valueCodecLaws[Zone.Tail]("Zone.Tail")

  // Each form's neighbours a lax reader would admit: another ISO 8601 form, a sign, a missing pad,
  // a separator, a fraction the type does not carry, digits from another script.
  valueCodecRefuses[Date]
    (
      "Date",
      Gen.oneOf
        (
          "2026-02-30",
          "2026-7-23",
          "2026-07-23T00:00:00",
          "٢٠٢٦-07-23",
          "+2026-07-23",
          "10000-01-01",
          "",
          "0000-01-01",
          "2026-W30-4",
          "2026-204",
          "20260723",
          " 2026-07-23"
        )
    )
  valueCodecRefuses[Time]
    ("Time",
     Gen.oneOf
       ("14:60:00", "1430:05", "١٤:30:05", "25:00:00", "", "24:00:01", "14:30:05.5", "1:30", "14:30:5", "014:30:05", "+4:00", "14:-5"))
  valueCodecRefuses[DateTime]
    ("DateTime", Gen.oneOf("2026-07-23", "2026-02-30T00:00:00", "", "2026-07-23 14:30:05", "2026-07-23T14:30:05Z", "2026-07-23TT14:30:05"))
  valueCodecRefuses[YearMonth]
    ("YearMonth", Gen.oneOf("2026-13", "2026-7", "0000-01", "2026-07-01", "", "٢٠٠٢-03", "+200-03", "202607"))
  valueCodecRefuses[Offset]
    ("Offset", Gen.oneOf("+24:00", "+3:00", "03:00", "+03", "+03:00:00", "", "+0300", "UTC", "+03:60", "+٠٣:00"))
  valueCodecRefuses[Moment]
    ("Moment",
     Gen.oneOf("1e9", "+5", "1.", ".5", "1.0000000001", "١", "99999999999999999999", "", "--1", "1,5", " 1", "9223372036854775808"))
  valueCodecRefuses[Stamp]
    (
      "Stamp",
      Gen.oneOf
        (
          "2026-07-23T14:30:05",
          "2026-07-23 14:30:05Z",
          "2026-07-23T14:30:05+24:00",
          "2026-07-23T14:30:05.1234567891Z",
          "",
          "2026-08-21T12:00:60Z",
          "2026-08-21T12:00Z",
          "2026-07-23T14:30:05.Z",
          "2026-07-23T14:30:05+0300",
          "2026-07-23T14:30:05.١Z"
        )
    )
  valueCodecRefuses[Interval]
    ("Interval",
     Gen.oneOf
       ("2026-12-31/2026-01-01", "2026-01-01", "2026-01-01/", "2023-02-29/2023-03-01", "2026-01-01//2026-01-02", "", "2026-01-01/P1M"))
  valueCodecRefuses[Zone.Rules]("Zone.Rules", Gen.oneOf("not base64!", "", "AAAA"))
  valueCodecRefuses[Zone.Tail]
    ("Zone.Tail",
     Gen.oneOf
       ("EAT", "", "GMT0BST,M13.5.0,M10.5.0", "EST5EDT,J60,J300", "EST5EDT", "EST25", "ES5", "EST5EDT,M3.2.0,M11.1.0x", "LMT-2:27:16"))

  // A TZif file's version byte (RFC 9636 s3.1) is a spelling the reader admits and the writer writes
  // one way.
  private def respelled(rules: Zone.Rules, version: Char): String =
    val bytes = java.util.Base64.getDecoder.decode(rules.value).toVector.updated(4, version.toByte)
    java.util.Base64.getEncoder.encodeToString(bytes.toArray)

  // Accepted spellings beside the canonical one, each with the text it normalises to.
  private val spellings: Vector[(String, ValueCodec[?], String, String)] = Vector
    (
      ("Time", summon[ValueCodec[Time]], "14:30", "14:30:00"),
      ("DateTime", summon[ValueCodec[DateTime]], "2026-07-23T14:30", "2026-07-23T14:30:00"),
      ("DateTime", summon[ValueCodec[DateTime]], "2026-07-23T24:00:00", "2026-07-24T00:00:00"),
      ("Offset", summon[ValueCodec[Offset]], "+00:00", "Z"),
      ("Offset", summon[ValueCodec[Offset]], "-00:00", "Z"),
      ("Offset", summon[ValueCodec[Offset]], "z", "Z"),
      ("Moment", summon[ValueCodec[Moment]], "1.500", "1.5"),
      ("Moment", summon[ValueCodec[Moment]], "-0.0", "0"),
      ("Moment", summon[ValueCodec[Moment]], "00001", "1"),
      ("Moment", summon[ValueCodec[Moment]], "1.000000000", "1"),
      ("Stamp", summon[ValueCodec[Stamp]], "2026-07-23T14:30:05+00:00", "2026-07-23T14:30:05Z"),
      ("Stamp", summon[ValueCodec[Stamp]], "2026-07-23t14:30:05z", "2026-07-23T14:30:05Z"),
      ("Stamp", summon[ValueCodec[Stamp]], "2026-07-23T14:30:05.100Z", "2026-07-23T14:30:05.1Z"),
      ("Stamp", summon[ValueCodec[Stamp]], "2025-12-31T24:00:00+03:00", "2026-01-01T00:00:00+03:00"),
      ("Zone.Tail", summon[ValueCodec[Zone.Tail]], "EAT-3", "<+03>-3"),
      ("Zone.Tail", summon[ValueCodec[Zone.Tail]], "GMT0BST,M3.5.0/1,M10.5.0", "<+00>0<+01>,M3.5.0/1,M10.5.0"),
      ("Zone.Tail", summon[ValueCodec[Zone.Tail]], "IST-1GMT0,M10.5.0,M3.5.0/1", "<+01>-1<+00>0,M10.5.0,M3.5.0/1")
    ) ++ Vector('3', '4').map
    (v =>
      ("Zone.Rules",
       summon[ValueCodec[Zone.Rules]],
       respelled(timeFixtures.zones.nairobi.rules, v),
       timeFixtures.zones.nairobi.rules.value))

  valueCodecNormalisation[Time]("Time", Gen.oneOf("14:30", "00:00", "24:00"))
  valueCodecNormalisation[DateTime]("DateTime", Gen.oneOf("2026-07-23T14:30", "2026-07-23T24:00:00", "9999-12-31T24:00"))
  valueCodecNormalisation[Offset]("Offset", Gen.oneOf("+00:00", "-00:00", "z"))
  valueCodecNormalisation[Moment]("Moment", Gen.oneOf("1.500", "-0.0", "00001", "1.000000000", "-1.5"))
  valueCodecNormalisation[Stamp]
    ("Stamp", Gen.oneOf("2026-07-23T14:30:05+00:00", "2026-07-23t14:30:05z", "2026-07-23T14:30:05.100Z", "2025-12-31T24:00:00+03:00"))
  valueCodecNormalisation[Zone.Tail]("Zone.Tail", Gen.oneOf("EAT-3", "GMT0BST,M3.5.0/1,M10.5.0", "IST-1GMT0,M10.5.0,M3.5.0/1"))

  test("each accepted spelling reads to the value whose text is the canonical one"):
    spellings.foreach { (name, codec, text, canonical) =>
      assertEquals(codec.decode(text).map(a => codec.encode(a)), Right(canonical), s"$name: $text")
    }

  // The sweeps walk a space whole where it is small, so one value's defect cannot hide between
  // generated samples.
  private def firstBroken[A](codec: ValueCodec[A], values: Iterator[A])(using CanEqual[A, A]): Option[String] =
    values.map(a => (a, codec.encode(a))).collectFirst {
      case (a, text) if !codec.decode(text).exists(b => b == a && codec.encode(b) == text) => text
    }

  private def days(from: Date, to: Date): Iterator[Date] =
    Iterator.range(from.days, to.days + 1).map(d => Date.days(d.toLong).fold(e => fail(e.getMessage), identity))

  test("every day from 1900 to 2100 and both ends of the calendar round trip through the date codec"):
    assertEquals
      (firstBroken(summon[ValueCodec[Date]], days(Date(1900, 1, 1), Date(2100, 12, 31)) ++ Iterator(Date(1, 1, 1), Date(9999, 12, 31))),
       None)

  test("every second of the day and its end round trip through the time codec"):
    val seconds = Iterator.range(0, 86400).map(s => Time.of(s / 3600, s / 60 % 60, s % 60).fold(e => fail(e.getMessage), identity))
    assertEquals(firstBroken(summon[ValueCodec[Time]], seconds ++ Iterator(Time.endOfDay)), None)

  test("every hour of a leap year round trips through the date-time codec"):
    val hours = days(Date(2024, 1, 1), Date(2024, 12, 31)).flatMap
      (d => Iterator.range(0, 24).map(h => DateTime(d, Time.of(h, h * 7 % 60, h * 13 % 60).fold(e => fail(e.getMessage), identity))))
    assertEquals(firstBroken(summon[ValueCodec[DateTime]], hours), None)

  test("every month of the calendar round trips through the year-month codec"):
    val months =
      Iterator.range(1, 10000).flatMap(y => Month.all.iterator.map(m => YearMonth.of(y, m).fold(e => fail(e.getMessage), identity)))
    assertEquals(firstBroken(summon[ValueCodec[YearMonth]], months), None)

  test("every minute of offset round trips through the offset codec, zero written Z"):
    val codec = summon[ValueCodec[Offset]]
    assertEquals(firstBroken(codec, Iterator.range(-1439, 1440).map(m => Offset.of(m).fold(e => fail(e.getMessage), identity))), None)
    assertEquals(codec.encode(Offset.utc), "Z")
    assertEquals(codec.decode("-00:00").map(o => codec.encode(o)), Right("Z"))

  test("moments at the ends of the range and at every fraction width round trip through the moment codec"):
    val moments =
      for
        s <- Iterator(Long.MinValue, -1000000000000L, -86401L, -1L, 0L, 1L, 1700000000L, Long.MaxValue)
        n <- Iterator(0, 1, 10, 120, 1230, 12300, 123000, 1230000, 12300000, 123000000, 123456789, 500000000, 999999999)
      yield Moment.of(s, n).fold(e => fail(e.getMessage), identity)
    assertEquals(firstBroken(summon[ValueCodec[Moment]], moments), None)

  test("stamps at every offset form and fraction, across midnight and a year end, round trip, and RFC 3339's neighbours are refused"):
    val codec = summon[ValueCodec[Stamp]]
    val stamps =
      for
        o <- Iterator(-720, -330, 0, 180, 345, 840)
        n <- Iterator(0, 100000000, 123456789, 999999999)
        civil <- Iterator(DateTime("2026-07-23T14:30:05"), DateTime("2025-12-31T23:59:59"), DateTime("2026-01-01T00:00:00"))
      yield Stamp.of(civil, n, Offset.of(o).fold(e => fail(e.getMessage), identity)).fold(e => fail(e.getMessage), identity)
    assertEquals(firstBroken(codec, stamps), None)
    Vector("2026-07-23 14:30:05Z", "2026-07-23T14:30:05", "2026-07-23T14:30:05+24:00", "2026-07-23T14:30:05.1234567891Z").foreach { text =>
      assert(codec.decode(text).isLeft, text)
    }

  test("a stamp written -00:00 reads and writes back as written: the same instant as Z, not the same stamp"):
    val unknown = Stamp.parse("2026-07-23T14:30:05-00:00")
    val utc = Stamp.parse("2026-07-23T14:30:05Z")
    assertEquals(unknown.map(_.value), Right("2026-07-23T14:30:05-00:00"))
    assertEquals(unknown.map(s => (s.stated, s.instant)), utc.map(s => (!s.stated, s.instant)))
    assertNotEquals(unknown, utc)
    assertEquals(Stamp("2026-07-23T14:30:05-00:00").value, "2026-07-23T14:30:05-00:00")
    assertEquals
      (summon[ValueCodec[Stamp]].decode("2026-07-23T14:30:05.25-00:00").map(s => summon[ValueCodec[Stamp]].encode(s)),
       Right("2026-07-23T14:30:05.25-00:00"))

  test("intervals from every start of a leap year, a day to a year long, round trip through the interval codec"):
    val intervals = days(Date(2024, 1, 1), Date(2024, 12, 31)).flatMap
      (start =>
        Iterator(0, 1, 30, 365).map
          (n => (start + Days(n)).flatMap(end => Interval.of(start, end)).fold(e => fail(e.getMessage), identity)))
    assertEquals(firstBroken(summon[ValueCodec[Interval]], intervals), None)

  test("every zone's rules and footer round trip through their codecs"):
    assertEquals(firstBroken(summon[ValueCodec[Zone.Rules]], timeFixtures.zones.all.iterator.map(_.rules)), None)
    // A footer that only continues the last offset (Nairobi's EAT-3, Kolkata's IST-5:30) is not kept.
    val tailed = timeFixtures.zones.all.filter(_.rules.tail.isDefined)
    assertEquals(tailed.map(_.id), Vector("Europe/London", "Europe/Dublin", "America/Santiago", "Australia/Lord_Howe", "America/Moncton"))
    assertEquals(firstBroken(summon[ValueCodec[Zone.Tail]], tailed.iterator.flatMap(_.rules.tail)), None)
end TimeCodecLawsSuite
