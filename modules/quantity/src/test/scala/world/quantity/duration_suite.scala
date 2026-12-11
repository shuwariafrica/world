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
package consumer

import world.Date
import world.DateTime
import world.Instant
import world.Moment
import world.Ratio
import world.Window
import world.quantity.*
import world.quantity.Measure.*

import munit.ScalaCheckSuite

import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class DurationSuite extends ScalaCheckSuite:

  private def moment(seconds: Long, nano: Int): Moment = Moment.of(seconds, nano).fold(e => fail(e.getMessage), identity)

  test("an appointment's end and start are a civil date-time plus or minus a duration"):
    val slot = DateTime("2026-07-26T14:30:00")
    assertEquals((slot + Minute(45)).map(_.value), Right("2026-07-26T15:15:00"))
    assertEquals((slot - Minute(30)).map(_.value), Right("2026-07-26T14:00:00"))
    assertEquals((slot + Second(0)).map(_.value), Right("2026-07-26T14:30:00"))

  test("civil arithmetic carries across midnight, month ends and leap days, either way"):
    assertEquals((DateTime("2026-07-26T23:30:00") + Hour(1)).map(_.value), Right("2026-07-27T00:30:00"))
    assertEquals((DateTime("2026-08-01T00:15:00") - Minute(30)).map(_.value), Right("2026-07-31T23:45:00"))
    assertEquals((DateTime("2028-02-28T23:00:00") + Hour(2)).map(_.value), Right("2028-02-29T01:00:00"))
    assertEquals((DateTime("2026-12-31T12:00:00") + Day(1)).map(_.value), Right("2027-01-01T12:00:00"))
    assertEquals((DateTime("2026-07-26T14:30:00") + Millisecond(2000)).map(_.value), Right("2026-07-26T14:30:02"))

  test("a duration finer than the second is the caller's rounding decision, refused at a civil date-time"):
    val slot = DateTime("2026-07-26T14:30:00")
    assertEquals(slot + Second(Ratio(1, 2)), Left(DateTime.Error.Precision))
    assertEquals(slot + Millisecond(1500), Left(DateTime.Error.Precision))
    assertEquals(slot - Nanosecond(1), Left(DateTime.Error.Precision))

  test("civil arithmetic past the calendar's years is the calendar's refusal"):
    assertEquals(DateTime("9999-12-31T23:30:00") + Hour(1), Left(Date.Error.Year))
    assertEquals(DateTime("0001-01-01T00:00:00") - Second(1), Left(Date.Error.Year))
    assertEquals(DateTime("2026-07-26T14:30:00") + Day(1L << 40), Left(Date.Error.Year))
    assertEquals(DateTime("2026-07-26T14:30:00") + Second(Long.MaxValue), Left(Date.Error.Year))
    assertEquals(DateTime("2026-07-26T14:30:00") + Second(Long.MinValue), Left(Date.Error.Year))

  test("a duration of more seconds than a Long holds is the calendar's refusal, whatever its low bits"):
    // 2^64 seconds and a day: its low 64 bits are one day.
    assertEquals(DateTime("2026-07-26T14:30:00") + Second(Ratio(BigInt(2).pow(64) + 86400)), Left(Date.Error.Year))
    assertEquals(DateTime("2026-07-26T14:30:00") - Second(Ratio(BigInt(2).pow(64) + 86400)), Left(Date.Error.Year))
    assertEquals(DateTime("2026-07-26T14:30:00") + Second(Ratio(BigInt(Long.MaxValue) + 1)), Left(Date.Error.Year))

  test("a weekend hire measures in hours between its civil date-times"):
    val hire = DateTime("2026-07-27T09:00:00") - DateTime("2026-07-24T17:00:00")
    assertEquals(hire.in(Hour).amount, Ratio(64))
    assertEquals((DateTime("2026-07-24T17:00:00") - DateTime("2026-07-27T09:00:00")).in(Hour).amount, Ratio(-64))
    assertEquals(DateTime("2026-07-24T17:00:00") - DateTime("2026-07-24T17:00:00"), Second(0))

  test("a shift's window measures its civil length"):
    val shift = Window.of(DateTime("2026-08-21T09:00:00"), DateTime("2026-08-21T17:30:00"))
    assertEquals(shift.map(_.length), Right(Second(30600)))
    assertEquals(shift.map(_.length.in(Hour).amount), Right(Ratio(17, 2)))

  test("elapsed time between instants is a duration in whole seconds"):
    assertEquals(Instant.seconds(4500) - Instant.seconds(1000), Second(3500))
    assertEquals(Instant.seconds(1000) - Instant.seconds(4500), Second(-3500))
    assertEquals((Instant.seconds(5400) - Instant.seconds(0)).in(Hour).amount, Ratio(3, 2))
    assertEquals
      (Instant.seconds(Long.MaxValue) - Instant.seconds(Long.MinValue), Second(Ratio(BigInt(Long.MaxValue) - BigInt(Long.MinValue))))

  test("an instant advances and retreats by a duration at the whole second"):
    assertEquals(Instant.seconds(100) + Minute(2), Right(Instant.seconds(220)))
    assertEquals(Instant.seconds(220) - Minute(2), Right(Instant.seconds(100)))
    assertEquals(Instant.seconds(0) - Day(1), Right(Instant.seconds(-86400)))

  test("a duration finer than the second is refused at an instant"):
    assertEquals(Instant.seconds(100) + Second(Ratio(1, 2)), Left(Instant.Error.Precision))
    assertEquals(Instant.seconds(100) - Millisecond(1), Left(Instant.Error.Precision))

  test("an instant past the epoch-second range is refused"):
    assertEquals(Instant.seconds(Long.MaxValue) + Second(1), Left(Instant.Error.Range))
    assertEquals(Instant.seconds(Long.MinValue) - Second(1), Left(Instant.Error.Range))
    assertEquals(Instant.seconds(Long.MaxValue - 1) + Second(1), Right(Instant.seconds(Long.MaxValue)))

  test("a certificate's validity window measures its length in days"):
    val validity = Window.of(Instant.seconds(1767225600L), Instant.seconds(1775001600L))
    assertEquals(validity.map(_.length.in(Day)), Right(Day(90)))
    assertEquals(Window.of(Instant.seconds(100), Instant.seconds(160)).map(_.length), Right(Second(60)))

  test("a moment span is exact to the nanosecond"):
    assertEquals((moment(3, 250000000) - moment(1, 500000000)).in(Millisecond).amount, Ratio(1750))
    assertEquals((moment(1, 0) - moment(1, 1)).in(Nanosecond).amount, Ratio(-1))
    assertEquals(moment(-1, 999999999) - moment(0, 0), Nanosecond(-1).in(Second))

  test("a moment advances and retreats at the nanosecond, carrying across seconds"):
    assertEquals(moment(1, 0) + Microsecond(1), Right(moment(1, 1000)))
    assertEquals(moment(1, 1000) - Microsecond(1), Right(moment(1, 0)))
    assertEquals(moment(1, 999999999) + Nanosecond(1), Right(moment(2, 0)))
    assertEquals(moment(2, 0) - Nanosecond(1), Right(moment(1, 999999999)))
    assertEquals(moment(0, 0) - Nanosecond(1), Right(moment(-1, 999999999)))
    assertEquals(moment(0, 5) + Hour(1), Right(moment(3600, 5)))

  test("a duration finer than the nanosecond is refused at a moment"):
    assertEquals(moment(0, 0) + Nanosecond(Ratio(1, 2)), Left(Moment.Error.Precision))
    assertEquals(moment(0, 0) - Nanosecond(Ratio(3, 2)), Left(Moment.Error.Precision))

  test("a moment past the 64-bit seconds range is refused"):
    assertEquals(moment(Long.MaxValue, 999999999) + Nanosecond(1), Left(Moment.Error.Range))
    assertEquals(moment(Long.MinValue, 0) - Nanosecond(1), Left(Moment.Error.Range))
    assertEquals(moment(Long.MaxValue, 999999998) + Nanosecond(1), Right(moment(Long.MaxValue, 999999999)))

  test("a trace span's window measures its length to the nanosecond"):
    val span = Window.of(moment(0, 0), moment(0, 500000000))
    assert(span.exists(_.length =~ Nanosecond(500000000)))
    assertEquals(Window.of(moment(10, 999999000), moment(11, 1000)).map(_.length.in(Microsecond).amount), Right(Ratio(2)))

  property("a civil date-time plus the span to another is that other"):
    forAll(generators.dateTime, generators.dateTime) { (a, b) =>
      assertEquals(a + (b - a), Right(b))
      assertEquals(b - (b - a), Right(a))
    }

  property("an instant plus the span to another is that other"):
    val second = Gen.choose(-1000000000000L, 1000000000000L).map(Instant.seconds)
    forAll(second, second) { (a, b) =>
      assertEquals(a + (b - a), Right(b))
    }

  property("a moment plus the span to another is that other, and advancing then retreating restores it"):
    forAll(generators.moment, generators.moment, generators.duration, Gen.choose(-1000000L, 1000000L)) { (a, b, unit, n) =>
      assertEquals(a + (b - a), Right(b))
      assertEquals((a + unit(n)).flatMap(_ - unit(n)), Right(a))
    }
end DurationSuite
