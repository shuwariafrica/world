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

import munit.ScalaCheckSuite

import boilerplate.EnumSet
import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class RecurrenceSuite extends ScalaCheckSuite:

  private def recurrence(from: Date, rule: Recurrence.Rule, until: Recurrence.Until): Recurrence =
    Recurrence.of(from, rule, until).fold(e => fail(e.getMessage), identity)

  private def monthly(on: Recurrence.Day, from: Date): Recurrence = recurrence(from, Recurrence.Rule.Monthly(1, on), Recurrence.Until.Open)

  private val year2026 = Interval("2026-01-01/2026-12-31")

  test("a standing order on the 31st is omitted in a short month under the skipping policy"):
    assertEquals
      (
        monthly(Recurrence.Day.Fixed(31, Overflow.Skip), Date(2026, 1, 31)).occurrences(year2026).map(_.map(_.month)),
        Right(Vector(Month.January, Month.March, Month.May, Month.July, Month.August, Month.October, Month.December))
      )

  test("a standing order on the 31st falls on a short month's last day, or the next month's first, by its policy"):
    assertEquals
      (
        monthly(Recurrence.Day.Fixed(31, Overflow.Constrain), Date(2026, 1, 31)).occurrences(year2026).map(v => (v.size, v(1), v(3))),
        Right((12, Date(2026, 2, 28), Date(2026, 4, 30)))
      )
    assertEquals
      (
        monthly(Recurrence.Day.Fixed(31, Overflow.Forward), Date(2026, 1, 31)).occurrences(year2026).map(v => (v.size, v(1), v(2))),
        Right((12, Date(2026, 3, 1), Date(2026, 3, 31)))
      )

  test("a standing order on the 31st under the rejecting policy refuses at the first short month"):
    assertEquals(monthly(Recurrence.Day.Fixed(31, Overflow.Reject), Date(2026, 1, 31)).occurrences(year2026), Left(Date.Error.Day))

  test("the anchor fixes the phase, and the first occurrence is on or after it"):
    assertEquals
      (monthly(Recurrence.Day.Fixed(10, Overflow.Constrain), Date(2026, 1, 15)).next(Date(2026, 1, 15)), Right(Some(Date(2026, 2, 10))))
    assertEquals
      (
        monthly(Recurrence.Day.Last, Date(2026, 1, 1)).occurrences(Interval("2026-01-01/2026-03-31")),
        Right(Vector(Date(2026, 1, 31), Date(2026, 2, 28), Date(2026, 3, 31)))
      )

  test("the last Friday of each month is the nth weekday from the end"):
    assertEquals
      (
        monthly(Recurrence.Day.Nth(-1, Weekday.Friday), Date(2026, 7, 1)).occurrences(Interval("2026-07-01/2026-09-30")),
        Right(Vector(Date(2026, 7, 31), Date(2026, 8, 28), Date(2026, 9, 25)))
      )

  test("a month without a fifth Friday has no occurrence of it"):
    assertEquals
      (
        monthly(Recurrence.Day.Nth(5, Weekday.Friday), Date(2026, 7, 1)).occurrences(Interval("2026-07-01/2026-12-31")),
        Right(Vector(Date(2026, 7, 31), Date(2026, 10, 30)))
      )
    assertEquals
      (
        monthly(Recurrence.Day.Nth(-5, Weekday.Friday), Date(2026, 7, 1)).occurrences(Interval("2026-07-01/2026-12-31")),
        Right(Vector(Date(2026, 7, 3), Date(2026, 10, 2)))
      )

  test("a class on Tuesdays and Thursdays from its first Tuesday, five sessions long"):
    assertEquals
      (
        recurrence(Date(2026, 7, 21), Recurrence.Rule.Weekly(1, EnumSet(Weekday.Tuesday, Weekday.Thursday)), Recurrence.Until.Count(5))
          .occurrences(year2026),
        Right(Vector(Date(2026, 7, 21), Date(2026, 7, 23), Date(2026, 7, 28), Date(2026, 7, 30), Date(2026, 8, 4)))
      )

  test("a fortnightly rule counts its weeks from the anchor's own day"):
    // 22 January 2026 is a Thursday.
    assertEquals
      (
        recurrence(Date(2026, 1, 22), Recurrence.Rule.Weekly(2, EnumSet(Weekday.Thursday)), Recurrence.Until.Count(3)).occurrences
          (year2026),
        Right(Vector(Date(2026, 1, 22), Date(2026, 2, 5), Date(2026, 2, 19)))
      )

  test("a standing order on the 31st under a consumer's last-business-day policy is undecided past its holiday list"):
    // The list runs to the end of 2026: April 2026 lands on its last business day, February 2027 cannot be placed.
    val order = monthly(Recurrence.Day.Fixed(31, timeFixtures.LastBusiness), Date(2026, 1, 31))
    assertEquals(order.occurrences(Interval("2026-04-01/2026-04-30")), Right(Vector(Date(2026, 4, 30))))
    assertEquals(order.occurrences(Interval("2026-01-01/2027-03-31")), Left(Overflow.Error.Undecided(Date(2027, 2, 26))))

  test("a count of occurrences counts from the anchor, whatever interval is asked about"):
    assertEquals
      (
        recurrence(Date(2026, 1, 1), Recurrence.Rule.Daily(1), Recurrence.Until.Count(5)).occurrences(Interval("2026-01-03/2026-01-31")),
        Right(Vector(Date(2026, 1, 3), Date(2026, 1, 4), Date(2026, 1, 5)))
      )

  test("every tenth day from the anchor"):
    assertEquals
      (
        recurrence(Date(2026, 1, 1), Recurrence.Rule.Daily(10), Recurrence.Until.Open).occurrences(Interval(YearMonth(2026, 1))),
        Right(Vector(Date(2026, 1, 1), Date(2026, 1, 11), Date(2026, 1, 21), Date(2026, 1, 31)))
      )

  test("a triennial rent review runs to its last admissible day"):
    val review = Recurrence.Rule.Yearly(3, Month.March, Recurrence.Day.Fixed(1, Overflow.Constrain))
    assertEquals
      (
        recurrence(Date(2026, 3, 1), review, Recurrence.Until.Through(Date(2032, 12, 31))).occurrences(Interval("2026-01-01/2040-12-31")),
        Right(Vector(Date(2026, 3, 1), Date(2029, 3, 1), Date(2032, 3, 1)))
      )
    assertEquals(recurrence(Date(2026, 3, 1), review, Recurrence.Until.Open).next(Date(2026, 3, 1)), Right(Some(Date(2029, 3, 1))))
    assertEquals
      (recurrence(Date(2026, 3, 1), review, Recurrence.Until.Through(Date(2029, 3, 1))).next(Date(2026, 3, 1)),
       Right(Some(Date(2029, 3, 1))))

  test("a 29 February anniversary is omitted in common years, or kept on the 28th, by its policy"):
    val skipping = recurrence
      (Date(2024, 2, 29), Recurrence.Rule.Yearly(1, Month.February, Recurrence.Day.Fixed(29, Overflow.Skip)), Recurrence.Until.Open)
    assertEquals
      (skipping.occurrences(Interval("2024-01-01/2032-12-31")), Right(Vector(Date(2024, 2, 29), Date(2028, 2, 29), Date(2032, 2, 29))))
    val clamped =
      recurrence
        (Date(2024, 2, 29), Recurrence.Rule.Yearly(1, Month.February, Recurrence.Day.Fixed(29, Overflow.Constrain)), Recurrence.Until.Open)
    assertEquals(clamped.next(Date(2024, 2, 29)), Right(Some(Date(2025, 2, 28))))

  test("a VAT return due on the 20th rolls through the business calendar as a composition"):
    // 20 December 2026 is a Sunday.
    val kenya = BusinessCalendar(timeFixtures.kenya, Set(Date(2026, 12, 12), Date(2026, 12, 25), Date(2026, 12, 26)), year2026)
    assertEquals
      (
        monthly(Recurrence.Day.Fixed(20, Overflow.Constrain), Date(2026, 1, 1))
          .occurrences(Interval(YearMonth(2026, 12)))
          .map(_.map(kenya.roll(_, BusinessCalendar.Roll.Following))),
        Right(Vector(Right(Date(2026, 12, 21))))
      )

  test("a rule that never lands answers nothing, not a refusal from the calendar's last year"):
    val never = recurrence
      (Date(2026, 1, 1), Recurrence.Rule.Yearly(1, Month.February, Recurrence.Day.Fixed(30, Overflow.Skip)), Recurrence.Until.Open)
    assertEquals(never.occurrences(year2026), Right(Vector.empty[Date]))
    assertEquals(never.next(Date(2026, 6, 1)), Right(None))
    val april31 = recurrence
      (Date(2026, 4, 1), Recurrence.Rule.Monthly(12, Recurrence.Day.Fixed(31, Overflow.Skip)), Recurrence.Until.Through(Date(2030, 12, 31)))
    assertEquals(april31.occurrences(year2026), Right(Vector.empty[Date]))

  test("next answers none once the recurrence has ended or the calendar has"):
    assertEquals(recurrence(Date(2026, 1, 1), Recurrence.Rule.Daily(1), Recurrence.Until.Count(1)).next(Date(2026, 1, 1)), Right(None))
    assertEquals
      (
        recurrence
          (Date(9998, 6, 1), Recurrence.Rule.Yearly(1, Month.June, Recurrence.Day.Fixed(1, Overflow.Constrain)), Recurrence.Until.Open)
          .next(Date(9999, 6, 1)),
        Right(None)
      )
    assertEquals
      (
        recurrence(Date(2026, 1, 15), Recurrence.Rule.Weekly(613566756, EnumSet(Weekday.Thursday)), Recurrence.Until.Open).occurrences
          (year2026),
        Right(Vector(Date(2026, 1, 15)))
      )
    assertEquals
      (recurrence(Date(2026, 1, 1), Recurrence.Rule.Daily(1), Recurrence.Until.Through(Date(2026, 1, 3))).next(Date(2026, 1, 3)),
       Right(None))

  test("each refusal names the part of the rule that is wrong"):
    val open = Recurrence.Until.Open
    assertEquals(Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Daily(0), open), Left(Recurrence.Error.Every))
    assertEquals(Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Weekly(0, EnumSet(Weekday.Monday)), open), Left(Recurrence.Error.Every))
    assertEquals(Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Monthly(0, Recurrence.Day.Last), open), Left(Recurrence.Error.Every))
    assertEquals
      (Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Yearly(-1, Month.March, Recurrence.Day.Last), open), Left(Recurrence.Error.Every))
    assertEquals
      (Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Monthly(1, Recurrence.Day.Fixed(32, Overflow.Skip)), open),
       Left(Recurrence.Error.Day))
    assertEquals
      (Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Yearly(1, Month.March, Recurrence.Day.Fixed(0, Overflow.Skip)), open),
       Left(Recurrence.Error.Day))
    assertEquals
      (Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Monthly(1, Recurrence.Day.Nth(0, Weekday.Monday)), open), Left(Recurrence.Error.Nth))
    assertEquals
      (Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Monthly(1, Recurrence.Day.Nth(6, Weekday.Monday)), open), Left(Recurrence.Error.Nth))
    assertEquals
      (Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Monthly(1, Recurrence.Day.Nth(-6, Weekday.Monday)), open),
       Left(Recurrence.Error.Nth))
    assertEquals(Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Weekly(1, EnumSet.empty[Weekday]), open), Left(Recurrence.Error.Weekdays))
    assertEquals(Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Daily(1), Recurrence.Until.Count(0)), Left(Recurrence.Error.Count))
    assertEquals
      (Recurrence.of(Date(2026, 1, 1), Recurrence.Rule.Daily(1), Recurrence.Until.Through(Date(2025, 12, 31))),
       Left(Recurrence.Error.Through))

  property("a monthly day's occurrences lie in the interval, in order, on the day or the month's last"):
    forAll(Gen.choose(1, 31), Gen.choose(1, 6), timeGenerators.date) { (day, every, anchor) =>
      val rule = Recurrence.Rule.Monthly(every, Recurrence.Day.Fixed(day, Overflow.Constrain))
      val within = Interval.of(anchor, (anchor + Days(800)).getOrElse(Date(9999, 12, 31))).toOption
      within.forall { i =>
        Recurrence.of(anchor, rule, Recurrence.Until.Open).flatMap(_.occurrences(i)).toOption.exists { found =>
          found.forall(d => i.contains(d) && d.day == Math.min(day, d.yearMonth.length))
          && found.zip(found.drop(1)).forall((a, b) => Ordering[Date].lt(a, b))
        }
      }
    }
end RecurrenceSuite
