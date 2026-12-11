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

import boilerplate.EnumSet

class TemporalSuite extends FunSuite:

  private def right[E <: Throwable, A](e: Either[E, A]): A = e.fold(error => fail(error.getMessage), identity)

  private val year2026 = Interval("2026-01-01/2026-12-31")
  // Kenya's 2026 public holidays as a deployment lists them: New Year, Good Friday, Easter Monday,
  // Labour, Madaraka, Mashujaa, Jamhuri (a Saturday), Christmas and Boxing Day.
  private val holidays2026 = Set
    (Date(2026, 1, 1),
     Date(2026, 4, 3),
     Date(2026, 4, 6),
     Date(2026, 5, 1),
     Date(2026, 6, 1),
     Date(2026, 10, 20),
     Date(2026, 12, 12),
     Date(2026, 12, 25),
     Date(2026, 12, 26))
  private val kenya2026 = BusinessCalendar(timeFixtures.kenya, holidays2026, year2026)
  // Kenya's land regulations: Monday to Friday, 6.00 a.m. to 6.00 p.m., excluding public holidays.
  private val landRegistry = BusinessCalendar(timeFixtures.kenya, holidays2026, year2026, right(Window.of(Time("06:00"), Time("18:00"))))
  private val british = BusinessCalendar.weekly(timeFixtures.britain)

  // Regulation (EEC, Euratom) 1182/71 art. 3: the event's day and hour excluded, expiry of the
  // corresponding date, a weekend or holiday end rolled forward, a period counted back never rolled.
  private val regulation = Counting
    (
      Counting.Start.Exclusive,
      Counting.End.Expiry,
      Counting.Reckoning.Corresponding,
      0,
      Counting.Hourly.FromNextHour,
      Some(BusinessCalendar.Roll.Following),
      Counting.Backward.Clear
    )
  // A corresponding-date practice: from the event's own moment, a month on.
  private val corresponding = Counting
    (Counting.Start.Inclusive,
     Counting.End.Moment,
     Counting.Reckoning.Corresponding,
     0,
     Counting.Hourly.FromMoment,
     None,
     Counting.Backward.Clear)
  private val unrolled = regulation.copy(roll = None)
  private val inclusiveExpiry = corresponding.copy(end = Counting.End.Expiry)
  private val exclusiveMoment = unrolled.copy(end = Counting.End.Moment)
  // FRCP 6(a): hours from the moment, an end on a weekend or legal holiday rolled to the next day
  // that is not, and a period before an event counted back to its last day, rolled backward.
  private val frcp = Counting
    (
      Counting.Start.Exclusive,
      Counting.End.Expiry,
      Counting.Reckoning.Corresponding,
      0,
      Counting.Hourly.FromMomentRolled,
      Some(BusinessCalendar.Roll.Following),
      Counting.Backward.Last(Some(BusinessCalendar.Roll.Preceding))
    )
  private val federal = BusinessCalendar.weekly(timeFixtures.unitedStates)
  private val received = DateTime("2026-01-15T10:00:00")

  private def at(h: Int, m: Int): Time = right(Time.of(h, m))
  private val span = OpeningHours.Span(at(8, 0), at(17, 0))
  private val shop = right
    (
      OpeningHours.of
        (
          Weekday.Monday -> span,
          Weekday.Tuesday -> span,
          Weekday.Wednesday -> span,
          Weekday.Thursday -> span,
          Weekday.Friday -> span,
          Weekday.Saturday -> OpeningHours.Span(at(8, 0), at(13, 0))
        ))
  // Christmas Day closed and Christmas Eve a short day over a weekday pattern; a bar whose Friday
  // runs past midnight.
  private val weekdays = OpeningHours
    .of((0 to 4).map(d => Weekday.fromOrdinal(d) -> span)*)
    .flatMap(_.except(Date(2026, 12, 25)))
    .flatMap(_.except(Date(2026, 12, 24), OpeningHours.Span(at(8, 0), at(12, 0))))
  private val bar = OpeningHours.of
    (Weekday.Friday -> OpeningHours.Span(at(20, 0), at(2, 0)), Weekday.Saturday -> OpeningHours.Span(at(20, 0), at(2, 0)))

  private def count(c: Counting, at: String, limit: Counting.Civil, calendar: BusinessCalendar): Either[String, String] =
    c.deadline(right(DateTime.parse(at)), limit, calendar).map(_.value).left.map(_.getMessage)

  private def months(c: Counting, at: String, n: Int): Either[String, String] =
    count(c, at, Counting.Limit.Months(Months(n)), BusinessCalendar.weekly(timeFixtures.germany))

  // A deadline in hours on the timeline, read back as the zone's civil time.
  private def hours(c: Counting, zone: Zone, at: String, n: Int, calendar: BusinessCalendar): Either[String, String] =
    c.deadline(zone.first(right(DateTime.parse(at))), zone, Counting.Limit.Hours(n), calendar)
      .left
      .map(_.getMessage)
      .flatMap(i => zone.civil(i).left.map(_.getMessage))
      .map(_.value)

  test("a weekend day and a listed holiday are not business days"):
    assertEquals(kenya2026.business(Date(2026, 12, 12)), Right(false))
    assertEquals(kenya2026.business(Date(2026, 10, 20)), Right(false))
    assertEquals(kenya2026.business(Date(2026, 12, 14)), Right(true))
    assert(kenya2026.rests(Date(2026, 12, 13)))
    assert(!kenya2026.rests(Date(2026, 10, 20)))

  test("a weekday the holiday list does not reach is refused, a rest day needs no list"):
    assertEquals(kenya2026.business(Date(2027, 1, 4)), Left(BusinessCalendar.Error.Uncovered(Date(2027, 1, 4))))
    assertEquals(kenya2026.business(Date(2027, 1, 2)), Right(false))
    assertEquals(kenya2026.business(Date(2025, 12, 31)), Left(BusinessCalendar.Error.Uncovered(Date(2025, 12, 31))))
    assertEquals(kenya2026.plus(Date(2026, 12, 30), 3), Left(BusinessCalendar.Error.Uncovered(Date(2027, 1, 1))))
    assertEquals
      (kenya2026.roll(Date(2027, 1, 2), BusinessCalendar.Roll.Following), Left(BusinessCalendar.Error.Uncovered(Date(2027, 1, 4))))

  test("the provisional reading judges an unreached weekday by its weekday, at the caller's word"):
    assertEquals(kenya2026.provisional.plus(Date(2026, 12, 30), 3), Right(Date(2027, 1, 4)))
    assertEquals(kenya2026.provisional.business(Date(2026, 12, 12)), Right(false))
    assertEquals(kenya2026.provisional.business(Date(2026, 10, 20)), Right(false))
    assert(BusinessCalendar.weekly(timeFixtures.kenya).plus(Date(2030, 1, 1), 10).isRight)

  test("Brunei's rest days are Friday and Sunday, and Saturday is a working day"):
    val brunei = BusinessCalendar.weekly(EnumSet(Weekday.Friday, Weekday.Sunday))
    assertEquals(brunei.business(Date(2027, 1, 1)), Right(false))
    assertEquals(brunei.business(Date(2027, 1, 2)), Right(true))
    assertEquals(brunei.business(Date(2027, 1, 3)), Right(false))
    assertEquals(brunei.plus(Date(2026, 12, 31), 2), Right(Date(2027, 1, 4)))

  test("a calendar built from a week rests on its whole weekend, listed in week order"):
    assertEquals(british.rest.toList, List(Weekday.Saturday, Weekday.Sunday))
    assertEquals(BusinessCalendar.weekly(timeFixtures.egypt).rest.toList, List(Weekday.Friday, Weekday.Saturday))
    assertEquals(BusinessCalendar.weekly(timeFixtures.uganda).rest.toList, List(Weekday.Sunday))
    assertEquals(kenya2026.rest.toList, List(Weekday.Saturday, Weekday.Sunday))
    assertEquals(kenya2026.rest, EnumSet(Weekday.Sunday, Weekday.Saturday))
    assertEquals
      (BusinessCalendar.weekly(Week(Weekday.Monday, 1, Weekday.Sunday, Weekday.Monday)).rest.toList, List(Weekday.Monday, Weekday.Sunday))

  test("the ISDA conventions roll forward, back, or forward within the month"):
    assertEquals(kenya2026.roll(Date(2026, 12, 12), BusinessCalendar.Roll.Following), Right(Date(2026, 12, 14)))
    assertEquals(kenya2026.roll(Date(2026, 12, 12), BusinessCalendar.Roll.Preceding), Right(Date(2026, 12, 11)))
    assertEquals(kenya2026.roll(Date(2026, 10, 31), BusinessCalendar.Roll.ModifiedFollowing), Right(Date(2026, 10, 30)))
    assertEquals(kenya2026.roll(Date(2026, 12, 14), BusinessCalendar.Roll.Preceding), Right(Date(2026, 12, 14)))
    // Easter: Good Friday to Easter Monday is four days without business.
    assertEquals(kenya2026.roll(Date(2026, 4, 3), BusinessCalendar.Roll.Following), Right(Date(2026, 4, 7)))
    assertEquals(kenya2026.roll(Date(2026, 4, 6), BusinessCalendar.Roll.Preceding), Right(Date(2026, 4, 2)))

  test("business-day addition walks both directions over weekends and holidays, and zero stands still"):
    assertEquals(kenya2026.plus(Date(2026, 12, 11), 1), Right(Date(2026, 12, 14)))
    assertEquals(kenya2026.plus(Date(2026, 12, 14), -1), Right(Date(2026, 12, 11)))
    assertEquals(kenya2026.plus(Date(2026, 12, 14), 0), Right(Date(2026, 12, 14)))
    assertEquals(kenya2026.plus(Date(2026, 10, 19), 1), Right(Date(2026, 10, 21)))
    assertEquals(kenya2026.plus(Date(2026, 4, 2), 2), Right(Date(2026, 4, 8)))

  test("a working window is the whole day where a statute states none"):
    assertEquals(kenya2026.hours, right(Window.of(Time.midnight, Time.endOfDay)))
    assertEquals(kenya2026.open(DateTime("2026-12-14T23:30:00")), Right(true))

  test("the registry is open inside its working window on a working day, closed outside it"):
    assertEquals(landRegistry.open(DateTime("2026-12-11T10:00:00")), Right(true))
    assertEquals(landRegistry.open(DateTime("2026-12-11T19:00:00")), Right(false))
    assertEquals(landRegistry.open(DateTime("2026-12-11T18:00:00")), Right(false))
    assertEquals(landRegistry.open(DateTime("2026-12-11T06:00:00")), Right(true))
    assertEquals(landRegistry.open(DateTime("2026-12-12T10:00:00")), Right(false))
    assertEquals(landRegistry.open(DateTime("2026-12-11T05:59:59")), Right(false))
    assertEquals(landRegistry.open(DateTime("2027-01-04T10:00:00")), Left(BusinessCalendar.Error.Uncovered(Date(2027, 1, 4))))

  test("a filing outside the window is received at the next working day's opening"):
    assertEquals(landRegistry.received(DateTime("2026-12-11T19:00:00")), Right(DateTime("2026-12-14T06:00:00")))
    assertEquals(landRegistry.received(DateTime("2026-12-11T10:00:00")), Right(DateTime("2026-12-11T10:00:00")))
    assertEquals(landRegistry.received(DateTime("2026-12-11T05:00:00")), Right(DateTime("2026-12-11T06:00:00")))
    assertEquals(landRegistry.received(DateTime("2026-12-12T12:00:00")), Right(DateTime("2026-12-14T06:00:00")))
    assertEquals(landRegistry.received(DateTime("2026-12-24T19:00:00")), Right(DateTime("2026-12-28T06:00:00")))

  test("a due date counts calendar days, and rolls to a business day where the rail requires"):
    assertEquals(kenya2026.due(Date(2026, 11, 12), Days(30)), Right(Date(2026, 12, 12)))
    assertEquals(kenya2026.due(Date(2026, 11, 12), Days(30), BusinessCalendar.Roll.Following), Right(Date(2026, 12, 14)))
    assertEquals(kenya2026.due(Date(9999, 12, 1), Days(31)), Left(Date.Error.Year))

  test("a 4-4-5 retail year from 1 February 2026 is twelve periods spanning 364 days"):
    val periods = right(Fiscal.periods(Date(2026, 2, 1), Fiscal.Pattern.FourFourFive))
    assertEquals(periods.size, 12)
    assertEquals(periods.head.start, Date(2026, 2, 1))
    assertEquals(periods.last.end, Date(2027, 1, 30))
    assertEquals(periods(2).days, Days(35))
    assert(periods.zip(periods.drop(1)).forall((a, b) => a.abuts(b)))

  test("each pattern lays out its own period lengths over the same 52 weeks"):
    val fourFiveFour = right(Fiscal.periods(Date(2026, 2, 1), Fiscal.Pattern.FourFiveFour))
    assertEquals(fourFiveFour(1).days, Days(35))
    assertEquals(fourFiveFour.last.end, Date(2027, 1, 30))
    val fiveFourFour = right(Fiscal.periods(Date(2026, 2, 1), Fiscal.Pattern.FiveFourFour))
    assertEquals(fiveFourFour.head.days, Days(35))
    assertEquals(fiveFourFour.last.end, Date(2027, 1, 30))

  test("a 53-week year states where its extra week sits, and a period under a week is refused"):
    assertEquals
      (Fiscal.periods(Date(2026, 2, 1), Fiscal.Pattern.FourFourFive.weeks.init :+ 6).map(p => (p.size, p.last.end)),
       Right((12, Date(2027, 2, 6))))
    assertEquals(Fiscal.periods(Date(2026, 2, 1), Vector(4, 0, 5)), Left(Fiscal.Error.Weeks))
    assertEquals(Fiscal.periods(Date(2026, 2, 1), Vector.empty), Left(Fiscal.Error.Weeks))
    assertEquals(Fiscal.periods(Date(9999, 12, 1), Fiscal.Pattern.FourFourFive), Left(Date.Error.Year))

  test("Kenya's government year starting in July holds March in its third quarter"):
    val year = Fiscal.starting(Month.July)
    val march = Date(2026, 3, 15)
    assertEquals((year.year(march), year.quarter(march), year.period(march)), (2025, 3, 9))
    assertEquals(year.first(march), Right(Date(2025, 7, 1)))
    assertEquals(year.last(march), Right(Date(2026, 6, 30)))
    assertEquals((year.year(Date(2026, 7, 1)), year.quarter(Date(2026, 7, 1)), year.period(Date(2026, 7, 1))), (2026, 1, 1))

  test("the UK tax year starting in April, and a year past the calendar refused"):
    val april = Fiscal.starting(Month.April)
    assertEquals(april.first(Date(2026, 3, 31)), Right(Date(2025, 4, 1)))
    assertEquals(april.first(Date(2026, 4, 1)), Right(Date(2026, 4, 1)))
    assertEquals(april.last(Date(9999, 6, 1)), Left(Date.Error.Year))
    assertEquals(Fiscal.starting(Month.January).last(Date(2026, 5, 1)), Right(Date(2026, 12, 31)))

  test("a fiscal year starts from a calendar month and no other number"):
    assertEquals(typeCheckErrors("world.Fiscal.starting(world.Month.July)"), Nil)
    assert(typeCheckErrors("world.Fiscal.starting(13)").exists(_.message.contains("Required: world.Month")))

  test("a shop is open inside a posted span, closed at its close and on a day it does not post"):
    assert(shop.open(Weekday.Wednesday, at(10, 0)))
    assert(shop.open(Weekday.Wednesday, at(8, 0)))
    assert(!shop.open(Weekday.Wednesday, at(17, 0)))
    assert(!shop.open(Weekday.Sunday, at(10, 0)))

  test("a span past midnight belongs to the day it opens on"):
    val club = right(OpeningHours.of(Weekday.Friday -> OpeningHours.Span(at(20, 0), at(2, 0))))
    assert(club.open(Weekday.Friday, at(23, 0)))
    assert(club.open(Weekday.Saturday, at(1, 0)))
    assert(!club.open(Weekday.Saturday, at(3, 0)))
    assert(!club.open(Weekday.Friday, at(1, 0)))

  test("an open equal to its close posts the full day, and a close at 24:00 ends the same day"):
    val allDay = right(OpeningHours.of(Weekday.Monday -> OpeningHours.Span(at(8, 0), at(8, 0))))
    assert(allDay.open(Weekday.Monday, at(12, 0)) && allDay.open(Weekday.Tuesday, at(7, 0)) && !allDay.open(Weekday.Monday, at(7, 0)))
    val late = right(OpeningHours.of(Weekday.Monday -> OpeningHours.Span(at(22, 0), Time.endOfDay)))
    assert(late.open(Weekday.Monday, at(23, 30)))
    assert(!late.open(Weekday.Tuesday, at(0, 30)))

  test("overlapping postings are refused on the day the later one opens"):
    assertEquals
      (OpeningHours.of(Weekday.Monday -> span, Weekday.Monday -> OpeningHours.Span(at(16, 0), at(20, 0))),
       Left(OpeningHours.Error.Overlap(Weekday.Monday)))
    assertEquals
      (OpeningHours.of(Weekday.Sunday -> OpeningHours.Span(at(22, 0), at(9, 0)), Weekday.Monday -> span),
       Left(OpeningHours.Error.Overlap(Weekday.Monday)))
    assert
      (
        OpeningHours
          .of(Weekday.Monday -> OpeningHours.Span(at(8, 0), at(12, 0)), Weekday.Monday -> OpeningHours.Span(at(12, 0), at(17, 0)))
          .isRight)

  test("the next opening scans across the week's wrap"):
    assertEquals(shop.next(Weekday.Wednesday, at(10, 0)), Some((Weekday.Thursday, at(8, 0))))
    assertEquals(shop.next(Weekday.Saturday, at(14, 0)), Some((Weekday.Monday, at(8, 0))))
    assertEquals(shop.next(Weekday.Wednesday, at(7, 0)), Some((Weekday.Wednesday, at(8, 0))))

  test("the civil date-time overloads read the clock's now and date the next opening"):
    assert(shop.open(DateTime("2026-07-22T10:00:00")))
    assert(!shop.open(DateTime("2026-07-26T10:00:00")))
    assertEquals(shop.next(DateTime("2026-07-25T14:00:00")), Right(Some(DateTime("2026-07-27T08:00:00"))))
    assertEquals(shop.next(DateTime("2026-07-22T07:00:00")), Right(Some(DateTime("2026-07-22T08:00:00"))))
    assertEquals(shop.next(DateTime("2026-07-22T08:00:00")), Right(Some(DateTime("2026-07-23T08:00:00"))))

  test("a pattern open one day a week wraps to the same weekday a week on"):
    val mondays = right(OpeningHours.of(Weekday.Monday -> OpeningHours.Span(at(9, 0), at(12, 0))))
    assertEquals(mondays.next(DateTime("2026-09-28T10:00:00")), Right(Some(DateTime("2026-10-05T09:00:00"))))
    assertEquals(mondays.next(DateTime("2026-09-28T08:00:00")), Right(Some(DateTime("2026-09-28T09:00:00"))))

  test("a dated exception replaces its date's spans, closed all day or short"):
    val h = right(weekdays)
    assert(!h.open(DateTime("2026-12-25T10:00:00")))
    assert(h.open(DateTime("2026-12-24T09:00:00")))
    assert(!h.open(DateTime("2026-12-24T13:00:00")))
    assert(h.open(DateTime("2026-12-23T16:00:00")))
    assertEquals(h.on(Date(2026, 12, 25)), Vector.empty)
    assertEquals(h.on(Date(2026, 12, 24)), Vector(OpeningHours.Span(at(8, 0), at(12, 0))))
    assertEquals(h.posted(Weekday.Friday), Vector(span))

  test("the next opening skips an exception's closed date"):
    val h = right(weekdays)
    assertEquals(h.next(DateTime("2026-12-24T13:00:00")), Right(Some(DateTime("2026-12-28T08:00:00"))))
    assertEquals(h.next(DateTime("2026-12-24T07:00:00")), Right(Some(DateTime("2026-12-24T08:00:00"))))

  test("posted spans given out of order open in opening order"):
    val split = right
      (OpeningHours.of(Weekday.Monday -> OpeningHours.Span(at(14, 0), at(17, 0)), Weekday.Monday -> OpeningHours.Span(at(8, 0), at(12, 0))))
    assertEquals(split.next(DateTime("2026-12-14T07:00:00")), Right(Some(DateTime("2026-12-14T08:00:00"))))
    assertEquals(split.posted(Weekday.Monday).map(_.opens), Vector(at(8, 0), at(14, 0)))

  test("an exception's spans given out of order open in opening order"):
    val h = right
      (weekdays.flatMap(_.except(Date(2026, 12, 23), OpeningHours.Span(at(14, 0), at(17, 0)), OpeningHours.Span(at(8, 0), at(12, 0)))))
    assertEquals(h.next(DateTime("2026-12-23T07:00:00")), Right(Some(DateTime("2026-12-23T08:00:00"))))
    assertEquals(h.on(Date(2026, 12, 23)).map(_.opens), Vector(at(8, 0), at(14, 0)))

  test("a closed Friday takes its span past midnight with it, a posted one runs on"):
    val h = right(bar.flatMap(_.except(Date(2026, 12, 25))))
    assert(!h.open(DateTime("2026-12-26T01:00:00")))
    assert(h.open(DateTime("2026-12-19T01:00:00")))
    assertEquals(h.next(DateTime("2026-12-25T19:00:00")), Right(Some(DateTime("2026-12-26T20:00:00"))))

  test("an exception overlapping itself or the span running into its date is refused"):
    assertEquals
      (bar.flatMap(_.except(Date(2026, 12, 26), OpeningHours.Span(at(0, 30), at(3, 0)))),
       Left(OpeningHours.Error.Clash(Date(2026, 12, 26))))
    assertEquals
      (
        weekdays.flatMap(_.except(Date(2026, 12, 23), OpeningHours.Span(at(8, 0), at(12, 0)), OpeningHours.Span(at(11, 0), at(14, 0)))),
        Left(OpeningHours.Error.Clash(Date(2026, 12, 23)))
      )
    assert(bar.flatMap(_.except(Date(2026, 12, 26), OpeningHours.Span(at(2, 0), at(3, 0)))).isRight)

  test("a pattern with no opening transition answers none, and open says which"):
    val closed = right(OpeningHours.of())
    assertEquals(closed.next(Weekday.Monday, at(9, 0)), None)
    assert(!closed.open(Weekday.Monday, at(9, 0)))
    assertEquals(closed.next(DateTime("2026-07-22T10:00:00")), Right(None))
    val always = right(OpeningHours.of((0 to 6).map(d => Weekday.fromOrdinal(d) -> OpeningHours.Span(at(0, 0), at(0, 0)))*))
    assertEquals(always.next(Weekday.Monday, at(9, 0)), None)
    assert(always.open(Weekday.Monday, at(9, 0)))

  test("a month under the regulation ends with the expiry of the date bearing the event day's number, rolled"):
    // 15 February 2026 is a Sunday.
    assertEquals(regulation.deadline(received, Counting.Limit.Months(Months(1)), british).map(_.value), Right("2026-02-17T00:00:00"))

  test("the corresponding-date practice keeps the event's own time, clamped to the month's last day"):
    assertEquals(corresponding.deadline(received, Counting.Limit.Months(Months(1)), british).map(_.value), Right("2026-02-15T10:00:00"))
    assertEquals(count(corresponding, "2026-01-31T10:00:00", Counting.Limit.Months(Months(1)), british), Right("2026-02-28T10:00:00"))

  test("days exclude the event's day and the last day is the nth"):
    assertEquals(regulation.deadline(received, Counting.Limit.Days(Days(14)), british).map(_.value), Right("2026-01-30T00:00:00"))

  test("a last day on the weekend rolls to the following working day"):
    // Sixteen days from 16 January end on Saturday 31 January; Monday 2 February's expiry closes the period.
    assertEquals(regulation.deadline(received, Counting.Limit.Days(Days(16)), british).map(_.value), Right("2026-02-03T00:00:00"))
    assertEquals(unrolled.deadline(received, Counting.Limit.Days(Days(16)), british).map(_.value), Right("2026-02-01T00:00:00"))

  test("preceding and modified-following rolls delegate to the calendar"):
    assertEquals
      (
        regulation
          .copy(roll = Some(BusinessCalendar.Roll.Preceding))
          .deadline(received, Counting.Limit.Days(Days(16)), british)
          .map(_.value),
        Right("2026-01-31T00:00:00")
      )
    assertEquals
      (
        regulation
          .copy(roll = Some(BusinessCalendar.Roll.ModifiedFollowing))
          .deadline(received, Counting.Limit.Days(Days(16)), british)
          .map(_.value),
        Right("2026-01-31T00:00:00")
      )

  test("the regulation's hours exclude the event's hour, the corresponding practice runs from the moment"):
    assertEquals(hours(regulation, Zone.utc, "2026-01-15T10:30:00", 72, british), Right("2026-01-18T11:00:00"))
    assertEquals(hours(corresponding, Zone.utc, "2026-01-15T10:30:00", 72, british), Right("2026-01-18T10:30:00"))

  test("an event past the calendar's last year is refused, not counted"):
    assertEquals(regulation.deadline(Instant.seconds(253402300800L), Zone.utc, Counting.Limit.Hours(1), british), Left(Date.Error.Year))
    assertEquals(regulation.deadline(DateTime("9999-12-31T00:00:00"), Counting.Limit.Days(Days(1)), british), Left(Date.Error.Year))

  // A breach notice's 72 hours across both 2026 London changes: aware at noon BST on Friday 23
  // October, seventy-two elapsed hours end at 11:00 GMT on the 26th; aware at noon GMT on 27
  // March, they end at 13:00 BST on the 30th.
  test("a period in hours runs its whole hours across London's daylight-saving changes"):
    val london = timeFixtures.zones.london
    assertEquals(hours(corresponding, london, "2026-10-23T12:00:00", 72, british), Right("2026-10-26T11:00:00"))
    assertEquals(hours(corresponding, london, "2026-03-27T12:00:00", 72, british), Right("2026-03-30T13:00:00"))
    assertEquals(hours(regulation, london, "2026-10-23T12:30:00", 72, british), Right("2026-10-26T12:00:00"))

  // At 00:30 UTC on 25 October 2026 London read 01:30 BST, so the next hour began at 01:00 UTC; at
  // 01:30 UTC it read 01:30 GMT, and the hour counted back from begins there.
  test("an event in the hour London repeats counts from the showing it fell in"):
    val london = timeFixtures.zones.london
    def shown(e: Either[BusinessCalendar.Refusal, Instant]): Either[String, String] =
      e.left.map(_.getMessage).flatMap(i => Zone.utc.civil(i).left.map(_.getMessage)).map(_.value)
    assertEquals
      (shown(regulation.deadline(DateTime("2026-10-25T00:30:00").utc, london, Counting.Limit.Hours(1), british)),
       Right("2026-10-25T02:00:00"))
    assertEquals
      (shown(regulation.deadline(DateTime("2026-10-25T01:30:00").utc, london, Counting.Limit.Hours(-1), british)),
       Right("2026-10-25T00:00:00"))

  // A request received in Nairobi at 10:00 on 15 January 2026: a month under the regulation ends
  // with the expiry of Monday 16 February, rolled off Sunday the 15th.
  test("a month counted from an instant in Nairobi ends where Nairobi's clock first shows the deadline"):
    val nairobi = timeFixtures.zones.nairobi
    val deadline = regulation.deadline(nairobi.first(received), nairobi, Counting.Limit.Months(Months(1)), british)
    assertEquals(deadline.map(_.seconds), Right(DateTime("2026-02-16T21:00:00").utc.seconds))
    assertEquals(deadline.toOption.flatMap(i => nairobi.civil(i).toOption).map(_.value), Some("2026-02-17T00:00:00"))

  test("the inclusive-expiry convention closes at the event day's own count"):
    assertEquals(inclusiveExpiry.deadline(received, Counting.Limit.Days(Days(14)), british).map(_.value), Right("2026-01-29T00:00:00"))
    assertEquals(inclusiveExpiry.deadline(received, Counting.Limit.Months(Months(1)), british).map(_.value), Right("2026-02-16T00:00:00"))

  test("the exclusive-moment convention runs from the next day's start"):
    assertEquals(exclusiveMoment.deadline(received, Counting.Limit.Days(Days(14)), british).map(_.value), Right("2026-01-30T00:00:00"))
    assertEquals(exclusiveMoment.deadline(received, Counting.Limit.Months(Months(1)), british).map(_.value), Right("2026-02-16T00:00:00"))

  test("a statutory count that must judge an unreached weekday refuses, and counts provisionally on request"):
    // Fourteen days from 20 December end on Sunday 3 January 2027; the roll must judge Monday 4 January.
    assertEquals
      (regulation.deadline(DateTime("2026-12-20T09:00:00"), Counting.Limit.Days(Days(14)), kenya2026),
       Left(BusinessCalendar.Error.Uncovered(Date(2027, 1, 4))))
    assertEquals
      (regulation.deadline(DateTime("2026-12-20T09:00:00"), Counting.Limit.Days(Days(14)), kenya2026.provisional).map(_.value),
       Right("2027-01-05T00:00:00"))
    assertEquals
      (regulation.deadline(DateTime("2026-12-01T09:00:00"), Counting.Limit.Days(Days(14)), kenya2026).map(_.value),
       Right("2026-12-16T00:00:00"))

  // A due day's shift off an excluded day, as each obligation's law reads it: none, later, earlier;
  // and earlier for paper with the statutory day standing for electronic filing, two counts of one
  // period. Twenty days from 30 November end on Sunday 20 December.
  test("each statutory shift of a due day is a roll, and an electronic variant is a second count"):
    val weekly = BusinessCalendar.weekly(timeFixtures.kenya)
    def due(roll: Option[BusinessCalendar.Roll]) = count
      (regulation.copy(roll = roll), "2026-11-30T12:00:00", Counting.Limit.Days(Days(20)), weekly)
    assertEquals(due(None), Right("2026-12-21T00:00:00"))
    assertEquals(due(Some(BusinessCalendar.Roll.Following)), Right("2026-12-22T00:00:00"))
    assertEquals(due(Some(BusinessCalendar.Roll.Preceding)), Right("2026-12-19T00:00:00"))

  // CPR r. 2.8's examples: clear days, and a period of five days or fewer not counting a weekend.
  // The rule's page dates from 2023, when 20 October was a Friday; 2.8(4)'s Monday 20 October is 2025's.
  test("CPR's clear days land on the rule's own example dates, forward and backward"):
    val clear = Counting
      (Counting.Start.Exclusive,
       Counting.End.Expiry,
       Counting.Reckoning.Corresponding,
       5,
       Counting.Hourly.FromNextHour,
       None,
       Counting.Backward.Clear)
    // (ii) notice on 1 October, at least 28 days: the earliest hearing is 30 October.
    assertEquals(count(clear, "2023-10-01T09:00:00", Counting.Limit.Days(Days(28)), british), Right("2023-10-30T00:00:00"))
    // (iii) served 2 October, within 14 days: the last day is 16 October.
    assertEquals(count(clear, "2023-10-02T09:00:00", Counting.Limit.Days(Days(14)), british), Right("2023-10-17T00:00:00"))
    // (i) at least 3 days before a hearing on Friday 20 October: the last date for service is Monday 16 October.
    assertEquals(count(clear, "2023-10-20T09:00:00", Counting.Limit.Days(Days(-3)), british), Right("2023-10-17T00:00:00"))
    // 2.8(4): before a hearing on Monday 20 October 2025, the weekend not counted: the last date is Tuesday 14 October.
    assertEquals(count(clear, "2025-10-20T09:00:00", Counting.Limit.Days(Days(-3)), british), Right("2025-10-15T00:00:00"))

  test("a period of months ends on the event day's number, or the month's last day where it has none (C-171/03, BGB s.187(1))"):
    assertEquals(months(unrolled, "2026-01-15T10:00:00", 1), Right("2026-02-16T00:00:00"))
    assertEquals(months(unrolled, "2026-04-30T10:00:00", 1), Right("2026-05-31T00:00:00"))
    // The General Court's own dates: T-271/20 and T-580/17.
    assertEquals(months(regulation, "2019-06-14T10:00:00", 3), Right("2019-09-17T00:00:00"))
    assertEquals(months(regulation, "2016-11-11T10:00:00", 3), Right("2017-02-14T00:00:00"))
    // BGB s.187(1): served 12 August 2010, two months ended 12 October.
    assertEquals(months(unrolled, "2010-08-12T10:00:00", 2), Right("2010-10-13T00:00:00"))
    assertEquals(months(unrolled, "2027-01-31T10:00:00", 1), Right("2027-03-01T00:00:00"))

  // BGB s.187(2): six months begun 12 April 2010 ended 11 October; Tanzania's Cap. 1 s.62(2): "a
  // month beginning on 30, 31 January ends on 28 February".
  test("whole calendar months end the day before the date bearing the first day's number (BGB s.187(2), Cap. 1 s.62)"):
    val whole = unrolled.copy(months = Counting.Reckoning.Whole)
    val wholeFromStart = whole.copy(start = Counting.Start.Inclusive)
    assertEquals(months(whole, "2026-04-30T10:00:00", 1), Right("2026-06-01T00:00:00"))
    assertEquals(months(wholeFromStart, "2010-04-12T00:00:00", 6), Right("2010-10-12T00:00:00"))
    assertEquals(months(wholeFromStart, "2027-01-30T00:00:00", 1), Right("2027-03-01T00:00:00"))
    assertEquals(months(wholeFromStart, "2027-01-31T00:00:00", 1), Right("2027-03-01T00:00:00"))
    assertEquals(Counting.last(Date(2027, 1, 30), Months(1), Counting.Start.Inclusive, Counting.Reckoning.Whole), Right(Date(2027, 2, 28)))
    assertEquals(Counting.last(Date(2010, 4, 12), Months(6), Counting.Start.Inclusive, Counting.Reckoning.Whole), Right(Date(2010, 10, 11)))
    assertEquals(Counting.last(Date(2010, 4, 12), Months(6), Counting.Start.Exclusive, Counting.Reckoning.Whole), Right(Date(2010, 10, 12)))
    assertEquals
      (Counting.last(Date(2026, 1, 31), Months(1), Counting.Start.Inclusive, Counting.Reckoning.Corresponding), Right(Date(2026, 2, 28)))

  // Moh v Rimal: the twelve months ending with the day of an application made on 4 May 2023 begin
  // at the first moment of 5 May 2022; a month before 15 March 2026 under the regulation begins on
  // Sunday 15 February, never rolled.
  test("a period of months counted back runs to the date bearing the event day's number, never rolled"):
    assertEquals(months(inclusiveExpiry, "2023-05-04T10:00:00", -12), Right("2022-05-05T00:00:00"))
    assertEquals(months(regulation, "2026-03-15T10:00:00", -1), Right("2026-02-15T00:00:00"))
    assertEquals(months(regulation.copy(months = Counting.Reckoning.Whole), "2026-03-15T10:00:00", -1), Right("2026-02-15T00:00:00"))

  // Kenya's Cap. 2 s.57(d) skips excluded days in a period of six days or fewer; a longer one counts
  // every day.
  test("a short period skips the rule's excluded days, a longer one counts every day"):
    val kenya = regulation.copy(short = 6)
    val sundays = BusinessCalendar.weekly(EnumSet(Weekday.Sunday))
    // Two days from Saturday 6 February 2027: Sunday not reckoned, so Monday and Tuesday.
    assertEquals(count(kenya, "2027-02-06T09:00:00", Counting.Limit.Days(Days(2)), sundays), Right("2027-02-10T00:00:00"))
    // Seven days count every day and end on Sunday 14 February, which the period passes for Monday.
    assertEquals(count(kenya, "2027-02-07T09:00:00", Counting.Limit.Days(Days(7)), sundays), Right("2027-02-16T00:00:00"))
    assertEquals(count(kenya.copy(short = 0), "2027-02-06T09:00:00", Counting.Limit.Days(Days(2)), sundays), Right("2027-02-09T00:00:00"))

  test("a period in hours rolls its end where the rule rolls hours, and only there (FRCP 6(a)(2))"):
    // 24 hours from Friday 11 December 2026 end on Saturday; FRCP runs on to Monday at the same time.
    assertEquals(hours(frcp, Zone.utc, "2026-12-11T10:30:00", 24, federal), Right("2026-12-14T10:30:00"))
    assertEquals(hours(frcp, Zone.utc, "2026-12-09T10:30:00", 24, federal), Right("2026-12-10T10:30:00"))
    assertEquals(hours(regulation, Zone.utc, "2026-12-11T10:30:00", 24, federal), Right("2026-12-12T11:00:00"))

  // FRCP's last day before a Friday 18 December 2026 hearing is the sixth or seventh day back, a
  // Saturday continuing back to Friday 11; its 24 hours before a Monday 10:30 hearing land on Sunday
  // and continue back to Friday 10:30. The regulation's two hours before 10:30 exclude the 10:00
  // hour and begin at 08:00.
  test("a period counted back leaves the act where the rule's backward reading does (FRCP 6(a)(5), 1182/71 art. 3(4))"):
    assertEquals(count(frcp, "2026-12-18T09:00:00", Counting.Limit.Days(Days(-6)), federal), Right("2026-12-12T00:00:00"))
    assertEquals(count(frcp, "2026-12-18T09:00:00", Counting.Limit.Days(Days(-7)), federal), Right("2026-12-12T00:00:00"))
    assertEquals(count(frcp, "2026-12-18T09:00:00", Counting.Limit.Days(Days(-4)), federal), Right("2026-12-15T00:00:00"))
    assertEquals(hours(frcp, Zone.utc, "2026-12-14T10:30:00", -24, federal), Right("2026-12-11T10:30:00"))
    assertEquals(hours(regulation, Zone.utc, "2026-12-14T10:30:00", -2, british), Right("2026-12-14T08:00:00"))
    // Under `Last` the excluded hour's end bounds the count: two hours back end with 08:00-09:00's expiry.
    assertEquals
      (hours(regulation.copy(backward = Counting.Backward.Last(None)), Zone.utc, "2026-12-14T10:30:00", -2, british),
       Right("2026-12-14T09:00:00"))
    assertEquals(hours(corresponding, Zone.utc, "2026-12-14T10:30:00", -2, british), Right("2026-12-14T08:30:00"))
    // The moment reading counted back two days, rolled back off Saturday 12 December.
    assertEquals
      (
        count
          (
            corresponding.copy(backward = Counting.Backward.Last(Some(BusinessCalendar.Roll.Preceding))),
            "2026-12-14T10:00:00",
            Counting.Limit.Days(Days(-2)),
            federal
          ),
        Right("2026-12-11T10:00:00")
      )

  test("a retroactive period of days runs backwards, and the calendar's ceiling refuses"):
    assertEquals(corresponding.deadline(received, Counting.Limit.Days(Days(-10)), british).map(_.value), Right("2026-01-05T10:00:00"))
    assertEquals(regulation.deadline(received, Counting.Limit.Days(Days(-10)), british).map(_.value), Right("2026-01-05T00:00:00"))
    // The event's day counted: three days ending with Thursday 15 January begin on the 13th.
    assertEquals
      (regulation.copy(start = Counting.Start.Inclusive).deadline(received, Counting.Limit.Days(Days(-3)), british).map(_.value),
       Right("2026-01-13T00:00:00"))
    assert(regulation.deadline(DateTime(Date(9999, 12, 31), Time(0, 0)), Counting.Limit.Days(Days(1)), british).isLeft)

  // A limit in working days counts the calendar's business days from the first day the convention
  // admits, and never rolls: its last day is a business day by construction.
  test("working days run over the calendar and end on a business day"):
    assertEquals(count(unrolled, "2026-12-11T10:00:00", Counting.Limit.Business(2), landRegistry), Right("2026-12-16T00:00:00"))
    assertEquals(count(corresponding, "2026-12-11T10:00:00", Counting.Limit.Business(2), landRegistry), Right("2026-12-15T10:00:00"))
    assertEquals
      (
        regulation
          .deadline(right(landRegistry.received(DateTime("2026-12-11T19:00:00"))), Counting.Limit.Business(7), landRegistry)
          .map(_.value),
        Right("2026-12-24T00:00:00")
      )
    // Seven working days from 30 March 2026 pass Good Friday and Easter Monday.
    assertEquals(count(unrolled, "2026-03-30T10:00:00", Counting.Limit.Business(7), kenya2026), Right("2026-04-11T00:00:00"))

  test("one working day reads under each convention as one civil day reads under it"):
    assertEquals(count(corresponding, "2026-12-14T10:00:00", Counting.Limit.Business(1), landRegistry), Right("2026-12-15T10:00:00"))
    assertEquals(count(corresponding, "2026-12-14T10:00:00", Counting.Limit.Days(Days(1)), landRegistry), Right("2026-12-15T10:00:00"))
    assertEquals(count(exclusiveMoment, "2026-12-14T10:00:00", Counting.Limit.Business(1), landRegistry), Right("2026-12-16T00:00:00"))
    assertEquals(count(exclusiveMoment, "2026-12-14T10:00:00", Counting.Limit.Days(Days(1)), landRegistry), Right("2026-12-16T00:00:00"))
    assertEquals(count(inclusiveExpiry, "2026-12-11T10:00:00", Counting.Limit.Business(1), landRegistry), Right("2026-12-12T00:00:00"))
    assertEquals(count(exclusiveMoment, "2026-12-11T10:00:00", Counting.Limit.Business(1), landRegistry), Right("2026-12-15T00:00:00"))

  // Five working days back from Monday 14 December 2026, the day itself counted: Monday 14, Friday
  // 11, Thursday 10, Wednesday 9 and Tuesday 8, the 12th being Jamhuri Day.
  test("a working-day count of none ends where it starts, and a backward count ends before its earliest day"):
    assertEquals(count(inclusiveExpiry, "2026-12-14T10:00:00", Counting.Limit.Business(0), landRegistry), Right("2026-12-14T00:00:00"))
    assertEquals(count(corresponding, "2026-12-14T10:00:00", Counting.Limit.Business(0), landRegistry), Right("2026-12-14T10:00:00"))
    assertEquals(count(inclusiveExpiry, "2026-12-14T10:00:00", Counting.Limit.Business(-5), landRegistry), Right("2026-12-08T00:00:00"))
    assertEquals
      (
        count
          (inclusiveExpiry.copy(backward = Counting.Backward.Last(None)), "2026-12-14T10:00:00", Counting.Limit.Business(-5), landRegistry),
        Right("2026-12-09T00:00:00")
      )
    assertEquals(count(corresponding, "2026-12-14T10:00:00", Counting.Limit.Business(-1), landRegistry), Right("2026-12-11T10:00:00"))

  // Counted back with the event's day excluded, the moment reading is the expiry reading on every
  // path: one day or one working day before Wednesday 16 December 2026 leaves the act before
  // Tuesday 15th, the short path included.
  test("with the event's day excluded, a day and a working day read alike in both directions"):
    val sundays = BusinessCalendar.weekly(EnumSet(Weekday.Sunday))
    val wednesday = "2026-12-16T10:00:00"
    assertEquals(count(exclusiveMoment, wednesday, Counting.Limit.Days(Days(-1)), sundays), Right("2026-12-15T00:00:00"))
    assertEquals(count(exclusiveMoment, wednesday, Counting.Limit.Business(-1), sundays), Right("2026-12-15T00:00:00"))
    assertEquals(count(exclusiveMoment.copy(short = 2), wednesday, Counting.Limit.Days(Days(-1)), sundays), Right("2026-12-15T00:00:00"))
    assertEquals(count(exclusiveMoment, wednesday, Counting.Limit.Months(Months(-1)), sundays), Right("2026-11-16T00:00:00"))
    // Counted forward alike: one day or one working day from Thursday 10 December ends with
    // Friday's expiry, the short path included, and a roll moves only a last day that rests.
    assertEquals(count(exclusiveMoment, "2026-12-10T10:00:00", Counting.Limit.Business(1), british), Right("2026-12-12T00:00:00"))
    assertEquals
      (count(exclusiveMoment.copy(short = 1), "2026-12-10T10:00:00", Counting.Limit.Days(Days(1)), british), Right("2026-12-12T00:00:00"))
    assertEquals
      (count(regulation.copy(end = Counting.End.Moment), "2026-12-10T10:00:00", Counting.Limit.Days(Days(1)), british),
       Right("2026-12-12T00:00:00"))
    assertEquals
      (count(regulation.copy(end = Counting.End.Moment), "2026-12-11T10:00:00", Counting.Limit.Days(Days(1)), british),
       Right("2026-12-15T00:00:00"))
end TemporalSuite
