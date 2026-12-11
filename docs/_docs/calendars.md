---
title: Calendars, business days and deadlines
---

The rules that turn a date into a due date belong to the parties and jurisdictions that state them:
which days are rest days and holidays, how a statute counts a period, when a shop opens. `world-core`
holds the arithmetic and none of the data. A holiday list, a counting convention and a set of opening
hours are values your program builds from its own rows.

```scala mdoc:silent
import boilerplate.EnumSet
import world.*
```

## Other calendars

A `Calendar` labels the same days `Date` holds, so converting between calendars goes through the day
itself and arithmetic stays on `Date`. world ships the Gregorian, Thai Buddhist, Minguo, Coptic and
Ethiopic labellings. A component triple enters through the calendar it was written in, so a
Buddhist-era year cannot reach a Gregorian constructor:

```scala mdoc
Calendar.Ethiopic.at(Date(2025, 9, 11))
Calendar.Buddhist.of(2569, 1, 1).map(_.value)
Calendar.Coptic.months(1742)
```

A calendar of your own is one more instance: `Calendar.Era` is a fixed year offset over the Gregorian
months, and any other labelling extends `Calendar` with its `of`, `at`, `months` and `days`.

## Recurring obligations

A `Recurrence` is anchored at a day and generates the days on or after it that match its rule. A month
that lacks the day is decided by the rule's own `Overflow` policy, so rent due on the 31st falls where
the lease says:

```scala mdoc:silent
import Recurrence.{Day, Rule, Until}

val rent = Recurrence.of(Date(2026, 1, 31), Rule.Monthly(1, Day.Fixed(31, Overflow.Constrain)), Until.Count(4))
val payroll = Recurrence.of(Date(2026, 1, 1), Rule.Monthly(1, Day.Nth(-1, Weekday.Friday)), Until.Open)
```

```scala mdoc
rent.flatMap(_.occurrences(Interval("2026-01-01/2026-12-31"))).map(_.map(_.value))
payroll.flatMap(_.next(Date(2026, 7, 23))).map(_.map(_.value))
```

Occurrences are civil days; a time of day and a `Zone` make each one an instant, through one `resolve`
each, so a daylight-saving gap stays visible.

## Business days

A `BusinessCalendar` holds the rest days, the holidays you list, the days that list is complete for,
and the working window a statute states. A weekday the list does not reach is refused rather than
guessed, since whether it is a holiday is not known; `provisional` judges it by its weekday where you
choose to show a provisional answer.

Kenya's land regulations count "Monday to Friday between 6.00 a.m. and 6.00 p.m.", excluding public
holidays; December 2026's are Jamhuri Day, Christmas Day and Boxing Day:

```scala mdoc:silent
val december = Interval("2026-12-01/2026-12-31")
val holidays = Set(Date(2026, 12, 12), Date(2026, 12, 25), Date(2026, 12, 26))
val land = Window
  .of(Time(6, 0), Time(18, 0))
  .map(BusinessCalendar(EnumSet(Weekday.Saturday, Weekday.Sunday), holidays, december, _))
```

```scala mdoc
land.flatMap(_.plus(Date(2026, 12, 23), 2)).map(_.value)
land.flatMap(_.roll(Date(2026, 12, 25), BusinessCalendar.Roll.Preceding)).map(_.value)
land.flatMap(_.received(DateTime("2026-12-11T19:00"))).map(_.value)
land.flatMap(_.plus(Date(2026, 12, 30), 3)).left.map {
  case BusinessCalendar.Error.Uncovered(day) => s"not covered: ${day.value}"
  case other                                 => other.getMessage
}
```

The last answer is a refusal: 1 January 2027 lies outside the days the list is complete for. `due(from, Days(n))` counts calendar
days, as a late-payment term does, and `due(from, days, roll)` rolls the result to a business day under
one of ISDA's three conventions.

## Statutory periods

How a period runs from an event is the jurisdiction's convention, and conventions differ: whether the
event's day counts, whether the period ends at midnight or at the corresponding moment, whether a short
period skips rest days, and whether a last day that is not a business day rolls. A `Counting` states
each, and `deadline` applies it over your business calendar.

Kenya's Interpretation and General Provisions Act, Cap. 2 s.57, excludes the day of the event, leaves
excluded days out of a period of six days or fewer, and moves a last day that falls on an excluded day
to the next day that is not:

```scala mdoc:silent
val cap2 = Counting(
  Counting.Start.Exclusive,
  Counting.End.Expiry,
  Counting.Reckoning.Corresponding,
  6,
  Counting.Hourly.FromNextHour,
  Some(BusinessCalendar.Roll.Following),
  Counting.Backward.Clear
)
val sundays = BusinessCalendar.weekly(EnumSet(Weekday.Sunday))
```

```scala mdoc
cap2.deadline(DateTime("2027-02-06T09:00"), Counting.Limit.Days(Days(2)), sundays).map(_.value)
cap2.deadline(DateTime("2027-02-07T09:00"), Counting.Limit.Days(Days(7)), sundays).map(_.value)
```

Two days from Saturday 6 February leave out Sunday and end with Tuesday 9 February; seven days count
every day and end on Sunday 14 February, which moves to Monday. A deadline is the instant the period
expires, so each answer is the following midnight. `deadline(instant, zone, limit, calendar)` does the
same on the timeline, where a period in hours runs its whole hours across a daylight-saving change.

## Opening hours

`OpeningHours` is a weekly pattern of spans in civil time, with dated exceptions that replace a day's
spans. A span whose close is at or before its open runs past midnight and belongs to the day it opens
on:

```scala mdoc:silent
import OpeningHours.Span

val bar = OpeningHours.of(
  Weekday.Friday -> Span(Time(17, 0), Time(2, 0)),
  Weekday.Saturday -> Span(Time(17, 0), Time(2, 0))
)
```

```scala mdoc
bar.map(_.open(DateTime("2026-07-25T01:30")))
bar.flatMap(_.except(Date(2026, 7, 25))).map(_.open(DateTime("2026-07-25T20:00")))
bar.map(_.next(Weekday.Sunday, Time(12, 0)).map((day, at) => (day, at.value)))
```

## Fiscal years and retail periods

A fiscal year that starts in a given month answers which year, quarter and period a date falls in;
the label printed on a report is your own convention:

```scala mdoc
val july = Fiscal.starting(Month.July)
(july.year(Date(2026, 7, 23)), july.quarter(Date(2026, 7, 23)), july.period(Date(2027, 3, 1)))
Fiscal.periods(Date(2026, 2, 1), Fiscal.Pattern.FourFourFive).map(_.take(3).map(_.value))
```

`Fiscal.periods(start, weeks)` takes the period lengths of a 53-week year, or of any retail calendar,
as a vector.

## Day counts for interest

A `Basis` gives the exact year fraction between two dates under a day-count convention. world ships
Actual/365 (Fixed), Actual/360, 30/360, 30E/360 and Actual/Actual (ISDA), each as the 2006 ISDA
Definitions section 4.16 states it; a market's own convention is one more instance:

```scala mdoc
Basis.Actual360.fraction(Date(2026, 1, 15), Date(2026, 4, 15)).exact
Basis.ActualActual.fraction(Date(2027, 11, 1), Date(2028, 3, 1)).decimal(6, Rounding.HalfEven)
```
