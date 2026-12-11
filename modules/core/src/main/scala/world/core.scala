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
import boilerplate.ValueCodec

/** Rounding mode for every explicit rounding boundary in world. */
enum Rounding derives CanEqual:
  case Up, Down, Ceiling, Floor, HalfUp, HalfDown, HalfEven

/** Division by zero, the one undefined arithmetic operation over world values: the
  * arithmetic concept's one refusal, surfaced unchanged by every door that divides.
  */
case object Undefined extends TypedError("division by zero", None)

/** The failure's type, so a signature reads `Either[Undefined, A]` rather than
  * naming the singleton's `.type`.
  */
type Undefined = Undefined.type

/** Day of the week, Monday-first as ISO 8601 numbers them. */
enum Weekday derives CanEqual, EnumSet.Cases:
  case Monday, Tuesday, Wednesday, Thursday, Friday, Saturday, Sunday

/** A territory's week conventions (CLDR week data): first day shown on a calendar, the minimal
  * days rule for week numbering, and the weekend bounds (inclusive; Uganda's weekend is one day,
  * Egypt's is Friday to Saturday).
  */
final case class Week(first: Weekday, minimalDays: Int, weekendStart: Weekday, weekendEnd: Weekday) derives CanEqual

/** Week numbering under a territory's own rules, for [[Week]]. */
object Week:
  /** A week-of-year designation: the week-bearing year and the week within it - a late
    * December date may already sit in next year's week one, an early January date in the
    * prior year's last week.
    */
  final case class Number(year: Int, week: Int) derives CanEqual
  object Number:
    given ordering: Ordering[Number] = Ordering.by(n => (n.year, n.week))

  extension (w: Week)
    /** The CLDR week number of a date under these rules: week one is the first week,
      * beginning on `first`, holding at least `minimalDays` days of the new year - the
      * retail week, the payroll week, the report header.
      */
    def number(d: Date): Number =
      def weekOne(y: Int): Option[Date] =
        Date.of(y, 1, 1).toOption.flatMap { jan1 =>
          val offset = (jan1.weekday.ordinal - w.first.ordinal + 7) % 7
          val shift = if 7 - offset >= w.minimalDays then -offset else 7 - offset
          (jan1 + Days(shift)).toOption
        }
      def within(y: Int): Option[Number] =
        weekOne(y).filter(s => (d - s).value >= 0).map(s => Number(y, (d - s).value / 7 + 1))
      within(d.year + 1)
        .filter(_ => d.month.value == 12)
        .orElse(within(d.year))
        .orElse(within(d.year - 1))
        // The civil floor: only the first days of year 1 have no prior week to belong to.
        .getOrElse(Number(d.year, 1))
  end extension
end Week

/** What civil arithmetic does when the computed day does not exist in the target month -
  * 31 January plus one month. The concept is open, as [[Calendar]] and [[Basis]] are: the
  * shipped policies are the ones the standards name (RFC 7529's omit, backward and forward
  * skips; a strict refusal), and a consumer's - the last business day of the month, say - is
  * one more instance. The outcome's type follows the policy: a [[Overflow.Total]] policy
  * always lands on a day and a [[Overflow.Partial]] one may land on none, so
  * `d.plus(Months(1), Overflow.Constrain)` yields a `Date` and `Overflow.Skip` an
  * `Option[Date]`, with no `Option` on a caller that never asked for one. Named at every
  * call site, never defaulted. Instances via [[Overflow$ Overflow]].
  */
abstract class Overflow(val name: String) derives CanEqual:
  type Out

  /** What reaching a day under this policy can refuse: the calendar's range always, the
    * missing day where the policy refuses it, and a day a consumer's policy cannot place from
    * its own data - typed by the policy as the outcome is, so a policy that never refuses the
    * day never makes its caller handle that refusal.
    */
  type Refusal >: Date.Error.Year <: Date.Error.Year | Date.Error.Day | Overflow.Error.Undecided

  /** The outcome for a day the month lacks: `day` exceeds the length of `month` in `year`;
    * the calendar's own refusal where the outcome would leave its range.
    */
  def resolve(year: Int, month: Int, day: Int): Either[Refusal, Out]

  /** A day that exists, as this policy's outcome. */
  def lift(day: Date): Out

  /** The outcome read as a day, where it landed on one. */
  def landed(out: Out): Option[Date]
end Overflow

/** The two outcome shapes and the shipped policies. */
object Overflow:
  /** Why a consumer's policy could not place a day. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The policy's own data cannot place the day, the payload: a last-business-day policy
      * whose holiday list does not reach it.
      */
    final case class Undecided(on: Date) extends Error("a day the policy's own data cannot place")

  /** A policy that always lands on a day. */
  abstract class Total(label: String) extends Overflow(label):
    type Out = Date
    final def lift(day: Date): Date = day
    final def landed(out: Date): Option[Date] = Some(out)

  /** A policy that may land on no day. */
  abstract class Partial(label: String) extends Overflow(label):
    type Out = Option[Date]
    final def lift(day: Date): Option[Date] = Some(day)
    final def landed(out: Option[Date]): Option[Date] = out

  /** The month's last day - RFC 7529's `SKIP=BACKWARD`, TC39 Temporal's `constrain`. */
  object Constrain extends Total("constrain"):
    type Refusal = Date.Error.Year
    def resolve(year: Int, month: Int, day: Int): Either[Date.Error.Year, Date] =
      if year < 1 || year > 9999 then Left(Date.Error.Year)
      else Right(Date.fromCivil(year, month, civil.length(year, month)))

  /** A typed refusal - TC39 Temporal's `reject`, `java.time`'s strict resolver. */
  object Reject extends Total("reject"):
    type Refusal = Date.Error.Year | Date.Error.Day
    def resolve(year: Int, month: Int, day: Int): Either[Date.Error.Year | Date.Error.Day, Date] =
      Left(Date.Error.Day)

  /** No day at all - RFC 7529's `SKIP=OMIT`, iCalendar's own default: the occurrence is
    * omitted.
    */
  object Skip extends Partial("skip"):
    type Refusal = Date.Error.Year
    def resolve(year: Int, month: Int, day: Int): Either[Date.Error.Year, Option[Date]] = Right(None)

  /** The following month's first day - RFC 7529's `SKIP=FORWARD`. */
  object Forward extends Total("forward"):
    type Refusal = Date.Error.Year
    def resolve(year: Int, month: Int, day: Int): Either[Date.Error.Year, Date] =
      YearMonth.of(year, month).flatMap(ym => YearMonth.+(ym)(Months(1))).map(_.first).left.map(_ => Date.Error.Year)
end Overflow

// Wire parsers and code folds are ASCII by every governing standard: platform predicates
// (Character.isDigit admits every Unicode Nd; no-argument case folds read the ambient
// default locale, diverging under tr/az and across platforms) are barred from them.
// What a name may not begin or end with, since each makes it read as another name: Unicode's White_Space
// (PropList, 18.0.0) - the no-break and ideographic spaces among them - the ISO controls, and the characters
// that show as nothing (`invisible`). A name may end in one sequence Unicode defines to close with such
// characters, after the visible character it modifies: a variation sequence or an RGI emoji tag sequence.
private[world] object spaces:
  def white(c: Char): Boolean =
    (c >= '\u0009' && c <= '\u000D') || c == ' ' || c == '\u0085' || c == '\u00A0' || c == '\u1680'
      || (c >= '\u2000' && c <= '\u200A') || c == '\u2028' || c == '\u2029' || c == '\u202F' || c == '\u205F' || c == '\u3000'

  // Empty, holding a surrogate that pairs with none, or beginning or ending, by code point, with one of them: its end
  // read before the one closing sequence it may end in.
  def padded(s: String): Boolean =
    s.isEmpty || unpaired(s, 0) || edge(s.codePointAt(0)) || {
      val end = closed(s)
      end == 0 || edge(s.codePointBefore(end))
    }

  // Where the text ends before the one closing sequence it ends with, or its length where it ends with none: an RGI
  // emoji tag sequence's tag characters and cancel tag after its base, or a variation selector after a base Unicode
  // defines that variation sequence for.
  private def closed(s: String): Int =
    val last = s.codePointBefore(s.length)
    val start = s.length - Character.charCount(last)
    // From `k` back over the tag characters, gathering the letters and digits they tag.
    @scala.annotation.tailrec
    def tagged(k: Int, spec: List[Char]): Int =
      if k > 0 && tag(s.codePointBefore(k)) then tagged(k - 2, (s.codePointBefore(k) - 0xe0000).toChar :: spec)
      else if spec.nonEmpty && k > 0 && s.codePointBefore(k) == invisible.tagBase && invisible.tags(spec.mkString) then k
      else s.length
    if last == 0xe007f then tagged(start, Nil)
    else if start > 0 && invisible.varies(s.codePointBefore(start), last) then start
    else s.length
  end closed

  private def tag(cp: Int): Boolean = cp >= 0xe0020 && cp <= 0xe007e

  // Whether a surrogate stands alone at or after `i`: a high one with no low one after it, or a low one with no high
  // one before.
  @scala.annotation.tailrec
  private def unpaired(s: String, i: Int): Boolean =
    if i >= s.length then false
    else if Character.isHighSurrogate(s.charAt(i)) then
      if i + 1 < s.length && Character.isLowSurrogate(s.charAt(i + 1)) then unpaired(s, i + 2) else true
    else if Character.isLowSurrogate(s.charAt(i)) then true
    else unpaired(s, i + 1)

  private def edge(cp: Int): Boolean =
    (cp <= 0xffff && white(cp.toChar)) || Character.isISOControl(cp) || invisible.ignorable(cp)
end spaces

private[world] object ascii:
  inline def digit(ch: Char): Boolean = ch >= '0' && ch <= '9'
  inline def letter(ch: Char): Boolean = ch >= 'A' && ch <= 'Z' || ch >= 'a' && ch <= 'z'
  inline def letterOrDigit(ch: Char): Boolean = letter(ch) || digit(ch)
  def digits(s: String): Boolean = s.nonEmpty && s.forall(digit)

  /** Strict unsigned decimal read: ASCII digits only, no sign, no leading `+`. */
  def int(s: String): Option[Int] =
    if !digits(s) || s.length > 9 then None else Some(s.foldLeft(0)((n, ch) => n * 10 + (ch - '0')))
  def long(s: String): Option[Long] =
    if !digits(s) || s.length > 18 then None
    else Some(s.foldLeft(0L)((n, ch) => n * 10 + (ch - '0')))
  def lower(s: String): String =
    s.map(ch => if ch >= 'A' && ch <= 'Z' then (ch + 32).toChar else ch)
  def upper(s: String): String =
    s.map(ch => if ch >= 'a' && ch <= 'z' then (ch - 32).toChar else ch)

  // Every field between `separator`s, the empty ones at either end among them, so a text with a
  // separator too many has a field too many for its reader. By index from the right, prepending, so
  // a civil read builds the list it matches and no other collection; Scala Native's `split` reaches
  // its regular-expression engine, which every program calling it then links.
  def fields(s: String, separator: Char): ::[String] =
    @scala.annotation.tailrec
    def walk(k: Int, end: Int, found: List[String]): ::[String] =
      if k < 0 then ::(s.substring(0, end), found)
      else if s.charAt(k) == separator then walk(k - 1, k, s.substring(k + 1, end) :: found)
      else walk(k - 1, end, found)
    walk(s.length - 1, s.length, Nil)
end ascii

private[world] object rounder:
  def jdk(mode: Rounding): java.math.RoundingMode = mode match
    case Rounding.Up       => java.math.RoundingMode.UP
    case Rounding.Down     => java.math.RoundingMode.DOWN
    case Rounding.Ceiling  => java.math.RoundingMode.CEILING
    case Rounding.Floor    => java.math.RoundingMode.FLOOR
    case Rounding.HalfUp   => java.math.RoundingMode.HALF_UP
    case Rounding.HalfDown => java.math.RoundingMode.HALF_DOWN
    case Rounding.HalfEven => java.math.RoundingMode.HALF_EVEN

  // Shared engine: round `n` to `scale` under a world Rounding mode.
  def apply(n: BigDecimal, scale: Int, mode: Rounding): BigDecimal =
    val m = mode match
      case Rounding.Up       => BigDecimal.RoundingMode.UP
      case Rounding.Down     => BigDecimal.RoundingMode.DOWN
      case Rounding.Ceiling  => BigDecimal.RoundingMode.CEILING
      case Rounding.Floor    => BigDecimal.RoundingMode.FLOOR
      case Rounding.HalfUp   => BigDecimal.RoundingMode.HALF_UP
      case Rounding.HalfDown => BigDecimal.RoundingMode.HALF_DOWN
      case Rounding.HalfEven => BigDecimal.RoundingMode.HALF_EVEN
    n.setScale(scale, m)
end rounder

/** A civil day, without zone or time, represented as its calendar-neutral identity - the
  * epoch-day count - because a day is not its labelling: every calendar in commercial use
  * labels the same days. The Gregorian calendar is the interchange labelling (ISO 8601 wire
  * forms, literals, the component accessors), valid over years 1 to 9999; a [[Calendar]]
  * labels and counts the same values. Instances via [[Date$ Date]].
  */
opaque type Date = Int

/** Factory, accessors, and explicit-policy civil arithmetic for [[Date]]. */
object Date:
  /** Why a date could not be built, read or reached. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals, each naming the constraint the input broke. */
  object Error:
    /** What building a date from its components can refuse. */
    sealed trait Components extends Error

    /** The text is not the ISO 8601 extended calendar form `YYYY-MM-DD`. */
    case object Form extends Error("not the ISO 8601 extended calendar form")
    type Form = Form.type

    /** The year lies outside 1 to 9999, the interchange labelling's range: given so, or
      * reached so by arithmetic.
      */
    case object Year extends Error("year outside 1 to 9999"), Components
    type Year = Year.type
    case object Month extends Error("month outside 1 to 12"), Components
    type Month = Month.type

    /** The month has no such day - given so, or reached so under [[Overflow.Reject]]. */
    case object Day extends Error("no such day in the month"), Components
    type Day = Day.type

    private[world] def of(fault: civil.Fault): Error = fault match
      case civil.Fault.Year  => Year
      case civil.Fault.Month => Month
      case civil.Fault.Day   => Day
      case _                 => Form
  end Error

  /** A compile-time-validated date literal from components: an impossible constant fails the
    * build with the scheme's own message, and non-constant arguments are directed to
    * [[Date.of]].
    */
  // Same-file transparency makes the validated packed Expr[Int] the opaque result directly.
  inline def apply(inline year: Int, inline month: Int, inline day: Int): Date =
    ${ civil.literal('year, 'month, 'day) }

  /** The same, from the ISO 8601 extended calendar form. */
  inline def apply(inline value: String): Date = ${ civil.literal('value) }

  def of(year: Int, month: Int, day: Int): Either[Error.Components, Date] =
    civil.date(year, month, day).left.map {
      case civil.Fault.Year  => Error.Year
      case civil.Fault.Month => Error.Month
      case _                 => Error.Day
    }

  /** The typed-component overload: a caller holding a [[Month]] builds the date without
    * unwrapping it; only the year and day can now fail.
    */
  def of(year: Int, month: Month, day: Int): Either[Error.Year | Error.Day, Date] =
    if year < 1 || year > 9999 then Left(Error.Year)
    else if day < 1 || day > civil.length(year, month.value) then Left(Error.Day)
    else Right(civil.fromCivil(year, month.value, day))

  /** Validated construction from the epoch-day count itself - the calendar
    * contract's entry, and any consumer computing days directly; the count is the
    * calendar-neutral identity, so no labelling is involved at all.
    */
  def days(value: Long): Either[Error.Year, Date] =
    if value >= first && value <= last then Right(value.toInt) else Left(Error.Year)

  /** Parses the ISO 8601 extended calendar form (`2026-07-23`) only; ordinal and week forms
    * are deliberately not admitted, as TC39 Temporal also decides.
    */
  def parse(value: String): Either[Error, Date] = civil.parse(value).left.map(Error.of)

  private def lengthOf(y: Int, m: Int): Int = civil.length(y, m)

  // The day arithmetic in Long, so a count whose multiple leaves the Int range is the
  // calendar's typed refusal rather than a wrapped day.
  private[world] def shift(d: Date, days: Long): Either[Error.Year, Date] =
    val nd = d.toLong + days
    if nd >= first && nd <= last then Right(nd.toInt) else Left(Error.Year)

  private def months(d: Date, count: Long, overflow: Overflow): Either[overflow.Refusal, overflow.Out] =
    val total = civil.civilOf(d)._1.toLong * 12 + (civil.civilOf(d)._2 - 1) + count
    val y = Math.floorDiv(total, 12L)
    val m = Math.floorMod(total, 12L).toInt + 1
    val day = civil.civilOf(d)._3
    if y < 1 || y > 9999 then Left(Date.Error.Year)
    else if day <= lengthOf(y.toInt, m) then Right(overflow.lift(civil.fromCivil(y.toInt, m, day)))
    else overflow.resolve(y.toInt, m, day)
  private[world] def length(y: Int, m: Int): Int = civil.length(y, m)

  /** Total construction from components already known valid (the month bridge's edges). */
  private[world] def fromCivil(y: Int, m: Int, d: Int): Date = civil.fromCivil(y, m, d)

  /** Total re-entry from an epoch day another value already validated (the interval's
    * unpack seam).
    */
  private[world] def fromDays(value: Int): Date = value

  // The epoch-day bounds of the interchange labelling's validity: 0001-01-01..9999-12-31.
  private val first: Int = civil.fromCivil(1, 1, 1)
  private val last: Int = civil.fromCivil(9999, 12, 31)

  extension (d: Date)
    /** The epoch-day count (days since 1970-01-01, negative before) - the
      * calendar-neutral identity every calendar labels.
      */
    def days: Int = d
    def year: Int = civil.civilOf(d)._1
    def month: Month = Month.fromNumber(civil.civilOf(d)._2)
    def day: Int = civil.civilOf(d)._3

    /** The ISO 8601 extended calendar form, `2026-07-23` - the string [[Date.parse]] reads. */
    def value: String =
      val (y, m, dd) = civil.civilOf(d)
      digits.padded(y, 4) + "-" + digits.padded(m, 2) + "-" + digits.padded(dd, 2)

    /** The month this date falls in - the bridge every monthly statement, ageing bucket,
      * and end-of-month computation walks.
      */
    def yearMonth: YearMonth =
      val (y, m, _) = civil.civilOf(d)
      YearMonth.fromPacked(y * 100 + m)
    def weekday: Weekday = Weekday.fromOrdinal(Math.floorMod(d + 3, 7))

    /** Calendar arithmetic: the exact units (days, weeks) carry the symbols, as every
      * amount-like value across the surface does, and the irregular ones (months, years)
      * carry the verb `plus` with their [[Overflow]] policy, because a symbol cannot name
      * one. A result outside years 1 to 9999 is a typed failure; the day count itself is a
      * bare addition, since the representation IS the count.
      */
    @scala.annotation.targetName("plusDays")
    def +(n: Days): Either[Error.Year, Date] = Date.shift(d, n.value.toLong)

    @scala.annotation.targetName("minusDays")
    def -(n: Days): Either[Error.Year, Date] = Date.shift(d, -n.value.toLong)

    /** Seven exact days per week. */
    @scala.annotation.targetName("plusWeeks")
    def +(n: Weeks): Either[Error.Year, Date] = Date.shift(d, n.value.toLong * 7)

    @scala.annotation.targetName("minusWeeks")
    def -(n: Weeks): Either[Error.Year, Date] = Date.shift(d, -n.value.toLong * 7)

    /** Signed calendar days from `other` to this date - a bare subtraction, since the
      * representation IS the day count: `end - start` is the exclusive-end count (the nights
      * of a stay), and [[Interval]]'s `days` the inclusive one.
      */
    @scala.annotation.targetName("minusDate")
    def -(other: Date): Days = Days(d - other)

    /** Month arithmetic with the day-overflow policy named at the call site, the outcome
      * typed by the policy: 2026-01-31 plus one month is 2026-02-28 under `Constrain`, a
      * typed failure under `Reject`, `None` under `Skip` and 2026-03-01 under `Forward`.
      */
    @scala.annotation.targetName("plusMonths")
    def plus(n: Months, overflow: Overflow): Either[overflow.Refusal, overflow.Out] =
      Date.months(d, n.value.toLong, overflow)

    /** Twelve months per year, under the same policy. */
    @scala.annotation.targetName("plusYears")
    def plus(n: Years, overflow: Overflow): Either[overflow.Refusal, overflow.Out] =
      Date.months(d, n.value.toLong * 12, overflow)

    /** Completed calendar months from this date to `until`, the anniversary day clamped as
      * under `Constrain` (the 31st is reached on a shorter month's last day); negative when
      * `until` precedes this date. A statute's "month or part thereof" is the months
      * started: this count plus one where any day remains.
      */
    def months(until: Date): Long =
      if Ordering[Date].lt(until, d) then -Date.months(until)(d)
      else
        val whole = (until.year - d.year) * 12L + (until.month.value - d.month.value)
        val anniversaryDay = math.min(d.day, lengthOf(until.year, until.month.value))
        if until.day >= anniversaryDay then whole else whole - 1

    /** Completed calendar years (anniversaries) from this date to `until` - the
      * age-of-majority computation, its boundary named: the 29 February anniversary falls
      * on 28 February in common years (`Constrain` semantics, as month arithmetic under
      * [[Overflow]]). A statute
      * that reads the anniversary as 1 March instead is the explicit composition
      * `(d + Days(1)).map(_.years(until))`. Negative when `until` precedes this date.
      */
    def years(until: Date): Long =
      if Ordering[Date].lt(until, d) then -until.years(d)
      else
        val anniversaryDay = math.min(d.day, lengthOf(until.year, d.month.value))
        val reached =
          until.month.value > d.month.value || (until.month.value == d.month.value && until.day >= anniversaryDay)
        until.year - d.year - (if reached then 0 else 1)

    /** The next occurrence of `w`, strictly after this date. */
    def next(w: Weekday): Either[Error.Year, Date] =
      val ahead = (w.ordinal - d.weekday.ordinal + 7) % 7
      Date.+(d)(Days(if ahead == 0 then 7 else ahead))
  end extension

  given equality: CanEqual[Date, Date] = CanEqual.derived

  /** The wire codec: `parse` and `value`. */
  given codec: ValueCodec.Aux[Date, Error] = ValueCodec(parse, Date.value(_))
  given ordering: Ordering[Date] = Ordering.Int.on(identity)
  given classified: Classified[Date] = Classified(Classification.None)
end Date

/** A civil time of day at second precision, without zone. `24:00:00` is admitted as the
  * end-of-day instant (business closing time, per ISO 8601-1 Amd 1's legal reading); it orders
  * after every other time of its day. Instances via [[Time$ Time]].
  */
opaque type Time = Int

/** Factory, literals and accessors for [[Time]]. */
object Time:
  /** Why a time of day could not be built or read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals, each naming the constraint the input broke. */
  object Error:
    /** What building a time from its components can refuse. */
    sealed trait Components extends Error

    /** The text is not the ISO 8601 extended form `hh:mm` or `hh:mm:ss`. */
    case object Form extends Error("not the ISO 8601 extended time form")
    type Form = Form.type

    /** The hour lies outside 0 to 23, or is 24 other than at `24:00:00`. */
    case object Hour extends Error("hour outside 0 to 23, or 24 other than 24:00:00"), Components
    type Hour = Hour.type
    case object Minute extends Error("minute outside 0 to 59"), Components
    type Minute = Minute.type
    case object Second extends Error("second outside 0 to 59"), Components
    type Second = Second.type

    private[world] def of(fault: civil.Fault): Error = fault match
      case civil.Fault.Hour   => Hour
      case civil.Fault.Minute => Minute
      case civil.Fault.Second => Second
      case _                  => Form
  end Error

  /** The day's first moment. */
  val midnight: Time = 0

  /** The end of the day, `24:00:00` - the close a business day's window reaches. */
  val endOfDay: Time = 86400

  /** A compile-time-validated time literal from components; non-constant arguments are
    * directed to [[Time.of]].
    */
  inline def apply(inline hour: Int, inline minute: Int, inline second: Int): Time =
    ${ civil.timeLiteral('hour, 'minute, 'second) }

  inline def apply(inline hour: Int, inline minute: Int): Time = ${ civil.timeLiteral('hour, 'minute, '{ 0 }) }

  /** The same, from the ISO 8601 extended form (`06:00` or `06:00:00`). */
  inline def apply(inline value: String): Time = ${ civil.timeLiteral('value) }

  def of(hour: Int, minute: Int, second: Int): Either[Error.Components, Time] =
    civil.time(hour, minute, second).left.map {
      case civil.Fault.Hour   => Error.Hour
      case civil.Fault.Minute => Error.Minute
      case _                  => Error.Second
    }

  def of(hour: Int, minute: Int): Either[Error.Components, Time] = of(hour, minute, 0)

  def parse(value: String): Either[Error, Time] = civil.parseTime(value).left.map(Error.of)

  private[world] def fromSeconds(s: Int): Time = s

  extension (t: Time)
    def hour: Int = t / 3600
    def minute: Int = t / 60 % 60
    def second: Int = t % 60

    /** The ISO 8601 extended form at second precision, `14:30:05`. */
    def value: String = digits.padded(t.hour, 2) + ":" + digits.padded(t.minute, 2) + ":" + digits.padded(t.second, 2)
    private[world] def seconds: Int = t

  given equality: CanEqual[Time, Time] = CanEqual.derived

  /** The wire codec: `parse` and `value`. */
  given codec: ValueCodec.Aux[Time, Error] = ValueCodec(parse, Time.value(_))
  given ordering: Ordering[Time] = Ordering.Int.on(identity)
end Time

/** A civil date and time of day: the receipt-timestamp shape, still without zone. Instances
  * via [[DateTime$ DateTime]].
  */
opaque type DateTime = Long

/** Factory, literal and accessors for [[DateTime]]. */
object DateTime:
  /** Why a date-time could not be read or reached; a refusal of its date or its time part is
    * that part's own ([[Date.Error]], [[Time.Error]]).
    */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals of the date-time's own form and arithmetic. */
  object Error:
    /** The text is not a date and a time joined by one `T`. */
    case object Form extends Error("not a date and a time joined by T")
    type Form = Form.type

    /** A duration finer than the second, which a date-time does not carry: rounding it is
      * the caller's decision before this boundary.
      */
    case object Precision extends Error("a duration finer than the second")
    type Precision = Precision.type

  def apply(date: Date, time: Time): DateTime = civil.pack(date, time)

  /** A compile-time-validated literal from the ISO 8601 extended form; a non-constant is
    * directed to [[DateTime.parse]].
    */
  inline def apply(inline value: String): DateTime = ${ civil.dateTimeLiteral('value) }

  /** Parses the ISO 8601 extended form `2026-07-23T14:30:05` (seconds optional): a date and a
    * time, each read by its own reader, so a refusal names the part that broke.
    */
  def parse(value: String): Either[Error.Form | Date.Error | Time.Error, DateTime] =
    ascii.fields(value, 'T') match
      case d :: t :: Nil =>
        for
          date <- Date.parse(d): Either[Error.Form | Date.Error | Time.Error, Date]
          time <- Time.parse(t): Either[Error.Form | Date.Error | Time.Error, Time]
        yield civil.pack(date, time)
      case _ => Left(Error.Form)

  // Total re-entry from a packed value another door already validated (the literal's), and
  // the packed value itself for the macro that emits one.
  @scala.annotation.publicInBinary
  private[world] def fromPacked(value: Long): DateTime = value
  private[world] def packed(dt: DateTime): Long = dt

  extension (dt: DateTime)
    // floorDiv/floorMod: the day number is negative before 1970.
    def date: Date = Math.floorDiv(dt, 86401L).toInt
    def time: Time = Math.floorMod(dt, 86401L).toInt

    /** The ISO 8601 extended form, `2026-07-23T14:30:05`. */
    // Qualified calls: within this file every packed type is transparently Int, so bare
    // `.value` would resolve to this very extension and recurse.
    def value: String = s"${Date.value(dt.date)}T${Time.value(dt.time)}"

    /** The instant this civil date-time denotes read as UTC - total, since every calendar
      * moment has an epoch second; `instant.utc` is the inverse.
      */
    def utc: Instant = Instant.seconds(Date.days(dt.date).toLong * 86400L + Time.seconds(dt.time))
  end extension

  given equality: CanEqual[DateTime, DateTime] = CanEqual.derived

  /** The wire codec: `parse` and `value`. */
  given codec: ValueCodec.Aux[DateTime, DateTime.Error.Form | Date.Error | Time.Error] = ValueCodec(parse, DateTime.value(_))
  given ordering: Ordering[DateTime] = Ordering.Long.on(identity)
end DateTime

/** A day-count basis: what fraction of a year a date range represents, for interest over
  * a period - reducing-balance loan accrual, overdue-invoice interest, deposit interest.
  * The concept is open, as [[Calendar]] is: the 2006 ISDA Definitions section 4.16 alone
  * carries more fractions than any closed set should guess at, so world ships its
  * Actual/365 (Fixed), Actual/360, 30/360, 30E/360 and Actual/Actual (ISDA) as cited
  * instances, and a market's own convention is one more instance - a name and an exact
  * fraction, joining with its definitional citation. Instances via [[Basis$ Basis]].
  */
abstract class Basis(val name: String) derives CanEqual:
  /** The exact year fraction from `start` to `end` under this basis. */
  def fraction(start: Date, end: Date): Ratio

/** The shipped instances (2006 ISDA Definitions 4.16 carries the exact formulas). */
object Basis:
  object Actual365F extends Basis("Actual/365 (Fixed)"):
    def fraction(start: Date, end: Date): Ratio =
      Ratio.make(BigInt((end - start).value), BigInt(365))

  object Actual360 extends Basis("Actual/360"):
    def fraction(start: Date, end: Date): Ratio =
      Ratio.make(BigInt((end - start).value), BigInt(360))

  object Thirty360 extends Basis("30/360"):
    // Bond Basis (ISDA 4.16(f)): D1 capped at 30; D2 capped at 30 only when D1 > 29.
    def fraction(start: Date, end: Date): Ratio =
      val d1 = math.min(start.day, 30)
      val d2 = if end.day == 31 && d1 > 29 then 30 else end.day
      val days = 360 * (end.year - start.year) + 30 * (end.month.value - start.month.value) + (d2 - d1)
      Ratio.make(BigInt(days), BigInt(360))

  /** Eurobond Basis (ISDA 4.16(g)): both days capped at 30, whatever the other is. */
  object ThirtyE360 extends Basis("30E/360"):
    def fraction(start: Date, end: Date): Ratio =
      val d1 = math.min(start.day, 30)
      val d2 = math.min(end.day, 30)
      val days = 360 * (end.year - start.year) + 30 * (end.month.value - start.month.value) + (d2 - d1)
      Ratio.make(BigInt(days), BigInt(360))

  /** ISDA 4.16(b): each calendar year's portion of the period over that year's own length -
    * the leap-year days over 366 and the others over 365, summed exactly.
    */
  object ActualActual extends Basis("Actual/Actual (ISDA)"):
    def fraction(start: Date, end: Date): Ratio =
      if Ordering[Date].lt(end, start) then -fraction(end, start)
      else
        Iterator.range(start.year, end.year + 1).foldLeft(Ratio.make(BigInt(0), BigInt(1))) { (acc, y) =>
          val from = if y == start.year then start.days else civil.fromCivil(y, 1, 1)
          val to = if y == end.year then end.days else civil.fromCivil(y + 1, 1, 1)
          acc + Ratio.make(BigInt(to - from), BigInt(if civil.leap(y) then 366 else 365))
        }
end Basis

/** A calendar year and month, as monetary and territorial validity data records them. */
opaque type YearMonth = Int

/** Factory, literals and accessors for [[YearMonth]]. */
object YearMonth:
  /** Why a calendar month could not be built, read or reached. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals, each naming the constraint the input broke. */
  object Error:
    /** What building a calendar month from its components can refuse. */
    sealed trait Components extends Error

    /** The text is not the ISO 8601 calendar-month form `YYYY-MM`. */
    case object Form extends Error("not the ISO 8601 calendar-month form")
    type Form = Form.type

    /** The year lies outside 1 to 9999: given so, or reached so by arithmetic. */
    case object Year extends Error("year outside 1 to 9999"), Components
    type Year = Year.type
    case object Month extends Error("month outside 1 to 12"), Components
    type Month = Month.type
  end Error

  /** A compile-time-validated literal from components; non-constants are directed to
    * [[YearMonth.of]].
    */
  inline def apply(inline year: Int, inline month: Int): YearMonth = ${ civil.yearMonthLiteral('year, 'month) }

  /** The same, from the ISO 8601 calendar-month form `2026-07`. */
  inline def apply(inline value: String): YearMonth = ${ civil.yearMonthLiteral('value) }

  def of(year: Int, month: Int): Either[Error.Components, YearMonth] =
    civil.yearMonth(year, month).left.map {
      case civil.Fault.Year => Error.Year
      case _                => Error.Month
    }

  /** The typed-component overload: only the year can now fail. */
  def of(year: Int, month: Month): Either[Error.Year, YearMonth] =
    if year < 1 || year > 9999 then Left(Error.Year) else Right(year * 100 + month.value)

  def parse(value: String): Either[Error, YearMonth] =
    civil.parseYearMonth(value).left.map {
      case civil.Fault.Year  => Error.Year
      case civil.Fault.Month => Error.Month
      case _                 => Error.Form
    }

  private[world] def fromPacked(packed: Int): YearMonth = packed

  extension (ym: YearMonth)
    def year: Int = ym / 100
    def month: Month = Month.fromNumber(ym % 100)

    /** The ISO 8601 calendar-month form, `2026-07`. */
    def value: String = digits.padded(ym.year, 4) + "-" + digits.padded(ym.month.value, 2)

    /** The month's first day; total, since every [[YearMonth]] holds valid days. */
    def first: Date = Date.fromCivil(ym.year, ym.month.value, 1)

    /** The month's last day. */
    def last: Date = Date.fromCivil(ym.year, ym.month.value, ym.length)

    /** Days in the month. */
    def length: Int = Date.length(ym.year, ym.month.value)

    /** Month arithmetic - exact, so it carries the symbol; a result outside years 1 to
      * 9999 is a typed failure.
      */
    @scala.annotation.targetName("plusMonths")
    def +(n: Months): Either[Error.Year, YearMonth] =
      val months = ym.year.toLong * 12 + (ym.month.value - 1) + n.value
      val y = Math.floorDiv(months, 12L)
      val m = Math.floorMod(months, 12L).toInt + 1
      if y < 1 || y > 9999 then Left(Error.Year) else Right(y.toInt * 100 + m)

    @scala.annotation.targetName("minusMonths")
    def -(n: Months): Either[Error.Year, YearMonth] = (-n).fold(_ => Left(Error.Year), m => YearMonth.+(ym)(m))

    /** Signed whole months from `other` to this month. */
    @scala.annotation.targetName("minusYearMonth")
    def -(other: YearMonth): Months =
      Months((ym.year - other.year) * 12 + (ym.month.value - other.month.value))
  end extension

  given equality: CanEqual[YearMonth, YearMonth] = CanEqual.derived

  /** The wire codec: `parse` and `value`. */
  given codec: ValueCodec.Aux[YearMonth, Error] = ValueCodec(parse, YearMonth.value(_))
  given ordering: Ordering[YearMonth] = Ordering.Int.on(identity)
end YearMonth

/** The operational day of a business whose day does not end at midnight: a hotel's day
  * closes at night audit, a bar's at last orders, a shift crosses midnight - so a figure
  * posted at 01:30 belongs to yesterday's trading day. The cutover is a civil time of
  * day, and the day a moment belongs to is arithmetic on the civil value; the premises'
  * [[Zone]] anchors civil time to instants, and the night-audit event and
  * its policy are the application's. A cutover at midnight is the civil day itself.
  * Instances via [[Trading$ Trading]].
  */
final case class Trading private (cutover: Time) derives CanEqual

/** Construction and the day arithmetic for [[Trading]]. */
object Trading:
  /** A trading day closing at the cutover; total, every time of day is a valid cutover. */
  def apply(cutover: Time): Trading = new Trading(cutover)

  extension (t: Trading)
    /** The trading day a civil moment belongs to: its calendar date when the time is at or
      * after the cutover, the previous date before it - the calendar's own refusal at its
      * floor.
      */
    def day(at: DateTime): Either[Date.Error.Year, Date] =
      if Ordering[Time].gteq(at.time, t.cutover) then Right(at.date) else at.date - Days(1)

    /** When the trading day opens: the cutover on its own calendar date. */
    def opens(day: Date): DateTime = DateTime(day, t.cutover)

    /** The trading day as a window of civil time - from its opening to the next day's,
      * half-open, so consecutive trading days tile the timeline; the calendar's refusal at
      * its ceiling.
      */
    def window(day: Date): Either[Date.Error.Year, Window[DateTime]] =
      (day + Days(1)).map(next => Window.make(t.opens(day), t.opens(next)))

    /** The trading day an instant belongs to at the premises' zone. */
    def day(at: Instant, zone: Zone): Either[Date.Error.Year, Date] =
      zone.civil(at).flatMap(t.day)

    /** The trading day's extent on the timeline at the premises' zone - the civil window
      * carried across the zone's own derivation, so a cutover that falls in a skipped hour
      * opens at the transition.
      */
    def window(day: Date, zone: Zone): Either[Date.Error.Year | Zone.Error.Skipped, Window[Instant]] =
      t.window(day).flatMap[Date.Error.Year | Zone.Error.Skipped, Window[Instant]](zone.window)

    /** The latest trading day the premises has reached by the instant, at its zone. An hour the
      * zone repeats across the cutover does not take a reached day back, though each act in that
      * hour is dated by `day` at its own civil moment.
      */
    def reached(at: Instant, zone: Zone): Either[Date.Error.Year, Date] =
      // The latest civil time the zone's clock has shown by the instant: its reading now, or the
      // reading just before a change that set it back. A change further back than the widest span
      // between two offsets the rules admit cannot have left a later reading - and a clock set
      // back by a whole day has been recorded (America/Sitka, 1867).
      val s = at.seconds
      val latest = zone.rules
        .changes(s - (Zone.Rules.most - Zone.Rules.least).toLong, s)
        .foldLeft(s + zone.rules.offsetAt(s))((shown, c) => Math.max(shown, c - 1 + zone.rules.offsetAt(c - 1)))
      zone.civil(at).flatMap(_ => Instant.seconds(latest).utc).flatMap(t.day)
  end extension
end Trading
