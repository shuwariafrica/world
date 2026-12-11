---
title: Civil time and the timeline
---

`world-core` keeps two kinds of time apart. Civil time is what a document states: a date on an
invoice, a closing time on a notice, a birth date on an identity record. It carries no zone. The
timeline is what a clock measures: an instant, a nanosecond timestamp, an RFC 3339 stamp. A
[zone](#zones) is what joins them, and it is always named where it is used.

```scala mdoc:silent
import world.*
```

## Dates and times from documents

A literal is checked while the build compiles, so `Date("2023-02-29")` is a compile error, not a
test failure. Text and numbers known only at run time go through `parse` and `of`, which return
the refusal as a value naming the constraint the input broke:

```scala mdoc
Date(2026, 7, 23).value
Date.of(2023, 2, 29)
Date.parse("2026-07-23").map(_.weekday)
Date.parse("2026-7-23")
```

`parse` reads the ISO 8601 extended form only: `2026-07-23`, `14:30:05`, `2026-07-23T14:30:05`,
`2026-07`. Ordinal and week dates are refused, and so is any digit that is not ASCII. `value` writes
the same form back, whatever the platform's default locale.

A time of day admits `24:00:00`, the close of a business day, which orders after every other time
of its day:

```scala mdoc
Time.parse("24:00").map(_.value)
Time(9, 30) == Time("09:30:00")
DateTime(Date(2026, 7, 23), Time(14, 30)).value
```

A `YearMonth` is the month a statement, an ageing bucket or a validity row refers to:

```scala mdoc:silent
val march = YearMonth(2026, 3)
```

```scala mdoc
(march.first.value, march.last.value, march.length)
Date(2026, 7, 23).yearMonth.value
```

## Arithmetic names its policy

Days and weeks are exact, so they add with the symbols. A result outside years 1 to 9999 is a
refusal:

```scala mdoc
(Date(2026, 7, 23) + Days(10)).map(_.value)
(Date(2026, 7, 23) - Weeks(2)).map(_.value)
(Date(2026, 12, 25) - Date(2026, 7, 23)).value
```

A month has no fixed length, so adding months or years takes an `Overflow` policy for the day the
target month lacks, and the result's type follows the policy: `Constrain` and `Forward` always land
on a day, `Reject` refuses, and `Skip` lands on none.

```scala mdoc:silent
val endOfJanuary = Date(2026, 1, 31)
```

```scala mdoc
endOfJanuary.plus(Months(1), Overflow.Constrain).map(_.value)
endOfJanuary.plus(Months(1), Overflow.Forward).map(_.value)
endOfJanuary.plus(Months(1), Overflow.Reject)
endOfJanuary.plus(Months(1), Overflow.Skip).map(_.map(_.value))
```

`Overflow` is open: a policy of your own, the last business day of the month say, is one more
instance.

Completed months and years between two dates count anniversaries. A 29 February anniversary falls on
28 February in a common year:

```scala mdoc
Date(2008, 2, 29).years(Date(2026, 2, 28))
Date(2026, 1, 31).months(Date(2026, 2, 28))
Date(2026, 7, 23).next(Weekday.Monday).map(_.value)
```

A territory's week rules number weeks the way its calendars and payroll do:

```scala mdoc
val iso = Week(Weekday.Monday, 4, Weekday.Saturday, Weekday.Sunday)
iso.number(Date(2027, 1, 1))
```

## Periods and windows

An `Interval` is an inclusive span of days, the shape a policy period or a statement period is
written in. `days` counts both ends; the nights of a stay are `end - start`.

```scala mdoc:silent
val policy = Interval("2026-01-01/2026-12-31")
```

```scala mdoc
policy.days.value
policy.contains(Date(2026, 7, 23))
Interval.of(Date(2026, 3, 1), Date(2026, 4, 30)).toOption
  .flatMap(_.intersection(Interval(YearMonth(2026, 4))))
  .map(_.value)
```

A `Window` is half-open, `[start, end)`, over any ordered timeline value - `DateTime`, `Instant`,
`Moment` - so consecutive shifts or bookings tile without sharing a moment. `Window.Ongoing` is one
that has begun and not ended, such as a tenancy, and becomes a `Window` once its end is known.

```scala mdoc:silent
val shift = Window.of(DateTime("2026-07-23T22:00"), DateTime("2026-07-24T06:00"))
```

```scala mdoc
shift.map(_.contains(DateTime("2026-07-24T06:00")))
```

## Instants, moments and stamps

`Instant` counts whole seconds since the epoch; `Moment` adds the nanosecond, for file times, audit
rows and trace spans. A clock's reading enters through a named constructor, flooring toward the past
on both sides of the epoch:

```scala mdoc
Instant.millis(-1500L).seconds
Moment.nanos(1_700_000_000_123_456_789L).value
Instant.seconds(1_700_000_000L).utc.map(_.value)
```

A `Stamp` is an RFC 3339 date-time as it was written: the civil date-time, its fraction and the
offset, so the writer's offset survives the trip to the timeline and back. `-00:00` is RFC 3339's
"offset unknown": the civil time is UTC and the writer's local offset is not known, which is not the
same statement as `Z`. It reads with `stated` false and writes back as it was written.

```scala mdoc
Stamp.parse("2026-07-23T14:30:05.120+03:00").map(s => (s.instant.seconds, s.value))
Stamp.parse("2026-07-23T11:30:05-00:00").map(s => (s.stated, s.value))
Instant.seconds(1_784_806_205L).at(Offset("+03:00")).map(_.value)
```

## Zones

A `Zone` is a name and its rules. world ships one zone, `Zone.utc`; the rules of every other come
from where your program finds them: TZif bytes from the system or a build (`Zone.Rules.tzif`, which
reads a lent `boilerplate.Slice[Read]` and keeps no reference to it), the padded base64 form a
configuration value carries (`Zone.Rules.parse`), or the facts themselves - an offset, its changes, and
the POSIX rule that continues them. `tzif` and `value` write rules back as `boilerplate.Bytes` and as
that base64. Rules of more than 65,536 changes are refused; the IANA database's largest zone records a
few hundred.

```scala mdoc:silent
val nairobi = Zone("Africa/Nairobi", Zone.Rules.fixed(Offset("+03:00")))
val london = Zone.Rules
  .of(Offset.utc, Vector.empty, Some(Zone.Tail("GMT0BST,M3.5.0/1,M10.5.0")))
  .map(Zone("Europe/London", _))
```

Reading an instant in a zone gives the stamp a person there would write. Going the other way, a
civil time can denote one instant, two (the clocks went back over it) or none (they went forward
over it), and `resolve` returns which, so the choice is the caller's. For a skipped time the two
readings are the civil time taken at the offsets either side of the gap:

```scala mdoc:silent
def readings(local: Zone.Local): (String, List[String]) = local match
  case Zone.Local.Unique(s)       => ("unique", List(s.value))
  case Zone.Local.Ambiguous(a, b) => ("repeated", List(a.value, b.value))
  case Zone.Local.Skipped(a, b)   => ("skipped", List(a.value, b.value))
```

```scala mdoc
nairobi.at(Instant.seconds(1_784_806_205L)).map(_.value)
london.flatMap(_.resolve(DateTime("2026-03-29T01:30"))).map(readings)
london.flatMap(_.resolve(DateTime("2026-10-25T01:30"))).map(readings)
```

`first` maps a civil time to the first instant the zone's clock reaches it, which is how a civil
deadline becomes a timeline one; `window(day)` is a civil day's extent on the timeline, 23 or 25
hours on a transition day.

## Trading days

A business whose day closes after midnight - a hotel's night audit, a bar's last orders - dates a
sale by its trading day, not its calendar date:

```scala mdoc:silent
val night = Trading(Time(4, 0))
```

```scala mdoc
night.day(DateTime("2026-07-24T01:30")).map(_.value)
night.window(Date(2026, 7, 23)).map(w => (w.start.value, w.end.value))
```

`day(instant, zone)` and `window(day, zone)` take the premises' zone, and `reached` gives the latest
trading day an instant has reached, which an hour repeated across the cutover does not take back.
