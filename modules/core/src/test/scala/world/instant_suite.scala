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

import world.timeGenerators.given

import munit.ScalaCheckSuite

import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class InstantSuite extends ScalaCheckSuite:

  private def moment(seconds: Long, nano: Int): Moment = Moment.of(seconds, nano).fold(e => fail(e.getMessage), identity)

  test("an instant is its epoch-second count, and a millisecond clock floors to the containing second"):
    assertEquals(Instant.seconds(7).seconds, 7L)
    assertEquals(Instant.millis(1500), Instant.seconds(1))
    assertEquals(Instant.millis(-1), Instant.seconds(-1))
    assertEquals(Instant.millis(-1000), Instant.seconds(-1))
    assertEquals(Instant.seconds(5).millis, 5000L)
    assert(Ordering[Instant].lt(Instant.seconds(-1), Instant.seconds(0)))

  test("the Unix epoch reads as 1970-01-01T00:00:00 in UTC, both ways"):
    assertEquals(Instant.seconds(0).utc, Right(DateTime("1970-01-01T00:00:00")))
    assertEquals(DateTime("1970-01-01T00:00:00").utc, Instant.seconds(0))

  test("a civil moment and its epoch second convert both ways, before the epoch too"):
    assertEquals(DateTime("2026-08-21T12:00:00").utc, Instant.seconds(1787313600L))
    assertEquals(Instant.seconds(1787313600L).utc.map(_.value), Right("2026-08-21T12:00:00"))
    assertEquals(Instant.seconds(-1).utc.map(_.value), Right("1969-12-31T23:59:59"))
    // The certificate-validity ceiling RFC 5280 writes as GeneralizedTime 99991231235959Z.
    assertEquals(Instant.seconds(253402300799L).utc.map(_.value), Right("9999-12-31T23:59:59"))
    assertEquals(DateTime("0001-01-01T00:00:00").utc, Instant.seconds(-62135596800L))

  property("every civil date-time reads back from the instant it denotes in UTC"):
    // 24:00 on the calendar's last day has no following day to read as.
    forAll((dt: DateTime) => dt.utc.utc == Right(dt) || dt == DateTime(Date(9999, 12, 31), Time.endOfDay))

  test("an instant beyond the calendar's years is the calendar's refusal"):
    assertEquals(Instant.seconds(Long.MaxValue).utc, Left(Date.Error.Year))
    assertEquals(Instant.seconds(Long.MinValue).utc, Left(Date.Error.Year))
    assertEquals(Instant.seconds(253402300800L).utc, Left(Date.Error.Year))
    assertEquals(Instant.seconds(-62135596801L).utc, Left(Date.Error.Year))

  test("a moment of seconds and nanos normalises the carry"):
    assertEquals(Moment.of(5, -1), Moment.of(4, 999999999))
    assertEquals(Moment.of(4, 1000000000), Moment.of(5, 0))
    assertEquals(Moment.of(7, 0), Right(Moment(Instant.seconds(7))))
    assertEquals(Moment.of(0, -1500000000).map(m => (m.seconds, m.nano)), Right((-2L, 500000000)))

  test("a nanosecond carry past the seconds range is a Range refusal"):
    assertEquals(Moment.of(Long.MaxValue, 1000000000), Left(Moment.Error.Range))
    assertEquals(Moment.of(Long.MinValue, -1), Left(Moment.Error.Range))
    assertEquals(Moment.of(Long.MaxValue, 999999999).map(_.seconds), Right(Long.MaxValue))
    assertEquals(Moment.of(Long.MinValue, 0).map(_.seconds), Right(Long.MinValue))

  test("an instant widens into a moment without loss, and a moment narrows only by its explicit floor"):
    assertEquals(Moment(Instant.seconds(1787313600L)).instant, Instant.seconds(1787313600L))
    assertEquals(moment(-1, 999999999).instant, Instant.seconds(-1))
    assertEquals(Moment(Instant.seconds(7)).value, "7")

  test("a moment of seconds and nanos has only the validated door"):
    assert
      (
        typeCheckErrors("val m: world.Moment = world.Moment(5L, -1)")
          .exists(_.message.contains("None of the overloaded alternatives of method apply in object Moment")))
    assertEquals(typeCheckErrors("val m: Either[world.Moment.Error.Range, world.Moment] = world.Moment.of(5L, -1)"), Nil)
    assertEquals(typeCheckErrors("world.Moment(world.Instant.seconds(5L))"), Nil)

  test("a moment's wire form is the seconds count with a trimmed fraction"):
    assertEquals(Moment.parse("1723456789.5").map(_.value), Right("1723456789.5"))
    assertEquals(Moment.parse("-0.5"), Right(moment(-1, 500000000)))
    assertEquals(Moment.parse("-0.5").map(_.value), Right("-0.5"))
    assertEquals(Moment.parse("1.123456789").map(_.nano), Right(123456789))
    assertEquals(Moment.parse("-9223372036854775808").map(_.seconds), Right(Long.MinValue))

  test("the moment reader refuses every shape outside the RFC 3339 secfrac form"):
    Vector("1.", "1.1234567890", "1e3", "١.5", "+1", ".5", "", "-", "1.-5").foreach { text =>
      assertEquals(Moment.parse(text), Left(Moment.Error.Form), text)
    }
    assertEquals(Moment.parse("12345678901234567890"), Left(Moment.Error.Form))
    assertEquals(Moment.parse("9223372036854775808"), Left(Moment.Error.Range))
    assertEquals(Moment.parse("-9223372036854775808.000000001"), Left(Moment.Error.Range))
    assertEquals(Moment.parse("9999999999999999999"), Left(Moment.Error.Range))
    assertEquals(Moment.parse("-9223372036854775809"), Left(Moment.Error.Range))

  test("a negative moment writes its fraction up from the second below, and every text reads back"):
    val written = Vector
      (
        moment(-2, 500000000) -> "-1.5",
        moment(-1, 999999999) -> "-0.000000001",
        moment(-1, 1) -> "-0.999999999",
        moment(-2, 0) -> "-2",
        moment(0, 0) -> "0",
        moment(10, 0) -> "10",
        moment(0, 120) -> "0.00000012",
        moment(Long.MaxValue, 999999999) -> "9223372036854775807.999999999",
        moment(Long.MaxValue, 0) -> "9223372036854775807",
        moment(Long.MinValue, 0) -> "-9223372036854775808",
        moment(Long.MinValue, 500000000) -> "-9223372036854775807.5",
        moment(Long.MinValue, 1) -> "-9223372036854775807.999999999"
      )
    written.foreach { (m, text) =>
      assertEquals(m.value, text)
      assertEquals(Moment.parse(text), Right(m), text)
    }
    assertEquals(Moment.parse("-0"), Right(moment(0, 0)))

  test("ingestion from a finer clock floors and the accessors reconstruct, within the Long range"):
    assertEquals(Moment.nanos(-1), moment(-1, 999999999))
    assertEquals(Moment.micros(1500000), moment(1, 500000000))
    assertEquals(Moment.micros(-1), moment(-1, 999999000))
    assertEquals(Moment.millis(1500).nanos, Right(1500000000L))
    assertEquals(moment(1, 5).millis, Right(1000L))
    assertEquals(moment(-1, 999999999).millis, Right(-1L))
    assertEquals(Moment(Instant.seconds(Long.MaxValue)).millis, Left(Moment.Error.Range))
    assertEquals(Moment(Instant.seconds(Long.MinValue / 1000)).millis, Right(Long.MinValue / 1000 * 1000))
    assert(Moment(Instant.seconds(Long.MaxValue / 1000000000)).micros.isRight)
    assertEquals(Moment(Instant.seconds(Long.MaxValue / 1000)).micros, Left(Moment.Error.Range))
    // A nanosecond count spans 1678 to 2262.
    assertEquals(Moment(Instant.seconds(9223372037L)).nanos, Left(Moment.Error.Range))

  test("each finer count reaches both ends of the Long range exactly, and one unit past either is refused"):
    def shifted(m: Moment, nanos: Int): Moment = moment(m.seconds, m.nano + nanos)
    assertEquals(Moment.nanos(Long.MinValue).nanos, Right(Long.MinValue))
    assertEquals(Moment.nanos(Long.MaxValue).nanos, Right(Long.MaxValue))
    assertEquals(Moment.micros(Long.MinValue).micros, Right(Long.MinValue))
    assertEquals(Moment.micros(Long.MaxValue).micros, Right(Long.MaxValue))
    assertEquals(Moment.millis(Long.MinValue).millis, Right(Long.MinValue))
    assertEquals(Moment.millis(Long.MaxValue).millis, Right(Long.MaxValue))
    assertEquals(shifted(Moment.nanos(Long.MinValue), -1).nanos, Left(Moment.Error.Range))
    assertEquals(shifted(Moment.nanos(Long.MaxValue), 1).nanos, Left(Moment.Error.Range))
    assertEquals(shifted(Moment.micros(Long.MinValue), -1).micros, Left(Moment.Error.Range))
    assertEquals(shifted(Moment.micros(Long.MaxValue), 1000).micros, Left(Moment.Error.Range))
    assertEquals(shifted(Moment.millis(Long.MinValue), -1).millis, Left(Moment.Error.Range))
    assertEquals(shifted(Moment.millis(Long.MaxValue), 1000000).millis, Left(Moment.Error.Range))
    // Within its last millisecond, the count still floors to the Long's end.
    assertEquals(shifted(Moment.millis(Long.MaxValue), 999999).millis, Right(Long.MaxValue))
    assertEquals(Moment(Instant.seconds(Long.MinValue)).millis, Left(Moment.Error.Range))

  property("a nanosecond count read as a moment reads back as the same count"):
    forAll(Gen.choose(Long.MinValue, Long.MaxValue))(n => Moment.nanos(n).nanos == Right(n))

  test("moments order by seconds then nanos, and carry no personal data"):
    assert(Ordering[Moment].lt(moment(1, 999999999), moment(2, 0)))
    assert(Ordering[Moment].lt(moment(-1, 0), moment(-1, 1)))
    assertEquals(summon[Classified[Moment]].classification, Classification.None)

  test("an offset reads RFC 3339's numeric offset, Z canonical at zero and -00:00 read as zero"):
    assertEquals(Offset.parse("+03:00").map(_.minutes), Right(180))
    assertEquals(Offset.parse("-00:30").map(_.value), Right("-00:30"))
    assertEquals(Offset.parse("+05:45").map(_.minutes), Right(345))
    assertEquals(Offset.parse("Z").map(_.value), Right("Z"))
    assertEquals(Offset.parse("z"), Right(Offset.utc))
    assertEquals(Offset.parse("-00:00"), Right(Offset.utc))
    assertEquals(Offset.parse("+00:00").map(_.value), Right("Z"))

  test("an offset's text refusals name the part that broke"):
    assertEquals(Offset.parse("+24:00"), Left(Offset.Error.Hour))
    assertEquals(Offset.parse("+03:60"), Left(Offset.Error.Minute))
    assertEquals(Offset.parse("+3:00"), Left(Offset.Error.Form))
    assertEquals(Offset.parse("03:00"), Left(Offset.Error.Form))
    assertEquals(Offset.parse("+٠٣:00"), Left(Offset.Error.Form))
    assertEquals(Offset.parse("UTC"), Left(Offset.Error.Form))

  test("an offset of a day or more is refused, the widest RFC 3339 writes is not"):
    assertEquals(Offset.of(1440), Left(Offset.Error.Range))
    assertEquals(Offset.of(-1440), Left(Offset.Error.Range))
    assertEquals(Offset.of(-1439).map(_.value), Right("-23:59"))
    assertEquals(Offset.of(1439).map(_.value), Right("+23:59"))
    assertEquals(Offset.of(Offset("+03:00").minutes).map(_.value), Right("+03:00"))
    assert(Ordering[Offset].lt(Offset("-03:00"), Offset.utc))

  test("an RFC 3339 date-time reads onto the timeline with its fraction and offset"):
    assertEquals(Stamp.parse("2026-08-21T12:00:00.123+03:00").map(_.instant), Right(Instant.seconds(1787302800L)))
    assertEquals(Stamp.parse("2026-08-21T12:00:00.123+03:00").map(_.moment), Right(moment(1787302800L, 123000000)))
    assertEquals(Stamp.parse("2026-08-21t09:00:00z").map(_.instant), Right(Instant.seconds(1787302800L)))

  // RFC 3339 s5.8's own examples.
  test("RFC 3339's examples read onto the timeline as the RFC describes them"):
    assertEquals
      (Stamp.parse("1985-04-12T23:20:50.52Z").map(s => (s.moment, s.value)),
       Right((moment(482196050L, 520000000), "1985-04-12T23:20:50.52Z")))
    assertEquals(Stamp.parse("1996-12-19T16:39:57-08:00").map(_.instant), Stamp.parse("1996-12-20T00:39:57Z").map(_.instant))
    assertEquals
      (Stamp.parse("1937-01-01T12:00:27.87+00:20").map(s => (s.instant, s.offset.minutes)), Right((Instant.seconds(-1041337173L), 20)))
    // Second 60 is a leap second, which civil time here does not carry.
    assertEquals(Stamp.parse("1990-12-31T23:59:60Z"), Left(Time.Error.Second))

  test("the writer's offset survives the round trip"):
    assertEquals(Stamp.parse("2026-08-21T12:00:00.123+03:00").map(_.value), Right("2026-08-21T12:00:00.123+03:00"))
    assertEquals(Stamp.parse("2026-01-01T01:00:00-03:00").map(_.value), Right("2026-01-01T01:00:00-03:00"))
    assertEquals(Stamp.parse("2026-01-01T01:00:00-03:00").map(_.instant.utc.map(_.value)), Right(Right("2026-01-01T04:00:00")))

  test("the timeline writes back at an offset, at whole seconds and with nanoseconds"):
    assertEquals(Instant.seconds(1787302800L).at(Offset("+03:00")).map(_.value), Right("2026-08-21T12:00:00+03:00"))
    assertEquals(moment(1787302800L, 5).at(Offset.utc).map(_.value), Right("2026-08-21T09:00:00.000000005Z"))
    assertEquals(moment(-1, 500000000).at(Offset("-05:00")).map(_.value), Right("1969-12-31T18:59:59.5-05:00"))
    assertEquals(Instant.seconds(253402300799L).at(Offset("+00:01")), Left(Date.Error.Year))

  property("a moment written at any offset reads back as the same moment"):
    forAll(Gen.choose(-62135596800L + 86400L, 253402300799L - 86400L), timeGenerators.nano, timeGenerators.offset) { (s, n, o) =>
      Moment.of(s, n).toOption.exists(m => m.at(o).toOption.exists(st => st.moment == m && st.offset == o))
    }

  test("a 24:00 civil time normalises through the timeline, and the grammar refuses what RFC 3339 refuses"):
    assertEquals(Stamp.of(DateTime(Date(2026, 8, 21), Time.endOfDay), Offset.utc).map(_.value), Right("2026-08-22T00:00:00Z"))
    assertEquals(Stamp.parse("2026-08-21T24:00:00+03:00").map(_.value), Right("2026-08-22T00:00:00+03:00"))
    assertEquals(Stamp.parse("2026-08-21T12:00:60Z"), Left(Time.Error.Second))
    assertEquals(Stamp.parse("2026-08-21 12:00:00Z"), Left(Stamp.Error.Form))
    assertEquals(Stamp.parse("2026-08-21T12:00Z"), Left(Stamp.Error.Form))
    assertEquals(Stamp.parse("2026-08-21T12:00:00.1234567890Z"), Left(Stamp.Error.Form))
    assertEquals(Stamp.parse("2026-08-21T12:00:00"), Left(Stamp.Error.Form))
    assertEquals(Stamp.parse("2026-08-21T12:00:00.Z"), Left(Stamp.Error.Form))

  test("a stamp's part refusals surface as their own concept's"):
    assertEquals(Stamp.parse("2026-01-01T10:00:00+24:00"), Left(Offset.Error.Hour))
    assertEquals(Stamp.parse("2026-02-30T10:00:00Z"), Left(Date.Error.Day))
    assertEquals(Stamp.parse("2026-01-01T25:00:00Z"), Left(Time.Error.Hour))
    assertEquals(Stamp.parse("9999-12-31T24:00:00Z"), Left(Date.Error.Year))

  test("a stamp's nanosecond is refused outside 0 to 999999999"):
    assertEquals(Stamp.of(DateTime("2026-01-01T00:00:00"), -1, Offset.utc), Left(Stamp.Error.Nano))
    assertEquals(Stamp.of(DateTime("2026-01-01T00:00:00"), 1000000000, Offset.utc), Left(Stamp.Error.Nano))
    assertEquals(Stamp.of(DateTime("2026-01-01T00:00:00"), 999999999, Offset.utc).map(_.nano), Right(999999999))

  test("a stamp's parse names the offset text refusals and not the offset range"):
    assertEquals
      (
        typeCheckErrors
          ("val r: Either[world.Stamp.Error.Form | world.Date.Error | world.Time.Error | world.Offset.Error.Text, world.Stamp] = world.Stamp.parse(\"x\")"),
        Nil
      )
    assertEquals(typeCheckErrors("val e: world.Offset.Error.Text = world.Offset.Error.Hour"), Nil)
    assert
      (
        typeCheckErrors("val e: world.Offset.Error.Text = world.Offset.Error.Range").exists
          (_.message.contains("Required: world.Offset.Error.Text")))

  test("stamps order by the instant they denote, then by their fraction"):
    assert(Ordering[Stamp].lt(Stamp("2026-08-21T12:00:00+03:00"), Stamp("2026-08-21T10:00:00Z")))
    assert(Ordering[Stamp].lt(Stamp("2026-08-21T12:00:00Z"), Stamp("2026-08-21T12:00:00.1Z")))
    assertEquals(summon[Classified[Stamp]].classification, Classification.None)

  test("offset, stamp and moment literals equal their validated forms"):
    assertEquals(Offset("+03:00").minutes, 180)
    assertEquals(Offset("Z"), Offset.utc)
    assertEquals
      (Stamp("2026-08-21T12:00:00.123+03:00"), Stamp.parse("2026-08-21T12:00:00.123+03:00").fold(e => fail(e.getMessage), identity))
    assertEquals(Moment("1700000000.5"), Moment.parse("1700000000.5").fold(e => fail(e.getMessage), identity))
    assertEquals(Moment("-1.5").value, "-1.5")

  test("an impossible offset, stamp or moment literal fails the build, and a non-constant one is directed to parse"):
    assert(typeCheckErrors("world.Offset(\"+24:00\")").exists(_.message.contains("invalid offset")))
    assert(typeCheckErrors("world.Stamp(\"2026-08-21T12:00:60Z\")").exists(_.message.contains("invalid stamp")))
    assert(typeCheckErrors("world.Moment(\"1e9\")").exists(_.message.contains("invalid moment")))
    assert(typeCheckErrors("{ val s = \"2026-08-21T12:00:00Z\"; world.Stamp(s) }").exists(_.message.contains("use Stamp.parse")))
    assert(typeCheckErrors("{ val m = \"1\"; world.Moment(m) }").exists(_.message.contains("use Moment.parse")))
    assertEquals(typeCheckErrors("world.Offset(\"+03:00\")"), Nil)
    assertEquals(typeCheckErrors("world.Stamp(\"2026-08-21T12:00:00Z\")"), Nil)
    assertEquals(typeCheckErrors("{ val s = \"2026-08-21T12:00:00Z\"; world.Stamp.parse(s) }"), Nil)
end InstantSuite
