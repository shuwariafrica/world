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

import scala.compiletime.testing.typeCheckErrors

import world.Zone.Tail.Switch
import world.timeFixtures.tzif
import world.timeFixtures.zones

import munit.ScalaCheckSuite

import boilerplate.Bytes
import boilerplate.Slice
import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class ZoneSuite extends ScalaCheckSuite:

  private def read(bytes: Array[Byte]): Either[Zone.Error.File, Zone.Rules] = Zone.Rules.tzif(Slice.of(bytes))

  private def right[E <: Throwable, A](e: Either[E, A]): A = e.fold(error => fail(error.getMessage), identity)
  private def window(start: Long, end: Long): Window[Instant] = right(Window.of(Instant.seconds(start), Instant.seconds(end)))
  private def offset(e: Either[Throwable, Stamp]): Either[Throwable, Offset] = e.map(_.offset)

  // 2026-07-23T12:00:00Z.
  private val noon = Instant.seconds(1784808000L)

  // Moncton's 1993-2006 rule switched at 00:01, so the October change set the clock back across
  // midnight.
  private val monctonTail = Zone.Tail
    (
      Offset("-04:00"),
      Some
        (
          Zone.Tail.Saving
            (
              Offset("-03:00"),
              Switch(Month.April, Switch.Occurrence.First, Weekday.Sunday, Time(0, 1)),
              Switch(Month.October, Switch.Occurrence.Last, Weekday.Sunday, Time(0, 1))
            ))
    )
  private val moncton = Zone("Custom/Moncton1993", right(Zone.Rules.of(Offset("-04:00"), Vector.empty, Some(monctonTail))))

  private val sound = tzif.v2(Vector(1000L), Vector(1), Vector(0, 3600), "")

  private val nairobiText =
    "VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAFAAAABAAAABT/////i//R/P////+x7tpY/////7TH4ND/////we2tWP/////MbHrUAQIBAwIAACKEAAAAACMoAAQAACowAAoAACasAA5MTVQAKzAyMzAARUFUACswMjQ1AApFQVQtMwo="

  private val nightAudit = Trading(Time(4, 0))

  test("UTC is the one zone with no rules, and zone equality is structural"):
    assertEquals(Zone.utc.at(noon), Right(Stamp("2026-07-23T12:00:00Z")))
    assertEquals(Zone("UTC", Zone.Rules.fixed(Offset.utc)), Zone.utc)
    assertEquals(zones.utc, Zone.utc)
    assertNotEquals(Zone("UTC", Zone.Rules.fixed(Offset("+00:01"))), Zone.utc)
    assertNotEquals(Zone("Etc/UTC", Zone.Rules.fixed(Offset.utc)), Zone.utc)

  test("a reading in Nairobi is a stamp with the offset in force, which returns to the timeline"):
    assertEquals(zones.nairobi.at(noon).map(_.value), Right("2026-07-23T15:00:00+03:00"))
    assertEquals(zones.nairobi.at(noon).map(_.instant), Right(noon))

  test("London's summer offset applies, and a moment keeps its nanoseconds"):
    assertEquals(zones.london.at(noon).map(_.value), Right("2026-07-23T13:00:00+01:00"))
    assertEquals(zones.london.at(right(Moment.of(noon.seconds, 250000000))).map(_.value), Right("2026-07-23T13:00:00.25+01:00"))

  test("the calendar's ceiling and floor are a reading's own refusal"):
    assertEquals(zones.nairobi.at(Instant.seconds(Long.MaxValue)), Left(Date.Error.Year))
    assertEquals(zones.nairobi.at(Instant.seconds(Long.MinValue)), Left(Date.Error.Year))
    assertEquals(zones.nairobi.civil(Instant.seconds(Long.MaxValue)), Left(Date.Error.Year))
    assertEquals(zones.nairobi.date(Instant.seconds(Long.MinValue)), Left(Date.Error.Year))

  test("the operator's day of a posting is read under the zone's offset, a local mean time's included"):
    // 2026-07-23T22:30:00Z is already the 24th in Nairobi.
    assertEquals(zones.nairobi.date(Instant.seconds(1784845800L)), Right(Date(2026, 7, 24)))
    assertEquals(Zone.utc.date(Instant.seconds(1784845800L)), Right(Date(2026, 7, 23)))
    assertEquals(zones.nairobi.civil(Instant.seconds(-2208988800L)), Right(DateTime("1900-01-01T02:27:16")))

  // zdump of tzdata 2026c: Europe/London changes at 2026-03-29 01:00 UT and 2026-10-25 01:00 UT.
  test("London's 2026 transitions fall on the database's seconds"):
    assertEquals(offset(zones.london.at(Instant.seconds(1774745999L))), Right(Offset.utc))
    assertEquals(offset(zones.london.at(Instant.seconds(1774746000L))), Right(Offset("+01:00")))
    assertEquals(offset(zones.london.at(Instant.seconds(1792889999L))), Right(Offset("+01:00")))
    assertEquals(offset(zones.london.at(Instant.seconds(1792890000L))), Right(Offset.utc))
    assertEquals(zones.london.rules.seconds(Instant.seconds(1774746000L)), 3600)

  test("a civil time the clocks pass once resolves to its one stamp"):
    assertEquals(zones.london.resolve(DateTime("2026-07-23T13:00:00")), Right(Zone.Local.Unique(Stamp("2026-07-23T13:00:00+01:00"))))
    assertEquals(zones.london.resolve(DateTime("2026-07-23T13:00:00")).toOption.flatMap(_.unique), Some(Stamp("2026-07-23T13:00:00+01:00")))

  test("a skipped time's two readings are true readings either side of the transition"):
    zones.london.resolve(DateTime("2026-03-29T01:30:00")) match
      case Right(skipped @ Zone.Local.Skipped(earlier, later)) =>
        assertEquals(earlier, Stamp("2026-03-29T00:30:00Z"))
        assertEquals(later, Stamp("2026-03-29T02:30:00+01:00"))
        assertEquals(later.instant.seconds - earlier.instant.seconds, 3600L)
        assert(earlier.instant.seconds < 1774746000L && later.instant.seconds > 1774746000L)
        assertEquals(zones.london.at(earlier.instant), Right(earlier))
        assertEquals(zones.london.at(later.instant), Right(later))
        assertEquals(skipped.unique, None)
      case other => fail("not a skipped time: " + other.toString)

  test("a repeated time is ambiguous, both readings offered with their offsets"):
    zones.london.resolve(DateTime("2026-10-25T01:30:00")) match
      case Right(ambiguous @ Zone.Local.Ambiguous(earlier, later)) =>
        assertEquals(earlier, Stamp("2026-10-25T01:30:00+01:00"))
        assertEquals(later, Stamp("2026-10-25T01:30:00Z"))
        assertEquals(later.instant.seconds - earlier.instant.seconds, 3600L)
        assertEquals(earlier.civil, later.civil)
        assertEquals(ambiguous.unique, None)
      case other => fail("not a repeated time: " + other.toString)

  test("first is the transition for a skipped time and the earlier reading for a repeated one"):
    assertEquals(zones.london.first(DateTime("2026-03-29T01:30:00")), Instant.seconds(1774746000L))
    assertEquals(zones.london.first(DateTime("2026-10-25T01:30:00")), Instant.seconds(1792888200L))
    assertEquals(zones.london.first(DateTime("2026-07-23T13:00:00")), noon)

  test("the day window tiles the timeline, 23 and 25 hours across London's transitions"):
    assertEquals(zones.london.window(Date(2026, 3, 29)), Right(window(1774742400L, 1774825200L)))
    assertEquals(zones.london.window(Date(2026, 10, 25)), Right(window(1792882800L, 1792972800L)))
    assertEquals(zones.london.window(Date(2026, 3, 28)).map(_.end), zones.london.window(Date(2026, 3, 29)).map(_.start))
    assertEquals(Zone.utc.window(Date(9999, 12, 31)).map(_.end), Right(Instant.seconds(253402300800L)))

  test("a skipped midnight begins the day at the transition (Sao Paulo, 4 November 2018)"):
    assertEquals(zones.saoPaulo.window(Date(2018, 11, 4)).map(_.start), Right(Instant.seconds(1541300400L)))
    val skipped = zones.saoPaulo.resolve(DateTime("2018-11-04T00:30:00")) match
      case Right(Zone.Local.Skipped(_, _)) => true
      case _                               => false
    assert(skipped)

  test("a day skipped whole is refused (Samoa, 30 December 2011, the transition at 10:00 UT)"):
    assertEquals(zones.apia.window(Date(2011, 12, 30)), Left(Zone.Error.Skipped))
    assert(zones.apia.window(Date(2011, 12, 31)).isRight)
    assertEquals(offset(zones.apia.at(Instant.seconds(1325239199L))), Right(Offset("-10:00")))
    assertEquals(offset(zones.apia.at(Instant.seconds(1325239200L))), Right(Offset("+14:00")))

  test("a month's window in Nairobi is its accounting period on the timeline"):
    assertEquals(zones.nairobi.window(Interval(YearMonth(2026, 7))), Right(window(1782853200L, 1785531600L)))

  test("a civil window wholly inside a gap is refused, one crossing it is not"):
    val inGap = right(Window.of(DateTime("2026-03-29T01:10:00"), DateTime("2026-03-29T01:50:00")))
    assertEquals(zones.london.window(inGap), Left(Zone.Error.Skipped))
    val across = right(Window.of(DateTime("2026-03-29T00:30:00"), DateTime("2026-03-29T02:30:00")))
    assertEquals(zones.london.window(across), Right(window(1774744200L, 1774747800L)))

  test("Dublin's negative saving reads winter at GMT and summer at IST"):
    assertEquals(offset(zones.dublin.at(Instant.seconds(1768478400L))), Right(Offset.utc))
    assertEquals(offset(zones.dublin.at(Instant.seconds(1784116800L))), Right(Offset("+01:00")))

  test("an abolished saving leaves a fixed tail (Sao Paulo, last change 2019-02-17 02:00 UT)"):
    assertEquals(offset(zones.saoPaulo.at(Instant.seconds(1768478400L))), Right(Offset("-03:00")))
    assertEquals(offset(zones.saoPaulo.at(Instant.seconds(1516017600L))), Right(Offset("-02:00")))
    assertEquals(offset(zones.saoPaulo.at(Instant.seconds(1550368799L))), Right(Offset("-02:00")))
    assertEquals(offset(zones.saoPaulo.at(Instant.seconds(1550368800L))), Right(Offset("-03:00")))

  test("Santiago switches at 24:00 and Lord Howe saves half an hour"):
    assertEquals(offset(zones.santiago.at(Instant.seconds(1775357999L))), Right(Offset("-03:00")))
    assertEquals(offset(zones.santiago.at(Instant.seconds(1775358000L))), Right(Offset("-04:00")))
    assertEquals(offset(zones.lordHowe.at(Instant.seconds(1775314799L))), Right(Offset("+11:00")))
    assertEquals(offset(zones.lordHowe.at(Instant.seconds(1775314800L))), Right(Offset("+10:30")))

  test("Kolkata's offset is five and a half hours"):
    assertEquals(zones.kolkata.at(noon).map(_.value), Right("2026-07-23T17:30:00+05:30"))

  test("a local mean time is refused with its seconds, and only where a reading would write it"):
    assertEquals(zones.nairobi.at(Instant.seconds(-2208988800L)), Left(Zone.Error.Unwritable(8836)))
    assertEquals(zones.nairobi.resolve(DateTime("1900-06-01T12:00:00")), Left(Zone.Error.Unwritable(8836)))
    assertEquals(offset(zones.nairobi.at(Instant.seconds(-1946168836L))), Right(Offset("+02:30")))
    assertEquals(zones.nairobi.resolve(DateTime("1908-05-01T12:00:00")), Right(Zone.Local.Unique(Stamp("1908-05-01T12:00:00+02:30"))))
    assertEquals(zones.nairobi.first(DateTime("1900-01-01T12:00:00")), Instant.seconds(-2208988800L + 43200L - 8836L))
    assertEquals(zones.nairobi.window(Date(1900, 1, 1)), Right(window(-2208997636L, -2208911236L)))

  test("an offset of a day or more is refused where RFC 3339 cannot write it"):
    val far = Zone("Custom/Far", right(read(tzif.v2(Vector.empty, Vector.empty, Vector(90000), ""))))
    assertEquals(far.at(noon), Left(Zone.Error.Unwritable(90000)))
    assert(far.civil(noon).isRight)

  test("a consumer's tail rule reproduces the database's transitions (Moncton 1993, at 00:01)"):
    assertEquals(offset(moncton.at(Instant.seconds(733896059L))), Right(Offset("-04:00")))
    assertEquals(offset(moncton.at(Instant.seconds(733896060L))), Right(Offset("-03:00")))
    assertEquals(offset(moncton.at(Instant.seconds(752036459L))), Right(Offset("-03:00")))
    assertEquals(offset(moncton.at(Instant.seconds(752036460L))), Right(Offset("-04:00")))

  test("where the clock falls back across midnight the tiling window and the exact date disagree"):
    assertEquals(moncton.date(Instant.seconds(752037000L)), Right(Date(1993, 10, 30)))
    assert(moncton.window(Date(1993, 10, 31)).exists(_.contains(Instant.seconds(752037000L))))
    assert(moncton.window(Date(1993, 10, 30)).exists(w => !w.contains(Instant.seconds(752037000L))))

  test("a corrected rule ends a saving as a consumer writes it, and the record stays canonical"):
    // Mexico City's saving ended on 30 October 2022.
    val mexico = Zone
      ("Custom/Mexico",
       right(Zone.Rules.of(Offset("-05:00"), Vector((Instant.seconds(1667113200L), Offset("-06:00"))), Some(Zone.Tail(Offset("-06:00"))))))
    assertEquals(offset(mexico.at(Instant.seconds(1656633600L))), Right(Offset("-05:00")))
    assertEquals(offset(mexico.at(Instant.seconds(1685577600L))), Right(Offset("-06:00")))
    assertEquals(mexico.rules.tail, None)

  test("rules refuse disorder, a tail contradicting the last change, an offset TZif cannot hold, and more offsets than TZif can name"):
    assertEquals
      (Zone.Rules.of(Offset.utc, Vector((Instant.seconds(200), Offset("+01:00")), (Instant.seconds(100), Offset.utc)), None),
       Left(Zone.Error.Order(1)))
    assertEquals
      (Zone.Rules.of(Offset.utc, Vector((Instant.seconds(200), Offset("+01:00")), (Instant.seconds(200), Offset.utc)), None),
       Left(Zone.Error.Order(1)))
    assertEquals
      (Zone.Rules.of(Offset.utc, Vector((Instant.seconds(1000), Offset("+01:00"))), Some(Zone.Tail(Offset("+02:00")))),
       Left(Zone.Error.Tail))
    assertEquals(Zone.Rules.of(0, Vector((Instant.seconds(1000), 93600)), None), Left(Zone.Error.Offset))
    assertEquals(Zone.Rules.of(-90000, Vector.empty, None), Left(Zone.Error.Offset))
    assertEquals
      (Zone.Rules.of(Offset.utc, Vector.tabulate(300)(k => (Instant.seconds(k * 1000L + 1000L), right(Offset.of(k - 150)))), None),
       Left(Zone.Error.Offsets(300)))

  test("a version 1 file is read from its 32-bit block"):
    val rules = right(read(tzif.v1(Vector(1000), Vector(1), Vector(0, 3600))))
    assertEquals(rules.seconds(Instant.seconds(999)), 0)
    assertEquals(rules.seconds(Instant.seconds(1000)), 3600)
    assertEquals(rules.tail, None)

  test("a change leaving the offset where it was is a change only as the mark where the tail takes over"):
    assertEquals
      (
        right(read(tzif.v2(Vector(1000L, 2000L), Vector(1, 2), Vector(0, 3600, 3600), ""))),
        right(Zone.Rules.of(Offset.utc, Vector((Instant.seconds(1000), Offset("+01:00"))), None))
      )
    // zic's arrangement for London: the last recorded change on 22 October 1995, a marker on
    // 1 January 1996, and the footer from there, so the footer's last Sunday of October 1995
    // never reads.
    val london = zones.london.rules
    assertEquals(london.seconds(Instant.seconds(814323600L)), 0)
    assertEquals(london.seconds(Instant.seconds(814323600L + 5 * 86400)), 0)
    assertEquals(london.seconds(Instant.seconds(828234000L)), 3600)
    assertEquals(Zone.Rules.tzif(london.tzif.toSlice), Right(london))
    // Antarctica/Troll's shape: the only recorded change is a marker, so the saving governs from it.
    val troll = right(read(tzif.v2(Vector(1000000000L), Vector(1), Vector(0, 0), "<+00>0<+02>-2,M3.5.0/1,M10.5.0/3")))
    assertEquals(troll.seconds(Instant.seconds(993945600L)), 0)
    assertEquals(troll.seconds(Instant.seconds(1025481600L)), 7200)
    assertEquals(Zone.Rules.tzif(troll.tzif.toSlice), Right(troll))

  test("rules read from a lent buffer keep none of it: the buffer overwritten afterwards changes nothing"):
    val london = zones.london.rules
    val bytes = london.tzif.toArray
    val sent = Bytes(bytes.clone())
    val read = Zone.Rules.tzif(Slice.of(bytes))
    java.util.Arrays.fill(bytes, 0.toByte)
    assertEquals(read, Right(london))
    assertEquals(read.map(_.tzif), Right(sent))

  test("the TZif reader names each malformation"):
    assert(read(sound).isRight)
    assertEquals(read(Array[Byte](1, 2, 3)), Left(Zone.Error.Magic))
    assertEquals(read(sound.updated(4, '9'.toByte)), Left(Zone.Error.Version))
    assertEquals(read(sound.take(60)), Left(Zone.Error.Header))
    assertEquals(read(sound.take(95)), Left(Zone.Error.Truncated))
    assertEquals(read(sound.dropRight(1)), Left(Zone.Error.Newline))
    assertEquals(read(tzif.v2(Vector(1000L), Vector(5), Vector(0, 3600), "")), Left(Zone.Error.Types))
    assertEquals(read(tzif.v1(Vector.empty, Vector.empty, Vector.empty)), Left(Zone.Error.Counts))
    // A negative count, at the first header and at the second.
    assertEquals(read((tzif.header(0.toByte, -1, 1) ++ tzif.types(Vector(0)) ++ Vector[Byte](0)).toArray), Left(Zone.Error.Counts))
    val first = tzif.header('2'.toByte, 0, 1) ++ tzif.types(Vector(0)) ++ Vector[Byte](0)
    assertEquals(read((first ++ tzif.header('2'.toByte, -1, 1)).toArray), Left(Zone.Error.Counts))
    // Each of the six counts negative in turn, at a version 1 file's header, the others naming one type and one
    // abbreviation byte.
    Vector.range(0, 6).foreach { k =>
      val counts = Vector(0, 0, 0, 0, 1, 1).updated(k, -1)
      val file = tzif.header(0.toByte, counts) ++ tzif.types(Vector(0)) ++ Vector[Byte](0)
      assertEquals(read(file.toArray), Left(Zone.Error.Counts), s"count $k")
    }
    assertEquals(read(sound.dropRight(1) ++ Array[Byte](0xff.toByte, '\n'.toByte)), Left(Zone.Error.Footer))
    // A footer byte outside ASCII is refused, here in a quoted name of four characters, which is refused for those
    // bytes alone.
    val accented = tzif.v2(Vector.empty, Vector.empty, Vector(10800), "").dropRight(1) ++ "<\u00e903>-3\n".getBytes("UTF-8")
    assertEquals(read(accented), Left(Zone.Error.Footer))
    assertEquals(Zone.Rules.parse("not base64!"), Left(Zone.Error.Base64))

  test("the TZif reader refuses disorder, an out-of-range offset, a footer outside the grammar and one contradicting the last change"):
    assertEquals(read(tzif.v2(Vector(2000L, 1000L), Vector(1, 0), Vector(0, 3600), "")), Left(Zone.Error.Order(1)))
    assertEquals(read(tzif.v2(Vector.empty, Vector.empty, Vector(100000), "")), Left(Zone.Error.Offset))
    assertEquals(read(tzif.v2(Vector.empty, Vector.empty, Vector(0), "EST5EDT,J60,J300")), Left(Zone.Error.Footer))
    assertEquals(read(tzif.v2(Vector(1000L), Vector(1), Vector(0, 3600), "<+02>-2")), Left(Zone.Error.Tail))
    assertEquals(read(tzif.v2(Vector(1000L), Vector(1), Vector(0, 3600), "<+01>-1")).map(_.tail), Right(None))

  test("rules of more changes than any zone records are refused, from facts and from a TZif file"):
    val many = Vector.tabulate(65537)(i => (Instant.seconds(i.toLong * 3600), if i % 2 == 0 then 3600 else 0))
    assertEquals(Zone.Rules.of(0, many, None), Left(Zone.Error.Changes(65537)))
    assert(Zone.Rules.of(0, many.take(65536), None).isRight)
    val indices = Vector.tabulate(65537)(i => (if i % 2 == 0 then 1 else 0).toByte)
    assertEquals(read(tzif.v2(many.map(_._1.seconds), indices, Vector(0, 3600), "")), Left(Zone.Error.Changes(65537)))
    assert(read(tzif.v2(many.take(65536).map(_._1.seconds), indices.take(65536), Vector(0, 3600), "")).isRight)
    // The count is refused before anything it counts is read or walked: a header claiming one change too
    // many with the file ending there, and facts one too many and out of order, at both doors of facts.
    val claimed = tzif.header('2'.toByte, 0, 1) ++ tzif.types(Vector(0)) ++ Vector[Byte](0) ++ tzif.header('2'.toByte, 65537, 2)
    assertEquals(read(claimed.toArray), Left(Zone.Error.Changes(65537)))
    val reversed = many.reverse
    assertEquals(Zone.Rules.of(0, reversed, None), Left(Zone.Error.Changes(65537)))
    val reversedOffsets = reversed.map((at, s) => (at, if s == 0 then Offset.utc else Offset("+01:00")))
    assertEquals(Zone.Rules.of(Offset.utc, reversedOffsets, None), Left(Zone.Error.Changes(65537)))
    // A version 1 file is read under the same bound.
    assertEquals(read(tzif.v1(many.map(_._1.seconds.toInt), indices, Vector(0, 3600))), Left(Zone.Error.Changes(65537)))
    assert(read(tzif.v1(many.take(65536).map(_._1.seconds.toInt), indices.take(65536), Vector(0, 3600))).isRight)

  test("the wire form is padded base64, its one canonical encoding"):
    val padded = Zone.Rules.fixed(Offset.utc).value
    assert(padded.endsWith("="), padded)
    assertEquals(Zone.Rules.parse(padded), Right(Zone.Rules.fixed(Offset.utc)))
    assertEquals(Zone.Rules.parse(padded.reverse.dropWhile(_ == '=').reverse), Left(Zone.Error.Base64))
    // The last character's low bits past the final octet are zero in the one encoding; set, they spell
    // the same octets another way.
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val body = padded.reverse.dropWhile(_ == '=').reverse
    val k = alphabet.indexOf(body.last.toInt)
    assertEquals(k % 2, 0, padded)
    assertEquals(Zone.Rules.parse(body.init + alphabet(k + 1) + padded.drop(body.length)), Left(Zone.Error.Base64))

  test("more than two readings report the earliest and the latest"):
    // The clocks set back twice within the hour: +02:00, then +01:00 at t, then +00:00 at t + 1800.
    val t = 1000000L
    val twice = Zone
      ("Custom/Twice",
       right
         (Zone.Rules.of(Offset("+02:00"), Vector((Instant.seconds(t), Offset("+01:00")), (Instant.seconds(t + 1800), Offset.utc)), None)))
    val civil = right(Instant.seconds(t + 4000).utc)
    assertEquals
      (twice.resolve(civil),
       Right(Zone.Local.Ambiguous(right(twice.at(Instant.seconds(t + 4000 - 7200))), right(twice.at(Instant.seconds(t + 4000))))))
    assertEquals(twice.first(civil), Instant.seconds(t + 4000 - 7200))

  test("a tail writes zic's footer, each quoted offset and clock field below ten in two digits"):
    assertEquals(Zone.Tail(Offset("+05:45")).value, "<+0545>-5:45")
    assertEquals(Zone.Tail(Offset("+01:05")).value, "<+0105>-1:05")
    assertEquals(Zone.Tail(Offset("-03:00")).value, "<-03>3")
    assertEquals(monctonTail.value, "<-04>4<-03>,M4.1.0/0:01,M10.5.0/0:01")
    val odd = right(Switch.of(Month.March, Switch.Occurrence.Last, Weekday.Sunday, 3605))
    assertEquals
      (Zone.Tail(Offset.utc, Some(Zone.Tail.Saving(Offset("+01:00"), odd, odd))).value, "<+00>0<+01>,M3.5.0/1:00:05,M3.5.0/1:00:05")

  test("the tail grammar reads zic's footers and refuses what lies outside it"):
    assert(Zone.Tail.parse("GMT0BST,M3.5.0/1,M10.5.0").isRight)
    assert(Zone.Tail.parse("IST-1GMT0,M10.5.0,M3.5.0/1").isRight)
    assertEquals(Zone.Tail.parse("<-03>3"), Right(Zone.Tail(Offset("-03:00"))))
    assert(Zone.Tail.parse("<+1030>-10:30<+11>-11,M10.1.0,M4.1.0").isRight)
    assert(Zone.Tail.parse("<-04>4<-03>,M9.1.6/24,M4.1.6/24").isRight)
    assert(Zone.Tail.parse("<-02>2<-01>,M3.5.0/-1,M10.5.0/0").isRight)
    assertEquals(Zone.Tail.parse("EST5EDT,J60,J300"), Left(Zone.Error.Footer))
    Vector("EST5EDT", "EST25", "ES5", "EST5EDT,M3.2.0,M11.1.0x", "LMT-2:27:16", "EST5EDT,M3.2.0", "EST5EDT,M13.2.0,M11.1.0").foreach { text =>
      assertEquals(Zone.Tail.parse(text), Left(Zone.Error.Footer), text)
    }
    assertEquals(Zone.Tail.parse("EST5EDT,M3.2.0,M11.1.0").map(_.value), Right("<-05>5<-04>,M3.2.0,M11.1.0"))

  test("a quoted name holds three or more ASCII letters, digits, plus and minus signs"):
    assertEquals(Zone.Tail.parse("<+01>-1"), Right(Zone.Tail(Offset("+01:00"))))
    assertEquals(Zone.Tail.parse("<+0330>-3:30"), Right(Zone.Tail(Offset("+03:30"))))
    Vector("<>0", "<a>0", "<+0 0>0", "<a_b>0").foreach(text => assertEquals(Zone.Tail.parse(text), Left(Zone.Error.Footer), text))

  property("every tail renders a footer its reader reads back"):
    forAll(timeGenerators.tail)(t => Zone.Tail.parse(t.value) == Right(t))

  test("a switch on the weekday on or after a day is the database's own week form"):
    assertEquals
      (Switch.onOrAfter(Month.September, 2, Weekday.Sunday, 0),
       Switch.of(Month.September, Switch.Occurrence.First, Weekday.Saturday, 86400))
    assertEquals
      (Switch.onOrAfter(Month.March, 23, Weekday.Friday, 7200), Switch.of(Month.March, Switch.Occurrence.Fourth, Weekday.Thursday, 93600))
    assertEquals
      (Switch.onOrAfter(Month.October, 26, Weekday.Friday, 0), Switch.of(Month.October, Switch.Occurrence.Last, Weekday.Thursday, 86400))
    assertEquals
      (Switch.onOrAfter(Month.October, 25, Weekday.Sunday, 3600), Switch.of(Month.October, Switch.Occurrence.Last, Weekday.Sunday, 3600))
    assertEquals(Switch.onOrAfter(Month.April, 24, Weekday.Friday, 0), Switch.of(Month.April, Switch.Occurrence.Last, Weekday.Friday, 0))
    assertEquals
      (Switch.onOrAfter(Month.February, 23, Weekday.Sunday, 0),
       Switch.of(Month.February, Switch.Occurrence.Fourth, Weekday.Saturday, 86400))
    assertEquals
      (Switch.onOrAfter(Month.March, 31, Weekday.Sunday, 0), Switch.of(Month.March, Switch.Occurrence.Last, Weekday.Monday, 518400))
    assertEquals(Switch.onOrAfter(Month.February, 29, Weekday.Sunday, 0), Left(Zone.Error.Switch))
    assertEquals(Switch.onOrAfter(Month.April, 31, Weekday.Sunday, 0), Left(Zone.Error.Switch))
    assertEquals(Switch.onOrAfter(Month.April, 0, Weekday.Sunday, 0), Left(Zone.Error.Switch))
    assertEquals(Switch.of(Month.March, Switch.Occurrence.First, Weekday.Sunday, 604800), Left(Zone.Error.Switch))
    assertEquals(Switch.of(Month.March, Switch.Occurrence.First, Weekday.Sunday, -604800), Left(Zone.Error.Switch))

  test("Sunday on or after 31 March switches on 4 April 2027, and Cairo's rule reads its 2026 transitions"):
    val sunday31 =
      for
        starts <- Switch.onOrAfter(Month.March, 31, Weekday.Sunday, 0)
        ends <- Switch.onOrAfter(Month.October, 25, Weekday.Sunday, 3600)
        r <- Zone.Rules.of(Offset.utc, Vector.empty, Some(Zone.Tail(Offset.utc, Some(Zone.Tail.Saving(Offset("+01:00"), starts, ends)))))
      yield Zone("Custom/Sunday31", r)
    val cairo =
      for
        starts <- Switch.onOrAfter(Month.April, 24, Weekday.Friday, 0)
        ends <- Switch.onOrAfter(Month.October, 26, Weekday.Friday, 0)
        r <- Zone.Rules.of
               (Offset("+02:00"), Vector.empty, Some(Zone.Tail(Offset("+02:00"), Some(Zone.Tail.Saving(Offset("+03:00"), starts, ends)))))
      yield Zone("Custom/Cairo", r)
    val s = right(sunday31)
    assertEquals(offset(s.at(Instant.seconds(1806796799L))), Right(Offset.utc))
    assertEquals(offset(s.at(Instant.seconds(1806796800L))), Right(Offset("+01:00")))
    assert(s.rules.tail.exists(t => Zone.Tail.parse(t.value) == Right(t)))
    val c = right(cairo)
    assertEquals(offset(c.at(Instant.seconds(1776981599L))), Right(Offset("+02:00")))
    assertEquals(offset(c.at(Instant.seconds(1776981600L))), Right(Offset("+03:00")))
    assertEquals(offset(c.at(Instant.seconds(1793307599L))), Right(Offset("+03:00")))
    assertEquals(offset(c.at(Instant.seconds(1793307600L))), Right(Offset("+02:00")))

  test("the wire pair round-trips, and a rules literal is what the runtime reader makes of the same text"):
    assertEquals(Zone.Rules.parse(zones.london.rules.value), Right(zones.london.rules))
    assertEquals(Zone.Rules.tzif(zones.london.rules.tzif.toSlice), Right(zones.london.rules))
    assertEquals
      (
        Zone.Rules
          ("VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAFAAAABAAAABT/////i//R/P////+x7tpY/////7TH4ND/////we2tWP/////MbHrUAQIBAwIAACKEAAAAACMoAAQAACowAAoAACasAA5MTVQAKzAyMzAARUFUACswMjQ1AApFQVQtMwo="),
        right(Zone.Rules.parse(nairobiText))
      )

  property("every rule set a consumer writes reads back from its TZif encoding"):
    forAll(timeGenerators.rules)(r => Zone.Rules.tzif(r.tzif.toSlice) == Right(r))

  test("a rules literal that is not a TZif file fails the build, and a non-constant one is directed to parse"):
    assert(typeCheckErrors("world.Zone.Rules(\"VFppZjIAAAAAAAAAbroken\")").exists(_.message.contains("invalid zone rules")))
    assert
      (
        typeCheckErrors("{ val s = \"VFppZjIA\"; world.Zone.Rules(s) }").exists
          (_.message.contains("use Zone.Rules.parse for runtime input")))
    assertEquals
      (
        typeCheckErrors
          ("world.Zone.Rules(\"VFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAEAAAAAAAAAVFppZjIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAQAAAAQAAAAAAABVVEMAClVUQzAK\")"),
        Nil
      )
    assertEquals(typeCheckErrors("{ val s = \"VFppZjIA\"; world.Zone.Rules.parse(s) }"), Nil)

  test("a tail literal is the tail its reader reads, and a malformed one fails the build"):
    assertEquals(Zone.Tail("EAT-3"), right(Zone.Tail.parse("EAT-3")))
    assertEquals(Zone.Tail("GMT0BST,M3.5.0/1,M10.5.0"), right(Zone.Tail.parse("GMT0BST,M3.5.0/1,M10.5.0")))
    assert(typeCheckErrors("world.Zone.Tail(\"EAT\")").exists(_.message.contains("invalid zone tail")))
    assert(typeCheckErrors("{ val s = \"EAT-3\"; world.Zone.Tail(s) }").exists(_.message.contains("use Zone.Tail.parse")))
    assertEquals(typeCheckErrors("world.Zone.Tail(\"EAT-3\")"), Nil)

  // Every reading a zone hands out is a true one: the civil time it reads resolves back to it.
  property("every reading in a zone with transitions resolves back among that civil time's readings"):
    val zoned = Gen.oneOf(zones.london, zones.dublin, zones.saoPaulo, zones.santiago, zones.lordHowe, zones.apia)
    forAll(zoned, Gen.choose(-1000000000L, 4000000000L)) { (zone, s) =>
      zone.at(Instant.seconds(s)).toOption.forall { stamp =>
        zone.resolve(stamp.civil) match
          case Right(Zone.Local.Unique(one))               => one == stamp
          case Right(Zone.Local.Ambiguous(earlier, later)) => earlier == stamp || later == stamp
          case Right(Zone.Local.Skipped(_, _)) | Left(_)   => false
      }
    }

  property("first is monotone in the civil time, so a civil bound becomes a timeline bound"):
    val zoned = Gen.oneOf(zones.london, zones.santiago, zones.lordHowe, zones.apia)
    forAll(zoned, Gen.choose(-1000000000L, 4000000000L), Gen.choose(1, 7200)) { (zone, s, step) =>
      (Instant.seconds(s).utc, Instant.seconds(s + step).utc) match
        case (Right(a), Right(b)) => zone.first(a).seconds <= zone.first(b).seconds
        case _                    => true
    }

  test("the trading day of an instant at the premises' zone, and its timeline window"):
    assertEquals(nightAudit.day(noon, zones.nairobi), Right(Date(2026, 7, 23)))
    // 01:30 on the 24th in Nairobi is still the 23rd's trading day.
    assertEquals(nightAudit.day(Instant.seconds(1784845800L), zones.nairobi), Right(Date(2026, 7, 23)))
    assertEquals(nightAudit.window(Date(2026, 7, 23), zones.nairobi), Right(window(1784768400L, 1784854800L)))

  test("a cutover the clocks skip opens the trading day at the transition"):
    assertEquals(Trading(Time(1, 30)).window(Date(2026, 3, 29), zones.london), Right(window(1774746000L, 1774830600L)))

  // London's clocks went back from 02:00 BST to 01:00 GMT on 25 October 2026: under a 01:30
  // cutover the first pass of the hour reached the 25th at 01:30 BST, and the second pass reads
  // 01:00-01:29 again.
  test("a bar's hour London repeats across its cutover dates each act back and leaves the day reached"):
    val bar = Trading(Time(1, 30))
    // 00:40Z is 01:40 BST, past the cutover; 01:10Z is 01:10 GMT, the hour read again.
    assertEquals(bar.day(Instant.seconds(1792888800L), zones.london), Right(Date(2026, 10, 25)))
    assertEquals(bar.day(Instant.seconds(1792890600L), zones.london), Right(Date(2026, 10, 24)))
    assertEquals(bar.reached(Instant.seconds(1792890600L), zones.london), Right(Date(2026, 10, 25)))
    assertEquals(bar.reached(Instant.seconds(1792892400L), zones.london), Right(Date(2026, 10, 25)))
    assertEquals(bar.reached(Instant.seconds(1792843200L), zones.london), Right(Date(2026, 10, 24)))
    assertEquals(bar.reached(Instant.seconds(1792887600L), zones.london), Right(Date(2026, 10, 24)))
    assertEquals(bar.reached(Instant.seconds(1792958400L), zones.london), Right(Date(2026, 10, 25)))
    assertEquals(bar.reached(Instant.seconds(1787313600L), Zone.utc), Right(Date(2026, 8, 21)))

  // America/Sitka's 1867 shape: rules dropping from +12:00 to -12:00 when the clock reads 00:20 on
  // 2 January 2000. Twenty-three and a half hours on it reads 23:50 on 1 January, and the premises
  // has still reached the 2nd.
  test("a clock set back by a whole day leaves the day reached"):
    val dateline = Zone("Exemplar/Dateline", right(Zone.Rules.of(43200, Vector((Instant.seconds(946729200L), -43200)), None)))
    val midnight = Trading(Time.midnight)
    assertEquals(midnight.day(Instant.seconds(946729200L + 84600L), dateline), Right(Date(2000, 1, 1)))
    assertEquals(midnight.reached(Instant.seconds(946729200L + 84600L), dateline), Right(Date(2000, 1, 2)))
    assertEquals(midnight.reached(Instant.seconds(946729200L - 60L), dateline), Right(Date(2000, 1, 2)))
    assertEquals(midnight.reached(Instant.seconds(946729200L - 1800L), dateline), Right(Date(2000, 1, 1)))

  test("a reading past the calendar's end is refused by the trading day too"):
    assertEquals(nightAudit.reached(Instant.seconds(Long.MaxValue), zones.london), Left(Date.Error.Year))
    assertEquals(nightAudit.day(Instant.seconds(Long.MinValue), zones.london), Left(Date.Error.Year))
end ZoneSuite
