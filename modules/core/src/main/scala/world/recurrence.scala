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

/** A rule by which an obligation recurs on civil days: rent reviewed every three years, a
  * standing order on the 31st, a return due monthly, a class on Tuesdays and Thursdays. The
  * rule is anchored at a day and generates the days on or after it that match; where a
  * month lacks the day, the rule's own [[Overflow]] policy decides - omitted (RFC 7529's
  * default), the month's last day, the next month's first, or a refusal. Occurrences are
  * civil: a time of day and a [[Zone]] make them instants, one `resolve` each, so the
  * daylight-saving question stays visible where iCalendar drops the skipped ones silently.
  * RFC 5545's `recur` is a wire form whose common cases project onto this value; world reads
  * and writes none. Instances via [[Recurrence$ Recurrence]].
  */
final case class Recurrence private (from: Date, rule: Recurrence.Rule, until: Recurrence.Until) derives CanEqual

/** The rule vocabulary, validated construction and the occurrence queries for
  * [[Recurrence]].
  */
object Recurrence:
  /** Why a recurrence could not be built: each arm names the part of the rule that broke. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** A step of less than one unit. */
    case object Every extends Error("a step of less than one")
    type Every = Every.type

    /** A day of the month outside 1 to 31. */
    case object Day extends Error("a day of the month outside 1 to 31")
    type Day = Day.type

    /** A weekday ordinal outside 1 to 5 or -5 to -1. */
    case object Nth extends Error("a weekday ordinal outside 1 to 5 or -5 to -1")
    type Nth = Nth.type

    /** A weekly rule naming no weekday. */
    case object Weekdays extends Error("a weekly rule naming no weekday")
    type Weekdays = Weekdays.type

    /** A count of less than one occurrence. */
    case object Count extends Error("a count of less than one")
    type Count = Count.type

    /** An end before the anchor. */
    case object Through extends Error("an end before the anchor")
    type Through = Through.type
  end Error

  /** Which day of a month a monthly or yearly rule falls on. */
  enum Day derives CanEqual:
    /** A fixed day, with what happens in a month that lacks it. */
    case Fixed(day: Int, overflow: Overflow)

    /** The month's last day. */
    case Last

    /** The `n`th `weekday` of the month, from the end where `n` is negative (`Nth(-1,
      * Friday)` is the last Friday); a month without one has no occurrence.
      */
    case Nth(n: Int, weekday: Weekday)

  /** The step and its selector. Weeks are counted from the anchor's own day, so no week-start
    * convention enters; the weekday set selects within each cycle.
    */
  enum Rule derives CanEqual:
    case Daily(every: Int)
    case Weekly(every: Int, on: EnumSet[Weekday])
    case Monthly(every: Int, on: Day)
    case Yearly(every: Int, month: Month, on: Day)

  /** Where the recurrence ends: after a number of occurrences, on a last admissible day, or
    * never.
    */
  enum Until derives CanEqual:
    case Count(occurrences: Int)
    case Through(last: Date)
    case Open

  /** A recurrence from its anchor, rule and end, each part validated. */
  def of(from: Date, rule: Rule, until: Until): Either[Error, Recurrence] =
    def day(d: Day): Option[Error] = d match
      case Day.Fixed(n, _) if n < 1 || n > 31         => Some(Error.Day)
      case Day.Nth(n, _) if n == 0 || n > 5 || n < -5 => Some(Error.Nth)
      case _                                          => None
    val refusal = rule match
      case Rule.Daily(e) if e < 1           => Some(Error.Every)
      case Rule.Weekly(e, _) if e < 1       => Some(Error.Every)
      case Rule.Weekly(_, on) if on.isEmpty => Some(Error.Weekdays)
      case Rule.Monthly(e, _) if e < 1      => Some(Error.Every)
      case Rule.Monthly(_, on)              => day(on)
      case Rule.Yearly(e, _, _) if e < 1    => Some(Error.Every)
      case Rule.Yearly(_, _, on)            => day(on)
      case _                                => None
    val end = until match
      case Until.Count(n) if n < 1                              => Some(Error.Count)
      case Until.Through(last) if Ordering[Date].lt(last, from) => Some(Error.Through)
      case _                                                    => None
    refusal.orElse(end).toLeft(Recurrence(from, rule, until))
  end of

  extension (r: Recurrence)
    /** The occurrences within the interval, in order. Refused only where a policy refuses -
      * `Reject` meeting a month that lacks its day, or a consumer's policy a day it cannot place.
      */
    def occurrences(within: Interval): Either[Date.Error.Year | Date.Error.Day | Overflow.Error.Undecided, Vector[Date]] =
      r.walk(Vector.empty[Date], Some(within.end)) { (acc, d) =>
        if Ordering[Date].lt(d, within.start) then (acc, true) else (acc :+ d, true)
      }

    /** The first occurrence strictly after the day; `None` where the recurrence has ended or
      * never occurs again within the calendar.
      */
    def next(after: Date): Either[Date.Error.Year | Date.Error.Day | Overflow.Error.Undecided, Option[Date]] =
      r.walk(Option.empty[Date], None) { (acc, d) =>
        if Ordering[Date].gt(d, after) then (Some(d), false) else (acc, true)
      }

    // Walks the slots in order, folding each admitted occurrence until the fold says stop,
    // the recurrence's own end is reached, or a slot begins past the bound asked about - so a
    // rule whose slots are all omissions stops at the bound, not at the calendar's end.
    // `until` counts occurrences from the anchor, so an interval query still begins there.
    private def walk[A](zero: A, bound: Option[Date])(step: (A, Date) => (A, Boolean)): Either[Date.Error.Year | Date.Error.Day |
                                                                                                 Overflow.Error.Undecided,
                                                                                               A] =
      val last = (r.until match
        case Until.Through(l) => Some(l)
        case _                => None
      ).fold(bound)(l => Some(bound.fold(l)(b => Ordering[Date].min(b, l))))
      val quota = r.until match
        case Until.Count(n) => n
        case _              => Int.MaxValue
      @scala.annotation.tailrec
      def go
          (rest: LazyList[(Date, Either[Date.Error.Year | Date.Error.Day | Overflow.Error.Undecided, Option[Date]])],
           acc: A,
           seen: Int): Either[Date.Error.Year | Date.Error.Day | Overflow.Error.Undecided, A] =
        rest match
          case (begins, slot) #:: tail =>
            if last.exists(l => Ordering[Date].gt(begins, l)) then Right(acc)
            else
              slot match
                case Left(invalid)  => Left(invalid)
                case Right(None)    => go(tail, acc, seen)
                case Right(Some(d)) =>
                  if last.exists(l => Ordering[Date].gt(d, l)) then Right(acc)
                  else
                    val (next, continue) = step(acc, d)
                    if !continue || seen + 1 >= quota then Right(next) else go(tail, next, seen + 1)
          case _ => Right(acc)
      go(r.slots, zero, 0)
    end walk

    // The candidate sequence: every slot the rule names on or after the anchor, with the
    // earliest day it could produce - each a day, an omission (a policy landing on none, a
    // month without its nth weekday), or a policy's refusal - ending where the calendar ends.
    private def slots: LazyList[(Date, Either[Date.Error.Year | Date.Error.Day | Overflow.Error.Undecided, Option[Date]])] =
      def onOrAfter(e: Either[Date.Error.Year | Date.Error.Day | Overflow.Error.Undecided, Option[Date]]): Either[
        Date.Error.Year | Date.Error.Day | Overflow.Error.Undecided,
        Option[Date]] =
        e.map(_.filter(d => Ordering[Date].gteq(d, r.from)))
      def inMonth(ym: YearMonth, on: Day): Either[Date.Error.Year | Date.Error.Day | Overflow.Error.Undecided, Option[Date]] = on match
        case Day.Fixed(d, overflow) =>
          if d <= ym.length then Right(Some(Date.fromCivil(ym.year, ym.month.value, d)))
          else overflow.resolve(ym.year, ym.month.value, d).map(overflow.landed)
        case Day.Last            => Right(Some(ym.last))
        case Day.Nth(n, weekday) =>
          val first = ym.first
          val ahead = (weekday.ordinal - first.weekday.ordinal + 7) % 7
          val day =
            if n > 0 then 1 + ahead + 7 * (n - 1)
            else 1 + ahead + 7 * ((ym.length - 1 - ahead) / 7) + 7 * (n + 1)
          Right(Option.when(day >= 1 && day <= ym.length)(Date.fromCivil(ym.year, ym.month.value, day)))
      def monthOf(offset: Long): Option[YearMonth] =
        val total = r.from.year.toLong * 12 + (r.from.month.value - 1) + offset
        val y = Math.floorDiv(total, 12L)
        Option.when(y >= 1 && y <= 9999)(YearMonth.fromPacked(y.toInt * 100 + Math.floorMod(total, 12L).toInt + 1))
      def day(offset: Long): Option[Date] = Date.shift(r.from, offset).toOption
      val candidates: LazyList[Option[(Date, Either[Date.Error.Year | Date.Error.Day | Overflow.Error.Undecided, Option[Date]])]] =
        r.rule match
          case Rule.Daily(every) =>
            LazyList.iterate(0L)(_ + 1).map(k => day(k * every).map(d => (d, Right(Some(d)))))
          case Rule.Weekly(every, on) =>
            val offsets = Iterator.range(0, 7).filter(j => on.contains(Weekday.fromOrdinal((r.from.weekday.ordinal + j) % 7))).toVector
            LazyList.iterate(0L)(_ + 1).flatMap(k => offsets.map(j => day(7L * every * k + j).map(d => (d, Right(Some(d))))))
          case Rule.Monthly(every, on) =>
            LazyList.iterate(0L)(_ + 1).map(k => monthOf(k * every).map(ym => (ym.first, onOrAfter(inMonth(ym, on)))))
          case Rule.Yearly(every, m, on) =>
            LazyList.iterate(0L)(_ + 1).map { k =>
              val year = r.from.year.toLong + k * every
              Option.when(year <= 9999)(YearMonth.fromPacked(year.toInt * 100 + m.value)).map(ym => (ym.first, onOrAfter(inMonth(ym, on))))
            }
      candidates.takeWhile(_.nonEmpty).flatten
    end slots
  end extension
end Recurrence
