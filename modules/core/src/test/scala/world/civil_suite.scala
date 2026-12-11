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

import munit.FunSuite

class CivilSuite extends FunSuite:

  private def right[E <: Throwable, A](e: Either[E, A]): A = e.fold(error => fail(error.getMessage), identity)

  // `%0<width>d` in an ASCII-digit locale, apart from world's own writer.
  private def pad(n: Int, width: Int): String = (10000000000000000L + n).toString.takeRight(width)

  test("a date reads and writes the ISO 8601 extended calendar form"):
    assertEquals(Date.parse("2026-07-23").map(_.value), Right("2026-07-23"))
    assertEquals(Date.parse("2026-07-23"), Right(Date(2026, 7, 23)))
    assertEquals(Date(2026, 7, 23).year, 2026)
    assertEquals(Date(2026, 7, 23).month, Month.July)
    assertEquals(Date(2026, 7, 23).day, 23)

  test("29 February exists in leap years alone, the century rule included"):
    assert(Date.of(2024, 2, 29).isRight)
    assert(Date.of(2000, 2, 29).isRight)
    assertEquals(Date.of(2023, 2, 29), Left(Date.Error.Day))
    assertEquals(Date.of(1900, 2, 29), Left(Date.Error.Day))
    assertEquals(Date.of(2100, 2, 29), Left(Date.Error.Day))

  test("each component a date is built from is refused by its own arm"):
    assertEquals(Date.of(0, 1, 1), Left(Date.Error.Year))
    assertEquals(Date.of(10000, 1, 1), Left(Date.Error.Year))
    assertEquals(Date.of(2026, 13, 1), Left(Date.Error.Month))
    assertEquals(Date.of(2026, 0, 1), Left(Date.Error.Month))
    assertEquals(Date.of(2026, 4, 31), Left(Date.Error.Day))
    assertEquals(Date.of(2026, 1, 0), Left(Date.Error.Day))

  test("a date built from a typed month refuses only its year and its day"):
    assertEquals(Date.of(2026, Month.July, 23), Right(Date(2026, 7, 23)))
    assertEquals(Date.of(2026, Month.February, 29), Left(Date.Error.Day))
    assertEquals(Date.of(0, Month.January, 1), Left(Date.Error.Year))
    assertEquals(YearMonth.of(2026, Month.July), Right(YearMonth(2026, 7)))
    assertEquals(YearMonth.of(10000, Month.July), Left(YearMonth.Error.Year))

  test("a date's day count is the epoch day, and a count outside years 1 to 9999 is refused"):
    assertEquals(Date(1970, 1, 1).days, 0)
    assertEquals(Date(1969, 12, 31).days, -1)
    assertEquals(Date.days(20657L), Right(Date(2026, 7, 23)))
    assertEquals(Date.days(Date(1, 1, 1).days.toLong - 1), Left(Date.Error.Year))
    assertEquals(Date.days(Date(9999, 12, 31).days.toLong + 1), Left(Date.Error.Year))
    assertEquals(Date.days(Long.MaxValue), Left(Date.Error.Year))

  test("only the extended calendar form in ASCII digits reads as a date"):
    assertEquals(Date.parse("2026-02"), Left(Date.Error.Form))
    assertEquals(Date.parse("٢٠٢٦-07-23"), Left(Date.Error.Form))
    assertEquals(Date.parse("+123-01-01"), Left(Date.Error.Form))
    assertEquals(Date.parse("2026-02-30"), Left(Date.Error.Day))
    assertEquals(Date.parse("2026-13-01"), Left(Date.Error.Month))
    assertEquals(Date.parse("0000-01-01"), Left(Date.Error.Year))

  test("dates order by the day they denote"):
    assert(Ordering[Date].lt(Date(2024, 1, 1), Date(2024, 1, 2)))
    assert(Ordering[Date].lt(Date(1969, 12, 31), Date(1970, 1, 1)))
    assertEquals
      (Vector(Date(2026, 3, 1), Date(1, 1, 1), Date(9999, 12, 31)).sorted, Vector(Date(1, 1, 1), Date(2026, 3, 1), Date(9999, 12, 31)))

  test("a date knows its weekday, at the epoch and at both ends of the calendar"):
    assertEquals(Date(2026, 7, 23).weekday, Weekday.Thursday)
    assertEquals(Date(1970, 1, 1).weekday, Weekday.Thursday)
    assertEquals(Date(1969, 12, 31).weekday, Weekday.Wednesday)
    assertEquals(Date(1, 1, 1).weekday, Weekday.Monday)
    assertEquals(Date(9999, 12, 31).weekday, Weekday.Friday)

  test("the next weekday lies strictly after the date, and past the calendar's end is refused"):
    assertEquals(Date(2026, 7, 23).next(Weekday.Thursday), Right(Date(2026, 7, 30)))
    assertEquals(Date(2026, 7, 23).next(Weekday.Friday), Right(Date(2026, 7, 24)))
    assertEquals(Date(2026, 12, 31).next(Weekday.Monday), Right(Date(2027, 1, 4)))
    assertEquals(Date(9999, 12, 31).next(Weekday.Friday), Left(Date.Error.Year))

  test("an age counts completed anniversaries, its sign following the order of the dates"):
    val born = Date(2008, 7, 26)
    assertEquals(born.years(Date(2026, 7, 26)), 18L)
    assertEquals(born.years(Date(2026, 7, 25)), 17L)
    assertEquals(Date(2026, 1, 1).years(born), -17L)
    assertEquals(born.years(born), 0L)

  test("a 29 February birthday reaches its anniversary on 28 February in a common year"):
    val leapling = Date(2008, 2, 29)
    assertEquals(leapling.years(Date(2026, 2, 28)), 18L)
    assertEquals(leapling.years(Date(2026, 2, 27)), 17L)
    assertEquals(leapling.years(Date(2028, 2, 28)), 19L)
    assertEquals(leapling.years(Date(2028, 2, 29)), 20L)
    // A statute that reads the anniversary as 1 March composes it.
    assertEquals((leapling + Days(1)).map(_.years(Date(2026, 2, 28))), Right(17L))
    assertEquals((leapling + Days(1)).map(_.years(Date(2026, 3, 1))), Right(18L))

  test("completed months clamp the anniversary day, and a month or part thereof is one more"):
    assertEquals(Date(2026, 1, 31).months(Date(2026, 2, 28)), 1L)
    assertEquals(Date(2026, 1, 31).months(Date(2026, 2, 27)), 0L)
    assertEquals(Date(2026, 1, 31).months(Date(2026, 3, 31)), 2L)
    assertEquals(Date(2026, 3, 5).months(Date(2026, 1, 20)), -1L)
    val due = Date(2026, 1, 20)
    val paid = Date(2026, 3, 5)
    val completed = due.months(paid)
    val started = completed + (if due.plus(Months(completed.toInt), Overflow.Constrain) == Right(paid) then 0 else 1)
    assertEquals((completed, started), (1L, 2L))

  test("31 January plus a month lands where its policy says: clamped, refused, omitted or carried forward"):
    val jan31 = Date(2026, 1, 31)
    assertEquals(jan31.plus(Months(1), Overflow.Constrain), Right(Date(2026, 2, 28)))
    assertEquals(jan31.plus(Months(1), Overflow.Reject), Left(Date.Error.Day))
    assertEquals(jan31.plus(Months(1), Overflow.Skip), Right(None))
    assertEquals(jan31.plus(Months(1), Overflow.Forward), Right(Date(2026, 3, 1)))
    assertEquals(Date(2026, 1, 15).plus(Months(1), Overflow.Skip), Right(Some(Date(2026, 2, 15))))
    assertEquals(Date(2024, 1, 31).plus(Months(1), Overflow.Constrain), Right(Date(2024, 2, 29)))

  test("a 29 February anniversary a year on is omitted or clamped by its policy"):
    assertEquals(Date(2028, 2, 29).plus(Years(1), Overflow.Skip), Right(None))
    assertEquals(Date(2028, 2, 29).plus(Years(1), Overflow.Constrain), Right(Date(2029, 2, 28)))
    assertEquals(Date(2028, 2, 29).plus(Years(4), Overflow.Reject), Right(Date(2032, 2, 29)))
    assertEquals(Date(2026, 1, 31).plus(Years(1), Overflow.Constrain), Right(Date(2027, 1, 31)))

  test("month arithmetic past the calendar's end is the calendar's refusal under every policy"):
    assertEquals(Date(9999, 12, 1).plus(Months(1), Overflow.Constrain), Left(Date.Error.Year))
    assertEquals(Date(9999, 12, 1).plus(Months(1), Overflow.Skip), Left(Date.Error.Year))
    assertEquals(Date(1, 1, 31).plus(Months(-1), Overflow.Reject), Left(Date.Error.Year))
    assertEquals(Overflow.Forward.resolve(9999, 12, 32), Left(Date.Error.Year))
    assertEquals(Overflow.Forward.resolve(2026, 2, 30), Right(Date(2026, 3, 1)))
    assertEquals(Overflow.Constrain.resolve(10000, 1, 31), Left(Date.Error.Year))

  test("a consumer's overflow policy is one more instance: the last business day of the month"):
    val working = BusinessCalendar(timeFixtures.britain, Set.empty, Interval("2026-01-01/2026-12-31"))
    object LastBusiness extends Overflow.Total("last business day"):
      type Refusal = Date.Error.Year | Overflow.Error.Undecided
      def resolve(year: Int, month: Int, day: Int): Either[Refusal, Date] =
        YearMonth
          .of(year, month)
          .map(_.last)
          .left
          .map[Refusal](_ => Date.Error.Year)
          .flatMap
            (working.roll(_, BusinessCalendar.Roll.Preceding).left.map[Refusal] {
              case y: Date.Error.Year                   => y
              case BusinessCalendar.Error.Uncovered(on) => Overflow.Error.Undecided(on)
            })
    end LastBusiness
    // 28 February 2026 is a Saturday; February 2027 is past the holiday list.
    assertEquals(Date(2026, 1, 31).plus(Months(1), LastBusiness), Right(Date(2026, 2, 27)))
    assertEquals(Date(2027, 1, 31).plus(Months(1), LastBusiness), Left(Overflow.Error.Undecided(Date(2027, 2, 26))))
    assertEquals(LastBusiness.name, "last business day")

  test("a total policy's outcome is a date and a partial one's cannot be taken for one"):
    assertEquals
      (typeCheckErrors
         ("val d: Either[world.Date.Error, world.Date] = world.Date(2026, 1, 31).plus(world.Months(1), world.Overflow.Constrain)"),
       Nil)
    assert
      (typeCheckErrors("val d: Either[world.Date.Error, world.Date] = world.Date(2026, 1, 31).plus(world.Months(1), world.Overflow.Skip)")
        .exists(m => m.message.contains("world.Overflow.Skip.Out") && m.message.contains("Required: Either[world.Date.Error, world.Date]")))

  test("a constraining or skipping policy makes its caller handle only the calendar's range"):
    assertEquals
      (typeCheckErrors
         ("val d: Either[world.Date.Error.Year, world.Date] = world.Date(2026, 1, 31).plus(world.Months(1), world.Overflow.Constrain)"),
       Nil)
    assertEquals
      (
        typeCheckErrors
          ("val d: Either[world.Date.Error.Year, Option[world.Date]] = world.Date(2026, 1, 31).plus(world.Months(1), world.Overflow.Skip)"),
        Nil
      )

  test("the rejecting policy makes its caller handle the missing day"):
    assert
      (
        typeCheckErrors
          ("val d: Either[world.Date.Error.Year, world.Date] = world.Date(2026, 1, 31).plus(world.Months(1), world.Overflow.Reject)")
          .exists(_.message.contains("Found:    Either[world.Overflow.Reject.Refusal, world.Overflow.Reject.Out]")))
    assertEquals
      (
        typeCheckErrors
          ("val d: Either[world.Date.Error.Year | world.Date.Error.Day, world.Date] = world.Date(2026, 1, 31).plus(world.Months(1), world.Overflow.Reject)"),
        Nil
      )

  test("a time of day reads hh:mm or hh:mm:ss, each component exactly two ASCII digits"):
    assertEquals(Time.parse("14:30:05").map(_.value), Right("14:30:05"))
    assertEquals(Time.parse("14:30").map(_.value), Right("14:30:00"))
    assertEquals(Time.parse("1:30"), Left(Time.Error.Form))
    assertEquals(Time.parse("14:30:5"), Left(Time.Error.Form))
    assertEquals(Time.parse("014:30:05"), Left(Time.Error.Form))
    assertEquals(Time.parse("+4:00"), Left(Time.Error.Form))
    assertEquals(Time.parse("14:-5"), Left(Time.Error.Form))
    assertEquals(Time.parse("25:00"), Left(Time.Error.Hour))
    assertEquals(Time.parse("12:60"), Left(Time.Error.Minute))
    assertEquals(Time.parse("12:00:60"), Left(Time.Error.Second))

  test("each component a time is built from is refused by its own arm"):
    assertEquals(Time.of(14, 30).map(t => (t.hour, t.minute, t.second)), Right((14, 30, 0)))
    assertEquals(Time.of(25, 0, 0), Left(Time.Error.Hour))
    assertEquals(Time.of(-1, 0, 0), Left(Time.Error.Hour))
    assertEquals(Time.of(24, 0, 1), Left(Time.Error.Hour))
    assertEquals(Time.of(12, 60, 0), Left(Time.Error.Minute))
    assertEquals(Time.of(12, 0, 60), Left(Time.Error.Second))

  test("24:00:00 is the end of the day, after every other time of it"):
    assertEquals(Time.of(24, 0, 0).map(_.value), Right("24:00:00"))
    assertEquals(Time.of(24, 0), Right(Time.endOfDay))
    assert(Ordering[Time].gt(Time.endOfDay, Time(23, 59, 59)))
    assert(Ordering[Time].lt(Time.midnight, Time(0, 0, 1)))
    assertEquals(Time.midnight.value, "00:00:00")

  test("a date-time joins a date and a time with one T, and recovers both"):
    val receipt = DateTime.parse("2026-07-23T14:30:05")
    assertEquals(receipt.map(_.value), Right("2026-07-23T14:30:05"))
    assertEquals(receipt.map(dt => (dt.date, dt.time)), Right((Date(2026, 7, 23), Time(14, 30, 5))))
    // The second before the Unix epoch, where the packed day is negative.
    assertEquals(DateTime("1969-12-31T23:59:59").date, Date(1969, 12, 31))
    assertEquals(DateTime("1969-12-31T23:59:59").time, Time(23, 59, 59))

  test("24:00 on a day is the next day's midnight, and at the calendar's last day it stays the end of that day"):
    assertEquals(DateTime(Date(2026, 7, 23), Time.endOfDay), DateTime("2026-07-24T00:00:00"))
    assertEquals(DateTime.parse("2025-12-31T24:00"), Right(DateTime("2026-01-01T00:00:00")))
    assertEquals(DateTime(Date(9999, 12, 31), Time.endOfDay).value, "9999-12-31T24:00:00")

  test("date-times order across midnight"):
    assert(Ordering[DateTime].lt(DateTime("2026-07-23T23:59:59"), DateTime("2026-07-24T00:00:00")))
    assert(Ordering[DateTime].lt(DateTime("1969-12-31T23:59:59"), DateTime("1970-01-01T00:00:00")))

  test("a date-time's refusal is its date's or its time's own, unchanged"):
    assertEquals(DateTime.parse("2026-13-01T10:00"), Left(Date.Error.Month))
    assertEquals(DateTime.parse("2026-01-01T25:00"), Left(Time.Error.Hour))
    assertEquals(DateTime.parse("2026-02-30T10:00"), Left(Date.Error.Day))
    assertEquals(DateTime.parse("2026-01-01T10:5"), Left(Time.Error.Form))
    assertEquals(DateTime.parse("2026-07-23"), Left(DateTime.Error.Form))
    assertEquals(DateTime.parse("2026-07-23T10:00T11:00"), Left(DateTime.Error.Form))

  test("a year-month reads and writes YYYY-MM and knows its first day, last day and length"):
    assertEquals(YearMonth.parse("2002-03").map(_.value), Right("2002-03"))
    val july = Date(2026, 7, 26).yearMonth
    assertEquals(july, YearMonth(2026, 7))
    assertEquals((july.first, july.last, july.length), (Date(2026, 7, 1), Date(2026, 7, 31), 31))
    assertEquals(YearMonth(2028, 2).length, 29)
    assertEquals(YearMonth(1900, 2).length, 28)
    assertEquals(YearMonth(2000, 2).last, Date(2000, 2, 29))

  test("a year-month's refusals name the part that broke"):
    assertEquals(YearMonth.of(0, 1), Left(YearMonth.Error.Year))
    assertEquals(YearMonth.of(2026, 13), Left(YearMonth.Error.Month))
    assertEquals(YearMonth.parse("2026-13"), Left(YearMonth.Error.Month))
    assertEquals(YearMonth.parse("0000-01"), Left(YearMonth.Error.Year))
    assertEquals(YearMonth.parse("2026-7"), Left(YearMonth.Error.Form))
    assertEquals(YearMonth.parse("٢٠٠٢-03"), Left(YearMonth.Error.Form))
    assertEquals(YearMonth.parse("+200-03"), Left(YearMonth.Error.Form))

  test("month arithmetic on a year-month crosses years both ways and refuses past the calendar"):
    assertEquals(YearMonth(2026, 11) + Months(3), Right(YearMonth(2027, 2)))
    assertEquals(YearMonth(2027, 2) - Months(3), Right(YearMonth(2026, 11)))
    assertEquals(YearMonth(2027, 2) - YearMonth(2026, 11), Months(3))
    assertEquals(YearMonth(2026, 11) - YearMonth(2027, 2), Months(-3))
    assertEquals(YearMonth(9999, 12) + Months(1), Left(YearMonth.Error.Year))
    assertEquals(YearMonth(1, 1) - Months(1), Left(YearMonth.Error.Year))
    assertEquals(YearMonth(2026, 1) - Months(Int.MinValue), Left(YearMonth.Error.Year))
    assert(Ordering[YearMonth].lt(YearMonth(2026, 12), YearMonth(2027, 1)))

  test("a month resolves from its number and writes it back"):
    assertEquals(Month.from(7), Right(Month.July))
    assertEquals(Month.July.value, 7)
    assertEquals(Month.from(13), Left(Month.Error.Unknown))
    assertEquals(Month.from(0), Left(Month.Error.Unknown))
    assertEquals(Month.all.map(_.value), (1 to 12).toVector)
    assert(Month.all.forall(m => Month.from(m.value) == Right(m)))
    assertEquals(Month.all.sorted(using Ordering[Month]), Month.all)

  test("a week number follows the territory's first day and minimal days, across the year's edges"):
    assertEquals(timeFixtures.britain.number(Date(2026, 1, 1)), Week.Number(2026, 1))
    assertEquals(timeFixtures.britain.number(Date(2025, 12, 29)), Week.Number(2026, 1))
    assertEquals(timeFixtures.britain.number(Date(2026, 12, 31)), Week.Number(2026, 53))
    assertEquals(timeFixtures.britain.number(Date(2028, 1, 1)), Week.Number(2027, 52))
    assertEquals(timeFixtures.unitedStates.number(Date(2026, 1, 1)), Week.Number(2026, 1))
    assertEquals(timeFixtures.unitedStates.number(Date(2025, 12, 28)), Week.Number(2026, 1))
    assertEquals(timeFixtures.unitedStates.number(Date(2028, 1, 1)), Week.Number(2028, 1))
    assertEquals(timeFixtures.unitedStates.number(Date(2028, 1, 2)), Week.Number(2028, 2))

  test("the calendar's first days, with no prior week to belong to, are week one of year 1"):
    assertEquals(timeFixtures.unitedStates.number(Date(1, 1, 1)), Week.Number(1, 1))
    assertEquals(timeFixtures.britain.number(Date(1, 1, 1)), Week.Number(1, 1))
    assert(Ordering[Week.Number].lt(Week.Number(2027, 52), Week.Number(2028, 1)))

  // The 2006 ISDA Definitions s4.16's fractions, over ISDA's own worked period (1 November 2003 to
  // 1 May 2004, "EMU and Market Conventions") and the month-end cases each 30-day rule settles.
  test("each shipped basis gives its ISDA fraction over ISDA's worked period"):
    val start = Date(2003, 11, 1)
    val end = Date(2004, 5, 1)
    assertEquals(Basis.ActualActual.fraction(start, end), Ratio(61, 365) + Ratio(121, 366))
    assertEquals(Basis.Actual365F.fraction(start, end), Ratio(182, 365))
    assertEquals(Basis.Actual360.fraction(start, end), Ratio(182, 360))
    assertEquals(Basis.Thirty360.fraction(start, end), Ratio(180, 360))
    assertEquals(Basis.ThirtyE360.fraction(start, end), Ratio(180, 360))

  test("a half year's accrual from 1 January 2026 under the retail bases"):
    assertEquals(Basis.Actual365F.fraction(Date(2026, 1, 1), Date(2026, 7, 1)), Ratio(181, 365))
    assertEquals(Basis.Actual360.fraction(Date(2026, 1, 1), Date(2026, 7, 1)), Ratio(181, 360))
    assertEquals(Basis.Thirty360.fraction(Date(2026, 1, 1), Date(2026, 7, 1)), Ratio(180, 360))

  test("30E/360 caps both days at 30, the bond basis caps the 31st only after a 30th or 31st"):
    assertEquals(Basis.ThirtyE360.fraction(Date(2026, 2, 28), Date(2026, 3, 31)), Ratio(32, 360))
    assertEquals(Basis.Thirty360.fraction(Date(2026, 2, 28), Date(2026, 3, 31)), Ratio(33, 360))
    assertEquals(Basis.Thirty360.fraction(Date(2026, 1, 30), Date(2026, 3, 31)), Ratio(60, 360))
    assertEquals(Basis.Thirty360.fraction(Date(2026, 1, 31), Date(2026, 3, 31)), Ratio(60, 360))
    assertEquals(Basis.ThirtyE360.fraction(Date(2026, 1, 31), Date(2026, 3, 30)), Ratio(60, 360))

  test("actual/actual sums each year's days over that year's own length, and is signed"):
    assertEquals(Basis.ActualActual.fraction(Date(2024, 1, 1), Date(2025, 1, 1)), Ratio(1))
    assertEquals(Basis.ActualActual.fraction(Date(2023, 12, 1), Date(2024, 3, 1)), Ratio(31, 365) + Ratio(60, 366))
    assertEquals(Basis.ActualActual.fraction(Date(2024, 3, 1), Date(2023, 12, 1)), -(Ratio(31, 365) + Ratio(60, 366)))
    assertEquals(Basis.ActualActual.fraction(Date(2026, 7, 1), Date(2026, 7, 1)), Ratio(0))

  test("each basis carries the definitions' own name, and a market's convention joins as one more"):
    assertEquals
      (
        Vector(Basis.Actual365F, Basis.Actual360, Basis.Thirty360, Basis.ThirtyE360, Basis.ActualActual).map(_.name),
        Vector("Actual/365 (Fixed)", "Actual/360", "30/360", "30E/360", "Actual/Actual (ISDA)")
      )
    object Actual364 extends Basis("Actual/364"):
      def fraction(start: Date, end: Date): Ratio = Ratio.of((end - start).value, 364).fold(e => fail(e.getMessage), identity)
    assertEquals(Actual364.fraction(Date(2026, 1, 1), Date(2026, 7, 1)), Ratio(181, 364))

  test("a moment before the cutover belongs to the previous trading day"):
    val nightAudit = Trading(Time(4, 0))
    assertEquals(nightAudit.day(DateTime("2026-08-21T01:30:00")), Right(Date(2026, 8, 20)))
    assertEquals(nightAudit.day(DateTime("2026-08-21T04:00:00")), Right(Date(2026, 8, 21)))
    assertEquals(nightAudit.day(DateTime("2026-08-21T03:59:59")), Right(Date(2026, 8, 20)))
    assertEquals(nightAudit.opens(Date(2026, 8, 21)), DateTime("2026-08-21T04:00:00"))

  test("a midnight cutover is the civil day, and before the calendar's first day is refused"):
    assertEquals(Trading(Time.midnight).day(DateTime("2026-08-21T00:00:00")), Right(Date(2026, 8, 21)))
    assertEquals(Trading(Time.midnight).day(DateTime("2026-08-21T23:59:59")), Right(Date(2026, 8, 21)))
    assertEquals(Trading(Time(4, 0)).day(DateTime("0001-01-01T01:00:00")), Left(Date.Error.Year))

  test("the trading day is a window from one opening to the next, refused past the calendar's end"):
    assertEquals
      (Trading(Time(4, 0)).window(Date(2026, 8, 21)).map(w => (w.start.value, w.end.value)),
       Right(("2026-08-21T04:00:00", "2026-08-22T04:00:00")))
    assertEquals(Trading(Time(4, 0)).window(Date(9999, 12, 31)), Left(Date.Error.Year))

  test("every date, time, year-month, offset and fraction writes its fields zero-padded, as %0Nd does in ASCII"):
    assertEquals((1 to 9999).find(y => Date.of(y, 1, 1).map(_.value) != Right(pad(y, 4) + "-01-01")), None)
    val leapDays = for m <- 1 to 12; d <- 1 to right(YearMonth.of(2024, m)).length yield (m, d)
    assertEquals(leapDays.size, 366)
    assertEquals(leapDays.find((m, d) => Date.of(2024, m, d).map(_.value) != Right("2024-" + pad(m, 2) + "-" + pad(d, 2))), None)
    assertEquals
      ((0 until 86400).find
         (s =>
           Time.of(s / 3600, s / 60 % 60, s % 60).map(_.value) != Right
             (pad(s / 3600, 2) + ":" + pad(s / 60 % 60, 2) + ":" + pad(s % 60, 2))),
       None)
    assertEquals
      ((1 to 9999 by 7).find(y => (1 to 12).exists(m => YearMonth.of(y, m).map(_.value) != Right(pad(y, 4) + "-" + pad(m, 2)))), None)
    assertEquals
      ((-1439 to 1439)
         .filter(_ != 0)
         .find
           (o =>
             Offset.of(o).map(_.value) != Right((if o < 0 then "-" else "+") + pad(Math.abs(o) / 60, 2) + ":" + pad(Math.abs(o) % 60, 2))),
       None)
    assertEquals
      (
        Vector(1, 9, 10, 50, 99, 100, 1234, 12345, 123456, 1234567, 12345678, 100000000, 999999999).find
          (n =>
            Stamp.of(DateTime("2026-01-01T00:00:00"), n, Offset.utc).map(_.value)
              != Right("2026-01-01T00:00:00." + pad(n, 9).reverse.dropWhile(_ == '0').reverse + "Z")),
        None
      )

  test("civil literals equal what their validated doors build"):
    assertEquals(Date(2026, 7, 23), right(Date.of(2026, 7, 23)))
    assertEquals(Date("2026-07-23"), Date(2026, 7, 23))
    assertEquals(Time("06:00"), right(Time.of(6, 0)))
    assertEquals(Time(6, 0, 0), Time("06:00:00"))
    assertEquals(Time("24:00:00"), Time.endOfDay)
    assertEquals(DateTime("2026-07-23T14:30:05"), right(DateTime.parse("2026-07-23T14:30:05")))
    assertEquals(YearMonth("2026-07"), YearMonth(2026, 7))
    assertEquals(YearMonth(2026, 7), right(YearMonth.of(2026, 7)))

  test("an impossible civil literal fails the build with the reason its reader gives"):
    assert(typeCheckErrors("world.Date(2023, 2, 29)").exists(_.message.contains("invalid date: no such day in the month")))
    assert(typeCheckErrors("world.Date(\"23-07-2026\")").exists(_.message.contains("invalid date: not the ISO 8601 extended form")))
    assert(typeCheckErrors("world.Time(\"25:00\")").exists(_.message.contains("invalid time: hour outside 0 to 23")))
    assert(typeCheckErrors("world.Time(24, 1)").exists(_.message.contains("invalid time: hour outside 0 to 23")))
    assert
      (typeCheckErrors("world.DateTime(\"2026-02-30T00:00:00\")").exists(_.message.contains("invalid date-time: no such day in the month")))
    assert(typeCheckErrors("world.YearMonth(\"2026-13\")").exists(_.message.contains("invalid year-month: month outside 1 to 12")))
    assertEquals(typeCheckErrors("world.Date(2024, 2, 29)"), Nil)
    assertEquals(typeCheckErrors("world.Time(24, 0)"), Nil)
    assertEquals(typeCheckErrors("world.DateTime(\"2026-02-28T00:00:00\")"), Nil)
    assertEquals(typeCheckErrors("world.YearMonth(\"2026-12\")"), Nil)

  test("a civil literal from a value known only at run time is directed to its validated door"):
    assert(typeCheckErrors("{ val y = 2026; world.Date(y, 7, 23) }").exists(_.message.contains("use Date.of for runtime input")))
    assert(typeCheckErrors("{ val s = \"06:00\"; world.Time(s) }").exists(_.message.contains("use Time.parse for runtime input")))
    assert
      (typeCheckErrors("{ val s = \"2026-07\"; world.YearMonth(s) }").exists(_.message.contains("use YearMonth.parse for runtime input")))
    assertEquals(typeCheckErrors("{ val y = 2026; world.Date.of(y, 7, 23) }"), Nil)
    assertEquals(typeCheckErrors("{ val s = \"06:00\"; world.Time.parse(s) }"), Nil)

  test("a date does not compare with a time of day or with its own day count"):
    assert(typeCheckErrors("world.Date(2026, 7, 23) == world.Time(12, 0)").exists(_.message.contains("cannot be compared")))
    assert(typeCheckErrors("world.Date(2026, 7, 23) == 20657").exists(_.message.contains("cannot be compared")))
    assertEquals(typeCheckErrors("world.Date(2026, 7, 23) == world.Date(2026, 7, 24)"), Nil)

  test("a civil date carries no personal data"):
    assertEquals(summon[Classified[Date]].classification, Classification.None)

  test("text cut at a character keeps every field, the empty ones at either end among them"):
    // Every text of up to six characters over a letter and the separator.
    val texts = (0 to 6).flatMap(length => (0 until length).foldLeft(Vector(""))((acc, _) => acc.flatMap(t => Vector(t + "a", t + "-"))))
    texts.foreach { t =>
      val cut = ascii.fields(t, '-')
      assertEquals(cut.mkString("-"), t, t)
      assertEquals(cut.length, t.count(_ == '-') + 1, t)
    }
    assertEquals(ascii.fields("", '-').toVector, Vector(""))
    assertEquals(ascii.fields("a", '-').toVector, Vector("a"))
    assertEquals(ascii.fields("-a--b--", '-').toVector, Vector("", "a", "", "b", "", ""))
    assertEquals(ascii.fields("--", '-').toVector, Vector("", "", ""))

  test("a trailing separator is refused by every civil reader and literal"):
    assertEquals(Date.parse("2026-07-08-"), Left(Date.Error.Form))
    assertEquals(Time.parse("09:05:"), Left(Time.Error.Form))
    assertEquals(Time.parse("09:05:07:"), Left(Time.Error.Form))
    assertEquals(YearMonth.parse("2026-07-"), Left(YearMonth.Error.Form))
    assertEquals(DateTime.parse("2026-07-08T09:05T"), Left(DateTime.Error.Form))
    assert(typeCheckErrors("world.Date(\"2026-07-08-\")").exists(_.message.contains("invalid date: not the ISO 8601 extended form")))
    assert(typeCheckErrors("world.Time(\"09:05:\")").exists(_.message.contains("invalid time: not the ISO 8601 extended form")))
    assert
      (typeCheckErrors("world.YearMonth(\"2026-07-\")").exists(_.message.contains("invalid year-month: not the ISO 8601 extended form")))
    assert
      (
        typeCheckErrors("world.DateTime(\"2026-07-08T09:05T\")").exists
          (_.message.contains("invalid date-time: not the ISO 8601 extended form")))
    assert
      (
        typeCheckErrors("world.Interval(\"2026-01-01/2026-12-31/\")").exists
          (_.message.contains("invalid interval: not two dates joined by /")))

  test("each reader refuses its own separator added at any position of a text it reads"):
    def everywhere(text: String, separator: Char): Vector[String] =
      Vector.tabulate(text.length + 1)(i => text.substring(0, i) + separator + text.substring(i))
    everywhere("2026-07-08", '-').foreach(t => assert(Date.parse(t).isLeft, t))
    everywhere("09:05", ':').foreach(t => assert(Time.parse(t).isLeft, t))
    everywhere("09:05:07", ':').foreach(t => assert(Time.parse(t).isLeft, t))
    everywhere("2026-07", '-').foreach(t => assert(YearMonth.parse(t).isLeft, t))
    // A date-time carries three separators; each is refused wherever it is added.
    Vector('T', '-', ':').foreach(c => everywhere("2026-07-08T09:05", c).foreach(t => assert(DateTime.parse(t).isLeft, t)))
    everywhere("2026-01-01/2026-12-31", '/').foreach(t => assert(Interval.parse(t).isLeft, t))

  test("a date-time whose time is empty or ends in a separator is refused by the time's own reader"):
    assertEquals(DateTime.parse("2026-01-01T"), Left(Time.Error.Form))
    assertEquals(DateTime.parse("2026-07-08T09:05:"), Left(Time.Error.Form))
end CivilSuite
