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

import boilerplate.EnumSet
import boilerplate.TypedError

/** The days on which the counted business is done and the hours within them: the weekly rest
  * days the rule names - a statute's own (Zanzibar's No. 7 of 1984 s.45(b) excludes Sunday
  * alone of the week, Tanzania's Cap. 1 s.61(2) Saturday and Sunday; Brunei rests Friday and
  * Sunday), or the territory's weekend from its week data -
  * the holidays from the consumer - no global holiday
  * authority exists and published sources measurably disagree, so the dataset is the
  * application's while the operations are world's - with the days that holiday list is
  * complete for, and the working window a statute states ("Monday to Friday between 6.00 a.m.
  * and 6.00 p.m.", Kenya's land regulations), the whole day where it states none. A weekday the
  * list does not reach cannot be judged, so a count that must judge one refuses rather than
  * guess; [[BusinessCalendar$ BusinessCalendar]]'s `provisional` judges it by its weekday,
  * at the caller's word. Instances via [[BusinessCalendar$ BusinessCalendar]].
  */
final case class BusinessCalendar private (rest: EnumSet[Weekday], holidays: Set[Date], covers: Option[Interval], hours: Window[Time])
    derives CanEqual

/** The ISDA business-day conventions, the due-date arithmetic and deemed receipt for
  * [[BusinessCalendar]].
  */
object BusinessCalendar:
  /** ISDA's three conventions (2006 Definitions s. 4.12), exactly. */
  enum Roll derives CanEqual:
    case Following, ModifiedFollowing, Preceding

  /** Why a calendar could not judge a day. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** A weekday the holiday list does not reach, the payload: whether a holiday falls on it is
      * not known.
      */
    final case class Uncovered(day: Date) extends Error("a weekday the holiday list does not reach")

  /** What a count over the calendar can refuse: a day off the calendar's range, or one the
    * holiday list does not reach.
    */
  type Refusal = Date.Error.Year | Error.Uncovered

  /** A calendar whose holidays are listed, and complete, for the days `covers` spans: a
    * gazette's list for its years. The working window is the whole day.
    */
  def apply(rest: EnumSet[Weekday], holidays: Set[Date], covers: Interval): BusinessCalendar =
    BusinessCalendar(rest, holidays, Some(covers), Window.make(Time.midnight, Time.endOfDay))

  /** A listed calendar with the working window a statute states. */
  def apply(rest: EnumSet[Weekday], holidays: Set[Date], covers: Interval, hours: Window[Time]): BusinessCalendar =
    BusinessCalendar(rest, holidays, Some(covers), hours)

  /** A listed calendar resting on the territory's weekend. */
  def apply(week: Week, holidays: Set[Date], covers: Interval): BusinessCalendar =
    BusinessCalendar(weekend(week), holidays, covers)

  /** A listed calendar resting on the territory's weekend, with the working window a statute states. */
  def apply(week: Week, holidays: Set[Date], covers: Interval, hours: Window[Time]): BusinessCalendar =
    BusinessCalendar(weekend(week), holidays, covers, hours)

  /** A calendar of weekdays alone, which no holiday list governs: every day is judged by its
    * weekday ("excluding Sundays", a working-week clause).
    */
  def weekly(rest: EnumSet[Weekday]): BusinessCalendar =
    BusinessCalendar(rest, scala.collection.immutable.ListSet.empty, None, Window.make(Time.midnight, Time.endOfDay))

  /** A weekly calendar with the working window a statute states. */
  def weekly(rest: EnumSet[Weekday], hours: Window[Time]): BusinessCalendar = BusinessCalendar
    (rest, scala.collection.immutable.ListSet.empty, None, hours)

  /** A weekly calendar resting on the territory's weekend. */
  def weekly(week: Week): BusinessCalendar = weekly(weekend(week))

  // The territory's weekend as its days: the run from its start to its end, wrapping the week.
  private def weekend(week: Week): EnumSet[Weekday] =
    val s = week.weekendStart.ordinal
    val e = week.weekendEnd.ordinal
    Weekday.values.foldLeft(EnumSet.empty[Weekday]) { (days, w) =>
      val o = w.ordinal
      if (s <= e && o >= s && o <= e) || (s > e && (o >= s || o <= e)) then days + w else days
    }

  extension (cal: BusinessCalendar)
    /** Whether the day is a weekly rest day of the calendar. */
    def rests(d: Date): Boolean = cal.rest.contains(d.weekday)

    /** Whether the day is a working day: off at the weekend, off on a listed holiday, and not
      * judged on a weekday the list does not reach.
      */
    def business(d: Date): Either[Error.Uncovered, Boolean] =
      if cal.rests(d) then Right(false)
      else if cal.covers.forall(_.contains(d)) then Right(!cal.holidays.contains(d))
      else Left(Error.Uncovered(d))

    /** The same calendar judging a weekday its list does not reach by the weekday alone: the
      * provisional reading a consumer shows beside its standing, never the settled one.
      */
    def provisional: BusinessCalendar = BusinessCalendar(cal.rest, cal.holidays, None, cal.hours)

    /** Whether the civil moment falls within a working day's window. */
    def open(at: DateTime): Either[Error.Uncovered, Boolean] =
      cal.business(at.date).map(_ && cal.hours.contains(at.time))

    /** Rolls to a business day under a named ISDA convention. */
    def roll(d: Date, convention: Roll): Either[Refusal, Date] =
      def step(cur: Date, dir: Int): Either[Refusal, Date] =
        cal.business(cur).flatMap(b => if b then Right(cur) else (cur + Days(dir)).flatMap(step(_, dir)))
      convention match
        case Roll.Following         => step(d, 1)
        case Roll.Preceding         => step(d, -1)
        case Roll.ModifiedFollowing =>
          step(d, 1).flatMap { rolled =>
            if rolled.month == d.month then Right(rolled) else step(d, -1)
          }

    /** Advances (or, negative, retreats) by whole business days - the operand a bare count
      * because business days are the receiver's own unit, not civil [[Days]].
      */
    def plus(d: Date, businessDays: Int): Either[Refusal, Date] =
      if businessDays == 0 then Right(d)
      else
        val dir = businessDays.sign
        for
          next <- d + Days(dir)
          working <- cal.business(next)
          result <- cal.plus(next, if working then businessDays - dir else businessDays)
        yield result

    /** A due date in civil days, as the EU late-payment directive counts - the operand
      * typed, so business days cannot be passed where calendar days are meant.
      */
    def due(from: Date, days: Days): Either[Date.Error.Year, Date] =
      from + days

    /** A due date rolled to a business day, as SEPA-class rails require. */
    def due(from: Date, days: Days, convention: Roll): Either[Refusal, Date] =
      (from + days).flatMap(cal.roll(_, convention))

    /** When an event is deemed received: the moment itself inside a working window, else
      * the next working day's opening - a court process e-mailed at night is served the
      * next business day (Kenya CPR O.5 r.22B; 5 CFR 1315.4(b)).
      */
    def received(at: DateTime): Either[Refusal, DateTime] =
      cal.open(at).flatMap { inside =>
        if inside then Right(at)
        else
          val day: Either[Refusal, Date] = cal.business(at.date).flatMap { working =>
            if working && Ordering[Time].lt(at.time, cal.hours.start) then Right(at.date)
            else (at.date + Days(1)).flatMap(cal.roll(_, Roll.Following))
          }
          day.map(DateTime(_, cal.hours.start))
      }
  end extension
end BusinessCalendar

/** Fiscal-period construction: the closed rule sets (4-4-5 and kin) as operations over
  * caller-supplied year starts; week-numbering portability is the territory's week data.
  */
object Fiscal:
  enum Pattern derives CanEqual:
    case FourFourFive, FourFiveFour, FiveFourFour

    /** The pattern's twelve period lengths in weeks. */
    def weeks: Vector[Int] = this match
      case FourFourFive => Vector(4, 4, 5, 4, 4, 5, 4, 4, 5, 4, 4, 5)
      case FourFiveFour => Vector(4, 5, 4, 4, 5, 4, 4, 5, 4, 4, 5, 4)
      case FiveFourFour => Vector(5, 4, 4, 5, 4, 4, 5, 4, 4, 5, 4, 4)

  /** Why a retail year's periods could not be laid out. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** No periods, or a period of less than one week. */
    case object Weeks extends Error("no periods, or a period of less than one week")
    type Weeks = Weeks.type

  /** An offset fiscal-year convention, defined by the calendar month it starts - July for
    * the Kenyan government year, April in the UK and India, October for the US federal
    * year. Boundaries and containment are closed calendar rules; the label ("FY25/26")
    * is the application's own convention. Instances via [[starting]].
    */
  final case class Start private[Fiscal] (starts: Month) derives CanEqual

  /** The convention starting in a given calendar month; total, since a [[Month]] is one. */
  def starting(month: Month): Start = Start(month)

  extension (s: Start)
    /** The calendar year in which the fiscal year containing `d` begins. */
    def year(d: Date): Int = if d.month.value >= s.starts.value then d.year else d.year - 1

    /** The fiscal quarter, 1 to 4. */
    def quarter(d: Date): Int = ((d.month.value - s.starts.value + 12) % 12) / 3 + 1

    /** The fiscal period ordinal, 1 to 12 - an index within the fiscal year, which is why
      * it is a number and not a [[Month]] (period one of a July year is calendar July),
      * and named apart from `Date.month`, whose answer is a calendar month.
      */
    def period(d: Date): Int = (d.month.value - s.starts.value + 12) % 12 + 1

    /** The containing fiscal year's first day; the range edge is typed. */
    def first(d: Date): Either[Date.Error.Year, Date] =
      YearMonth.of(s.year(d), s.starts).map(_.first).left.map(_ => Date.Error.Year)

    /** The containing fiscal year's last day; the range edge is typed. */
    def last(d: Date): Either[Date.Error.Year, Date] =
      YearMonth.of(s.year(d) + 1, s.starts).map(_.first).left.map(_ => Date.Error.Year).flatMap(_ - Days(1))
  end extension

  /** The periods of a 52-week retail year from its start date under a named pattern, as
    * inclusive [[Interval]] values - the one civil-interval concept, everywhere a period
    * is one.
    */
  def periods(start: Date, pattern: Pattern): Either[Date.Error.Year | Error.Weeks, Vector[Interval]] =
    periods(start, pattern.weeks)

  /** The same over the year's own period lengths - the open form the named patterns ride:
    * a 53-week year states where its extra week sits (the NRF calendar adds it to the
    * final period), and any bespoke retail calendar is its own vector. Every length must
    * be at least one week.
    */
  def periods(start: Date, weeks: Vector[Int]): Either[Date.Error.Year | Error.Weeks, Vector[Interval]] =
    if weeks.isEmpty || weeks.exists(_ < 1) then Left(Error.Weeks)
    else
      weeks
        .foldLeft(Right((start, Vector.empty[Interval])): Either[Date.Error.Year | Error.Weeks, (Date, Vector[Interval])]) { (acc, w) =>
          acc.flatMap { (cursor, out) =>
            for
              end <- cursor + Days(w * 7 - 1)
              next <- end + Days(1)
            // The cursor never passes its end (week counts are positive), so the
            // proven-ordered seam constructs totally.
            yield (next, out :+ Interval.make(cursor, end))
          }
        }
        .map(_._2)
end Fiscal

/** Posted weekly trading hours in local civil time - the "is the branch open, and when does
  * it next open" surface every storefront, marketplace listing, and support desk carries. A
  * span belongs to the day it opens on: a close at or before its open wraps past midnight
  * into the next civil day (Friday 20:00 - 02:00 is Friday trading), and an open equal to
  * its close posts the full 24 hours. Opening hours are a weekly pattern with the consumer's dated
  * exceptions - a holiday closure, Christmas Eve's short day - which replace a date's posted
  * spans; the zone that anchors them to instants is the caller's. The exceptions are the
  * consumer's data and the reading over them world's, since a span running past midnight
  * carries one day's exception into the next. Instances via [[OpeningHours$ OpeningHours]].
  */
final case class OpeningHours private (spans: Map[Weekday, Vector[OpeningHours.Span]], exceptions: Map[Date, Vector[OpeningHours.Span]])
    derives CanEqual

/** Validated construction and the open/next queries for [[OpeningHours]]. */
object OpeningHours:
  /** One posted span: a named pair, because two bare times leave the reader to remember
    * which is which. A `closes` at or before `opens` wraps past midnight.
    */
  final case class Span(opens: Time, closes: Time) derives CanEqual

  /** Why posted hours could not be built. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** Two spans overlap; `day` is the day the later of them opens on. */
    final case class Overlap(day: Weekday) extends Error("overlapping spans")

    /** A dated exception's spans overlap each other or a neighbouring day's, the payload the
      * exception's date.
      */
    final case class Clash(on: Date) extends Error("an exception overlapping its own or a neighbouring day's spans")

  /** Opening hours from per-day spans; days may repeat (a lunch-broken day posts two spans).
    * Spans that overlap after wrap expansion are a typed refusal - no real posting
    * overlaps itself.
    */
  def of(entries: (Weekday, Span)*): Either[Error.Overlap, OpeningHours] =
    // Each day's spans in opening order, so a query reads them without sorting.
    val grouped = entries.groupBy(_._1).view.mapValues(_.map(_._2).toVector.sortBy(_.opens)(using Ordering[Time])).toMap
    // Spans as absolute second-of-week windows, wrapping spans split at the week edge, so
    // overlap detection is one sorted adjacent-pair scan over plain intervals.
    val windows = grouped.toVector
      .flatMap { (day, spans) =>
        spans.flatMap { s =>
          val start = day.ordinal * 86400 + s.opens.seconds
          val length =
            if s.closes.seconds > s.opens.seconds then s.closes.seconds - s.opens.seconds
            else 86400 - s.opens.seconds + s.closes.seconds
          val end = start + length
          if end <= 604800 then Vector((start, end, day))
          else Vector((start, 604800, day), (0, end - 604800, day))
        }
      }
      .sortBy(w => (w._1, w._2))
    val overlap = windows.lazyZip(windows.drop(1)).collectFirst {
      case (a, b) if b._1 < a._2 => b._3
    }
    overlap match
      case Some(day) => Left(Error.Overlap(day))
      case None      => Right(OpeningHours(grouped, Map.empty))
  end of

  // A day's spans as windows of seconds from that day's midnight, wrapping spans running into
  // the next.
  private def windows(spans: Vector[Span], offset: Long): Vector[(Long, Long)] =
    spans.map { s =>
      val length =
        if s.closes.seconds > s.opens.seconds then s.closes.seconds - s.opens.seconds
        else 86400 - s.opens.seconds + s.closes.seconds
      (offset + s.opens.seconds, offset + s.opens.seconds + length)
    }

  extension (h: OpeningHours)
    /** The spans posted for the weekday, in opening order: the pattern, without exceptions. */
    def posted(day: Weekday): Vector[Span] = h.spans.getOrElse(day, Vector.empty)

    /** The spans in force on the date: its exception's where it has one (none: closed all
      * day), else its weekday's.
      */
    def on(day: Date): Vector[Span] = h.exceptions.getOrElse(day, h.posted(day.weekday))

    /** The hours with the date's spans replaced: `except(day)` with no span closes it. Refused
      * where the spans overlap each other or the spans of the day before or after.
      */
    def except(day: Date, spans: Span*): Either[Error.Clash, OpeningHours] =
      val next = OpeningHours(h.spans, h.exceptions.updated(day, spans.toVector.sortBy(_.opens)(using Ordering[Time])))
      // The day and its neighbours as windows on one line, the previous day at -86400.
      val around =
        Vector(-1, 0, 1).flatMap(k => (day + Days(k)).toOption.map(d => windows(next.on(d), k * 86400L))).flatten.sortBy(identity)
      if around.lazyZip(around.drop(1)).exists((a, b) => b._1 < a._2) then Left(Error.Clash(day)) else Right(next)

    /** Whether the pattern is open at the civil moment: the day's own spans, and the
      * previous day's span still running past midnight.
      */
    def open(day: Weekday, at: Time): Boolean =
      def covers(s: Span): Boolean =
        if s.closes.seconds > s.opens.seconds then at.seconds >= s.opens.seconds && at.seconds < s.closes.seconds
        else at.seconds >= s.opens.seconds
      def tail(s: Span): Boolean =
        s.closes.seconds <= s.opens.seconds && at.seconds < s.closes.seconds
      val previous = Weekday.fromOrdinal((day.ordinal + 6) % 7)
      h.posted(day).exists(covers) || h.posted(previous).exists(tail)

    /** Whether the hours are open at the civil date-time - the zone's reading of "now" - with
      * the date's exception and the previous date's span running past midnight, exception or not.
      */
    def open(at: DateTime): Boolean =
      val second = at.time.seconds
      def covers(s: Span): Boolean =
        if s.closes.seconds > s.opens.seconds then second >= s.opens.seconds && second < s.closes.seconds
        else second >= s.opens.seconds
      def tail(s: Span): Boolean = s.closes.seconds <= s.opens.seconds && second < s.closes.seconds
      h.on(at.date).exists(covers) || (at.date - Days(1)).toOption.exists(d => h.on(d).exists(tail))

    /** The next opening strictly after the civil moment, wrapping around the week.
      * `None` means the pattern has no opening transition - always closed, or open the
      * whole week round - and `open` disambiguates which.
      */
    def next(day: Weekday, at: Time): Option[(Weekday, Time)] =
      val from = day.ordinal * 86400 + at.seconds
      val opens = Iterator
        .range(0, 7)
        .toVector
        .flatMap(d => h.posted(Weekday.fromOrdinal(d)).map(s => d * 86400 + s.opens.seconds))
      // An opening is a transition only where the moment before it reads closed - a span
      // that merely abuts the previous one's close is continuation, not opening.
      val transitions = opens.filter { sec =>
        val before = (sec + 604800 - 1) % 604800
        !h.open(Weekday.fromOrdinal(before / 86400), Time.fromSeconds(before % 86400))
      }.sorted
      transitions.find(_ > from).orElse(transitions.headOption).map { sec =>
        (Weekday.fromOrdinal(sec / 86400), Time.fromSeconds(sec % 86400))
      }
    end next

    /** The next opening strictly after the civil date-time, dated; the calendar's own
      * refusal at its ceiling.
      */
    def next(at: DateTime): Either[Date.Error.Year, Option[DateTime]] =
      // The dates the answer can lie on: through the week after the last exception still ahead,
      // past which the pattern alone repeats.
      val last = h.exceptions.keysIterator.filter(d => Ordering[Date].gteq(d, at.date)).maxOption(using Ordering[Date])
      val horizon = last.fold(8L)(d => (d - at.date).value.toLong + 8L)
      def opening(d: Date): Option[DateTime] =
        h.on(d).iterator.map(s => DateTime(d, s.opens)).find { o =>
          Ordering[DateTime].gt(o, at) && (o.time.seconds match
            case 0 => (d - Days(1)).toOption.forall(p => !h.open(DateTime(p, Time.fromSeconds(86399))))
            case s => !h.open(DateTime(d, Time.fromSeconds(s - 1))))
        }
      @scala.annotation.tailrec
      def scan(k: Long): Either[Date.Error.Year, Option[DateTime]] =
        if k > horizon then Right(None)
        else
          at.date + Days(k.toInt) match
            case Left(e)  => Left(e)
            case Right(d) =>
              opening(d) match
                case found @ Some(_) => Right(found)
                case None            => scan(k + 1)
      scan(0)
    end next
  end extension
end OpeningHours

/** How a statutory period runs from the moment of an event - the jurisdiction's convention,
  * never the library's, because the conventions differ and each is an authority's: whether
  * the event's own day counts, whether the period ends with the expiry of its last day or at
  * the corresponding moment, on which day's number a period of months ends, whether a short
  * period of days skips excluded days, how a period in hours runs, whether a last day that
  * is not a business day rolls, and where a period counted back from its event leaves the act.
  * Regulation (EEC, Euratom) 1182/71 art. 3 excludes the event's day and hour, ends a period
  * of months on the date bearing the event day's number (C-171/03 para. 33), rolls a weekend
  * or holiday end to the following working day, and never rolls a period counted back;
  * Tanzania's Cap. 1 s.62 ends a month the day before the date bearing its first day's
  * number; Kenya's Cap. 2 s.57(d) skips excluded days in a period of six days or fewer; FRCP
  * 6(a) runs a period in hours from the moment and rolls its end, and counts a period before
  * an event back to its last day, rolled backward. A period is a [[Counting.Limit]].
  * Instances via [[Counting$ Counting]].
  */
final case class Counting
  (start: Counting.Start,
   end: Counting.End,
   months: Counting.Reckoning,
   short: Int,
   hourly: Counting.Hourly,
   roll: Option[BusinessCalendar.Roll],
   backward: Counting.Backward)
    derives CanEqual

/** The convention axes and the deadline arithmetic for [[Counting]]. */
object Counting:
  /** A time limit counted under a jurisdiction's convention: hours on the timeline (a breach
    * notice's 72 hours), or civil days, months or working days. Signed, since a period may run
    * back from a date.
    */
  enum Limit derives CanEqual:
    case Hours(count: Int)
    case Days(count: world.Days)
    case Months(count: world.Months)

    /** Working days - the calendar's own unit, so a bare count: "seven working days". */
    case Business(count: Int)

  /** A limit in civil units, which a civil date-time counts with no zone. */
  type Civil = Limit.Days | Limit.Months | Limit.Business

  /** Whether the period runs from the event's own day, or from the next day - the event's day
    * excluded. Counted back, whether the event's day is one of the counted days: "ending with
    * the day" counts it, "before a specified day" does not (Tanzania Cap. 1 s.61(1)(c), (d)).
    */
  enum Start derives CanEqual:
    case Inclusive, Exclusive

  /** Whether the period ends with the expiry of its last day (midnight closing it), or at the
    * moment corresponding to its start.
    */
  enum End derives CanEqual:
    case Expiry, Moment

  /** On which day a period of months counted forward ends, under the expiry reading. A period of
    * months counted back runs to the date bearing the event day's number under either reckoning:
    * the one backward reading of months found (Moh v Rimal [2024] UKUT 324 (LC), the twelve months
    * ending with the day of an application on 4 May 2023 beginning on 5 May 2022).
    */
  enum Reckoning derives CanEqual:
    /** On the date bearing the number of the event's day, or the month's last day where it has
      * none: Regulation 1182/71 art. 3(2)(c) as the Court reads it (C-171/03 para. 33, Misset
      * 152/85), BGB s.187(1) with s.188(2), the corresponding-date rule of Dodds v Walker. The
      * event day's number governs whichever way the start counts, so whole months "from and
      * including" a day are [[Whole]].
      */
    case Corresponding

    /** On the day before the date bearing the number of the period's first day, or the month's
      * last day where it has none - whole calendar months: Tanzania Cap. 1 s.62(2)-(3), BGB
      * s.187(2) with s.188(2).
      */
    case Whole
  end Reckoning

  /** How a period stated in hours runs, on the timeline. */
  enum Hourly derives CanEqual:
    /** From the start of the next civil hour, the event's hour excluded, and never rolled forward
      * (Regulation 1182/71 art. 3(1), (2)(a) and (4)).
      */
    case FromNextHour

    /** From the event's moment, never rolled forward. */
    case FromMoment

    /** From the event's moment, an end on a day that is not a business day running to the same
      * time on the next that is (FRCP 6(a)(2)).
      */
    case FromMomentRolled
  end Hourly

  /** Where a period counted back from its event leaves the act, in every unit, hours included. */
  enum Backward derives CanEqual:
    /** Before every counted day or hour: the deadline is the start of the earliest of them, never
      * rolled - CPR 2.8(3)'s clear days, Regulation 1182/71 art. 3(4) second sentence.
      */
    case Clear

    /** On the last day or hour counted: the deadline is that day's expiry, or the moment counted
      * back, rolled under the convention given where its day is no business day - FRCP 6(a)(5),
      * "continuing to count ... backward when measured before an event", with
      * [[BusinessCalendar.Roll.Preceding]].
      */
    case Last(roll: Option[BusinessCalendar.Roll])
  end Backward

  extension (c: Counting)
    /** The deadline of a limit counted from the event at the instant, in the jurisdiction's
      * zone, over the consumer's business calendar. Hours run on the timeline, so a period across
      * a daylight-saving change runs its whole hours. Days, months and working days run on the
      * civil calendar from the zone's reading of the event, and the deadline is the first instant
      * the zone's clock shows it: a skipped time at its transition, a repeated one at its first
      * showing.
      */
    def deadline(at: Instant, zone: Zone, limit: Limit, calendar: BusinessCalendar): Either[BusinessCalendar.Refusal, Instant] =
      limit match
        case Limit.Hours(n) => c.hours(at, zone, n, calendar)
        case civil: Civil   => zone.civil(at).flatMap(c.deadline(_, civil, calendar)).map(zone.first)

    /** The civil deadline of a limit in civil units counted from the civil moment of the event,
      * over the consumer's business calendar where the convention rolls or skips excluded days or
      * the limit is in working days. Counted forward, the period runs from the first day the
      * convention admits and ends as it states. Counted back, it ends where `backward` leaves the
      * act. With the event's day excluded, the moment reading is the expiry reading in both
      * directions, the period's edge a day's start. A limit in working days counts
      * the calendar's business days from the first day the
      * convention admits, rolled to one in the direction of counting: the moment reading lands
      * that many business days on at the start's time; the expiry reading ends with the last of
      * them, a count of none at the start of its first day. It never rolls further, since it
      * lands on business days.
      */
    def deadline(from: DateTime, limit: Civil, calendar: BusinessCalendar): Either[BusinessCalendar.Refusal, DateTime] =
      limit match
        case Limit.Days(n) if n.value != 0 && Math.abs(n.value) <= c.short => c.business(from, n.value, calendar)
        case Limit.Days(n) if n.value < 0                                  =>
          (c.end, c.start) match
            case (End.Moment, Start.Inclusive) => (from.date + n).flatMap(c.landed(_, calendar)).map(DateTime(_, from.time))
            case _                             =>
              val earliest = c.start match
                case Start.Exclusive => from.date + n
                case Start.Inclusive => (from.date + n).flatMap(_ + Days(1))
              earliest.flatMap(c.behind(_, calendar))
        case Limit.Days(n) =>
          val (firstDay, time) = c.opening(from)
          for
            first <- firstDay
            landed <- first + n
            last <- c.reading match
                      case End.Expiry => landed - Days(1)
                      case End.Moment => Right(landed)
            result <- c.close(last, time, calendar)
          yield result
        case Limit.Months(n) if n.value < 0 =>
          val back = from.date.plus(n, Overflow.Constrain)
          (c.end, c.start) match
            case (End.Moment, Start.Inclusive) => back.flatMap(c.landed(_, calendar)).map(DateTime(_, from.time))
            case _                             =>
              val earliest = c.start match
                case Start.Exclusive => back
                case Start.Inclusive => back.flatMap(_ + Days(1))
              earliest.flatMap(c.behind(_, calendar))
        case Limit.Months(n) =>
          val (firstDay, time) = c.opening(from)
          for
            first <- firstDay
            last <- c.reading match
                      case End.Moment => first.plus(n, Overflow.Constrain)
                      case End.Expiry => Counting.last(from.date, n, c.start, c.months)
            result <- c.close(last, time, calendar)
          yield result
        case Limit.Business(n) => c.business(from, n, calendar)

    // Working days from the first day the convention admits, rolled to a business day in the
    // direction of counting. Counted back, the earliest counted day is the last of them.
    private def business(from: DateTime, n: Int, calendar: BusinessCalendar): Either[BusinessCalendar.Refusal, DateTime] =
      val direction = if n >= 0 then 1 else -1
      val (firstDay, time) = c.start match
        case Start.Inclusive => (Right(from.date): Either[BusinessCalendar.Refusal, Date], from.time)
        case Start.Exclusive => (from.date + Days(direction), Time.midnight)
      val toward = if direction > 0 then BusinessCalendar.Roll.Following else BusinessCalendar.Roll.Preceding
      for
        first <- firstDay
        opening <- calendar.roll(first, toward)
        result <- (c.end, c.start) match
                    case (End.Moment, Start.Inclusive) => calendar.plus(opening, n).map(DateTime(_, time))
                    case _ if n > 0                    =>
                      calendar.plus(opening, n - 1).flatMap(_ + Days(1)).map(DateTime(_, Time.midnight))
                    case _ if n < 0 => calendar.plus(opening, n + 1).flatMap(c.behind(_, calendar))
                    case _          => Right(DateTime(opening, Time.midnight))
      yield result
    end business

    // A period in hours on the timeline: from the event's moment, or from the civil hour the event
    // falls in where that hour is excluded - the next hour's start counting forward or under
    // `Last`, the hour's own start under `Clear` - then rolled where the convention rolls hours in
    // the direction counted. The civil hour is read at the offset in force at the event, so an hour
    // the zone repeats is the showing the event fell in.
    private def hours(at: Instant, zone: Zone, n: Int, calendar: BusinessCalendar): Either[BusinessCalendar.Refusal, Instant] =
      val origin: Either[BusinessCalendar.Refusal, Long] = c.hourly match
        case Hourly.FromNextHour =>
          // The civil reading is taken for its refusal alone: an instant past the calendar's years.
          zone.civil(at).map { _ =>
            val hour = at.seconds - Math.floorMod(at.seconds + zone.rules.offsetAt(at.seconds), 3600L)
            if n < 0 && c.backward == Backward.Clear then hour else hour + 3600L
          }
        case _ => Right(at.seconds)
      val roll =
        if n < 0 then
          c.backward match
            case Backward.Clear      => None
            case Backward.Last(roll) => roll
        else if c.hourly == Hourly.FromMomentRolled then c.roll
        else None
      origin.flatMap { o =>
        val end = Instant.seconds(o + n.toLong * 3600L)
        roll match
          case None    => Right(end)
          case Some(r) =>
            zone.civil(end).flatMap(e => calendar.roll(e.date, r).map(d => zone.first(DateTime(d, e.time))))
      }
    end hours

    // Under `Exclusive` the period starts at a midnight, so the moment corresponding to its start
    // is the expiry of its last counted day: one reading, in both directions.
    private def reading: End = if c.start == Start.Exclusive then End.Expiry else c.end

    // The first counted day and the time the period starts at.
    private def opening(from: DateTime): (Either[BusinessCalendar.Refusal, Date], Time) = c.start match
      case Start.Inclusive => (Right(from.date), from.time)
      case Start.Exclusive => (from.date + Days(1), Time.midnight)

    // The last day rolled where the convention rolls, read at the convention's end.
    private def close(last: Date, time: Time, calendar: BusinessCalendar): Either[BusinessCalendar.Refusal, DateTime] =
      for
        rolled <- c.roll.fold(Right(last): Either[BusinessCalendar.Refusal, Date])(calendar.roll(last, _))
        result <- c.reading match
                    case End.Expiry => (rolled + Days(1)).map(DateTime(_, Time.midnight))
                    case End.Moment => Right(DateTime(rolled, time))
      yield result

    // A period counted back whose earliest counted day is `earliest`: the act before it, or by its
    // expiry rolled as the convention states.
    private def behind(earliest: Date, calendar: BusinessCalendar): Either[BusinessCalendar.Refusal, DateTime] =
      c.backward match
        case Backward.Clear      => Right(DateTime(earliest, Time.midnight))
        case Backward.Last(roll) =>
          for
            rolled <- roll.fold(Right(earliest): Either[BusinessCalendar.Refusal, Date])(calendar.roll(earliest, _))
            after <- rolled + Days(1)
          yield DateTime(after, Time.midnight)

    // The day a moment counted back lands on, rolled where the convention rolls a backward end.
    private def landed(day: Date, calendar: BusinessCalendar): Either[BusinessCalendar.Refusal, Date] =
      c.backward match
        case Backward.Clear      => Right(day)
        case Backward.Last(roll) => roll.fold(Right(day): Either[BusinessCalendar.Refusal, Date])(calendar.roll(day, _))
  end extension

  /** The last day of a period of months counted forward from the day `from`, as an instrument's
    * words count it - from and including that day, or from the next - under its month reckoning.
    * No business day enters: a period that only runs, as a retention period does, has no act
    * falling due on its last day to roll.
    */
  def last(from: Date, months: world.Months, counted: Start, reckoning: Reckoning): Either[Date.Error.Year, Date] =
    reckoning match
      case Reckoning.Corresponding => from.plus(months, Overflow.Constrain)
      case Reckoning.Whole         =>
        val first = counted match
          case Start.Inclusive => Right(from)
          case Start.Exclusive => from + Days(1)
        first.flatMap(whole(_, months))

  // Whole calendar months from the first day: the day before the date in the last month bearing
  // its number, or that month's last day where the month has none.
  private def whole(first: Date, n: world.Months): Either[Date.Error.Year, Date] =
    first.plus(n, Overflow.Reject) match
      case Right(landed)           => landed - Days(1)
      case Left(_: Date.Error.Day) =>
        first.plus(n, Overflow.Constrain)
      case Left(e: Date.Error.Year) => Left(e)
end Counting
