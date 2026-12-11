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

import scala.annotation.targetName

import boilerplate.TypedError
import boilerplate.ValueCodec

/** An inclusive civil date interval - the shape commerce states its periods in: the
  * policy period "1 January to 31 December", the statement period, the stay, the
  * rate-validity window. Both bounds are days OF the interval (ISO 8601's own
  * start/end time-interval reading), so an interval is never empty and [[Interval$]]'s
  * `days` counts both edges; the exclusive-end reading commerce also uses (the
  * nights of a stay) is `end - start`, already on [[Date]]. Instances via
  * [[Interval$ Interval]].
  */
opaque type Interval = Long

/** Validated construction, the wire form, and the coverage operations for [[Interval]]. */
object Interval:
  /** Why an interval could not be built or read; a refusal of a bound's date is the date's
    * own ([[Date.Error]]).
    */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals of the interval's own rules. */
  object Error:
    /** The text is not two dates joined by one `/`. */
    case object Form extends Error("not two dates joined by /")
    type Form = Form.type

    /** The end precedes the start. */
    case object Reversed extends Error("the end precedes the start")
    type Reversed = Reversed.type

  /** An interval from `start` to `end` inclusive; reversed bounds are a typed refusal. */
  def of(start: Date, end: Date): Either[Error.Reversed, Interval] =
    if start.days <= end.days then Right(pack(start, end)) else Left(Interval.Error.Reversed)

  /** The single-day interval; total, as the day contains itself. */
  def apply(day: Date): Interval = pack(day, day)

  /** The calendar month as an interval; total, as every month has a first and a last day. */
  @scala.annotation.targetName("ofMonth")
  def apply(month: YearMonth): Interval = pack(month.first, month.last)

  /** A literal of the ISO 8601 interval form, validated while compiling
    * (`Interval("2026-01-01/2026-12-31")`); text known only at run time goes to [[parse]].
    */
  // Same-file transparency makes the validated packed Long the opaque result directly.
  inline def apply(inline value: String): Interval = ${ civil.intervalLiteral('value) }

  // The packed form, for the literal macro.
  private[world] def packed(i: Interval): Long = i

  /** Parses the ISO 8601 interval form `2026-01-01/2026-12-31`. */
  def parse(value: String): Either[Error | Date.Error, Interval] =
    ascii.fields(value, '/') match
      case s :: e :: Nil =>
        for
          start <- Date.parse(s): Either[Error | Date.Error, Date]
          end <- Date.parse(e): Either[Error | Date.Error, Date]
          interval <- of(start, end)
        yield interval
      case _ => Left(Interval.Error.Form)

  // In-package construction from bounds a caller has already proven ordered (the fiscal
  // walk's cursor never passes its end).
  private[world] def make(start: Date, end: Date): Interval = pack(start, end)

  private def pack(start: Date, end: Date): Interval =
    (start.days.toLong << 32) | (end.days.toLong & 0xffffffffL)

  extension (i: Interval)
    def start: Date = Date.fromDays((i >> 32).toInt)
    def end: Date = Date.fromDays(i.toInt)

    /** The ISO 8601 interval form, `2026-01-01/2026-12-31` - what [[Interval.parse]]
      * reads.
      */
    def value: String = s"${i.start.value}/${i.end.value}"

    /** Days in the interval, both edges counted - the per-diem multiplier, as the civil
      * count every date arithmetic takes. Named for what it counts; a measured duration is
      * [[Window]]'s `length`.
      */
    def days: Days = Days((i.end - i.start).value + 1)

    /** Whether the day falls within the interval, edges inclusive - the coverage test. */
    def contains(d: Date): Boolean = i.start.days <= d.days && d.days <= i.end.days

    /** Whether the two intervals share any day - the double-booking test. */
    def overlaps(o: Interval): Boolean =
      i.start.days <= o.end.days && o.start.days <= i.end.days

    /** The shared days, where any - the covered part of a statement period, which is
      * what a proration charges for.
      */
    def intersection(o: Interval): Option[Interval] =
      val s = math.max(i.start.days, o.start.days)
      val e = math.min(i.end.days, o.end.days)
      Option.when(s <= e)(pack(Date.fromDays(s), Date.fromDays(e)))

    /** Whether one interval's last day immediately precedes the other's first -
      * consecutive policy periods, adjacent statements.
      */
    def abuts(o: Interval): Boolean =
      i.end.days + 1 == o.start.days || o.end.days + 1 == i.start.days

    /** One interval covering both, where they overlap or abut - the merged period;
      * disjoint intervals have no union.
      */
    def union(o: Interval): Option[Interval] =
      Option.when(i.overlaps(o) || i.abuts(o))
        (pack(Date.fromDays(math.min(i.start.days, o.start.days)), Date.fromDays(math.max(i.end.days, o.end.days))))

    /** The uncovered days between two disjoint, non-abutting intervals - the gap in
      * cover between two policy periods.
      */
    def gap(o: Interval): Option[Interval] =
      if i.overlaps(o) || i.abuts(o) then None
      else if i.end.days < o.start.days then Some(pack(Date.fromDays(i.end.days + 1), Date.fromDays(o.start.days - 1)))
      else Some(pack(Date.fromDays(o.end.days + 1), Date.fromDays(i.start.days - 1)))
  end extension

  given equality: CanEqual[Interval, Interval] = CanEqual.derived

  /** The wire codec: `parse` and `value`. */
  given codec: ValueCodec.Aux[Interval, Interval.Error | Date.Error] = ValueCodec(parse, Interval.value(_))
  given ordering: Ordering[Interval] = Ordering.by(i => (i.start.days, i.end.days))
end Interval

/** A half-open window over a timeline value - `[start, end)`: the booking from check-in to
  * check-out, the shift, the trading-day window, the meter-reading period, the trace span.
  * Half-open because that is how adjacent windows tile without sharing a moment (the
  * nights of a stay are `Interval`'s inclusive days read this way). One shape over every
  * timeline type world has - [[DateTime]], [[Instant]], [[Moment]] - and a consumer's; a
  * window is never empty, and a civil window reaches the timeline through a [[Zone]]'s
  * `window`, each bound the first instant the zone's clock reaches it. Duration arithmetic
  * lives with the quantity algebra, as it does for the bounds. Instances via
  * [[Window$ Window]].
  */
final case class Window[A] private (start: A, end: A)

/** Validated construction and the coverage algebra for [[Window]]. */
object Window:
  /** Why a window could not be built. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The end does not lie after the start, so the window would be empty or reversed. */
    case object Empty extends Error("the end does not lie after the start")
    type Empty = Empty.type

  /** A window that has begun and not yet ended - the periodic tenancy, the hire until it is
    * off-hired, the employment until terminated - which becomes a [[Window]] once its end is
    * known.
    */
  final case class Ongoing[A](start: A) derives CanEqual

  extension [A: Ordering as ord](o: Ongoing[A])
    /** Whether the moment falls within the commitment: at or after its start. */
    @targetName("ongoingContains")
    def contains(a: A): Boolean = ord.lteq(o.start, a)

    /** Whether the commitment shares any moment with the window. */
    @targetName("ongoingOverlaps")
    def overlaps(w: Window[A]): Boolean = ord.lt(o.start, w.end)

    /** The commitment ended at `end`: the window it ran, refused where it would be empty. */
    def ends(end: A): Either[Error.Empty, Window[A]] = Window.of(o.start, end)

  /** A window from `start` up to but excluding `end`; an empty or reversed pair is a
    * typed refusal.
    */
  def of[A: Ordering](start: A, end: A): Either[Error.Empty, Window[A]] =
    if Ordering[A].lt(start, end) then Right(new Window(start, end)) else Left(Error.Empty)

  // In-package construction from bounds a caller has already proven ordered.
  private[world] def make[A](start: A, end: A): Window[A] = new Window(start, end)

  extension [A: Ordering as ord](w: Window[A])
    /** Whether the moment falls within the window: the start included, the end not. */
    def contains(a: A): Boolean = ord.lteq(w.start, a) && ord.lt(a, w.end)

    /** Whether the two windows share any moment - the double-booking test. */
    def overlaps(o: Window[A]): Boolean = ord.lt(w.start, o.end) && ord.lt(o.start, w.end)

    /** Whether one window ends exactly where the other starts - consecutive shifts. */
    def abuts(o: Window[A]): Boolean = ord.equiv(w.end, o.start) || ord.equiv(o.end, w.start)

    /** Whether the window shares any moment with a commitment still running - the booking
      * against a periodic tenancy.
      */
    @targetName("overlapsOngoing")
    def overlaps(o: Ongoing[A]): Boolean = ord.lt(o.start, w.end)

    /** The moments the window shares with a commitment still running, where any - a month's
      * billing clipped to a tenancy that began within it.
      */
    @targetName("intersectionOngoing")
    def intersection(o: Ongoing[A]): Option[Window[A]] =
      val s = ord.max(w.start, o.start)
      Option.when(ord.lt(s, w.end))(new Window(s, w.end))

    /** The shared moments, where any. */
    def intersection(o: Window[A]): Option[Window[A]] =
      val s = ord.max(w.start, o.start)
      val e = ord.min(w.end, o.end)
      Option.when(ord.lt(s, e))(new Window(s, e))

    /** One window covering both, where they overlap or abut - disjoint windows have no
      * union, and a caller wanting the hull takes the bounds itself.
      */
    def union(o: Window[A]): Option[Window[A]] =
      Option.when(w.overlaps(o) || w.abuts(o))(new Window(ord.min(w.start, o.start), ord.max(w.end, o.end)))

    /** The uncovered moments between two disjoint windows - the free slot on the board. */
    def gap(o: Window[A]): Option[Window[A]] =
      if w.overlaps(o) || w.abuts(o) then None
      else if ord.lt(w.end, o.start) then Some(new Window(w.end, o.start))
      else Some(new Window(o.end, w.start))
  end extension

  given equality: [A] => CanEqual[Window[A], Window[A]] = CanEqual.derived
  given ordering: [A: Ordering] => Ordering[Window[A]] = Ordering.by(w => (w.start, w.end))
end Window
