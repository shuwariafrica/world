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

import boilerplate.TypedError
import boilerplate.ValueCodec

/** A point on the UTC timeline, denominated in epoch seconds - the duration algebra's own
  * base and the civil vocabulary's own precision, with the calendar's range far inside the
  * count. The meeting type between consumer clocks and world's civil model: sub-second
  * clock readings are ingestion forms converted at named constructors, never the
  * representation - a platform clock's unit is not a civil fact. Arithmetic against
  * durations lives with the quantity algebra, as it does for [[DateTime]]. Instances via
  * [[Instant$ Instant]].
  */
opaque type Instant = Long

/** Construction, ingestion forms, and accessors for [[Instant]]. */
object Instant:
  /** Why an instant could not be reached. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals of instant arithmetic. */
  object Error:
    /** A duration finer than the second, which an instant does not carry: rounding it is the
      * caller's decision before this boundary.
      */
    case object Precision extends Error("a duration finer than the second")
    type Precision = Precision.type

    /** The result lies beyond the epoch-second count's range. */
    case object Range extends Error("beyond the epoch-second range")
    type Range = Range.type

  /** The instant an epoch-second count denotes - the canonical form. */
  def seconds(value: Long): Instant = value

  /** Ingestion from a millisecond clock (kernel clocks, `Date.now`): floors toward
    * negative infinity to the containing second, correct on both sides of the epoch; the
    * sub-second remainder is the clock's resolution, not civil information.
    */
  def millis(value: Long): Instant = Math.floorDiv(value, 1000L)

  extension (i: Instant)
    /** The epoch-second count - the argument that reconstructs the instant. */
    @scala.annotation.targetName("secondsOf")
    def seconds: Long = i

    /** The epoch-millisecond form, for handing back to platform clocks. */
    @scala.annotation.targetName("millisOf")
    def millis: Long = i * 1000L

    /** The civil date-time this instant denotes in UTC - the one zone with no rules, and the
      * conversion every wire date header and certificate validity needs without zone
      * machinery. Outside the calendar's years 1 to 9999 it is the calendar's own refusal.
      * Zone-aware readings are [[Zone]]'s; `dateTime.utc` is the inverse.
      */
    def utc: Either[Date.Error.Year, DateTime] =
      Date
        .days(Math.floorDiv(i, 86400L))
        .map(d => DateTime(d, Time.fromSeconds(Math.floorMod(i, 86400L).toInt)))

    /** The instant written at a fixed offset - the RFC 3339 date-time a wire carries;
      * `stamp.instant` is the inverse.
      */
    def at(offset: Offset): Either[Date.Error.Year, Stamp] =
      Instant.seconds(i + Offset.minutes(offset) * 60L).utc.map(civil => Stamp.make(civil, 0, offset))
  end extension

  given equality: CanEqual[Instant, Instant] = CanEqual.derived
  given ordering: Ordering[Instant] = Ordering.Long.on(identity)
end Instant

/** A point on the UTC timeline at nanosecond resolution - the machine timestamp: file
  * times, audit rows, metering events, trace spans, interaction timings. The same timeline
  * as [[Instant]], which is the document-and-seam resolution: every Instant widens into a
  * Moment without loss, and a Moment narrows to its containing Instant only through the
  * explicit [[Moment.instant]] floor - never implicitly. Two fields, because no single
  * 64-bit count carries both the calendar's range and nanoseconds (a nanosecond Long
  * spans 1678 to 2262); the seconds-and-nanos pair is the minimal exact representation.
  * The wire form is the seconds count with an RFC 3339 fraction, trailing zeros trimmed
  * and no point at zero - a whole-second Moment reads exactly as its Instant. Instances
  * via [[Moment$ Moment]].
  */
final case class Moment private (seconds: Long, nano: Int) derives CanEqual

/** Construction, the ingestion forms, and the wire pair for [[Moment]]. */
object Moment:
  /** Why a moment could not be read or reached. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals of the wire form and of moment arithmetic. */
  object Error:
    /** The text is not an optional minus, ASCII digits, and at most nine fractional digits
      * after a point.
      */
    case object Form extends Error("not a seconds count with an RFC 3339 fraction")
    type Form = Form.type

    /** A duration finer than the nanosecond: rounding it is the caller's decision. */
    case object Precision extends Error("a duration finer than the nanosecond")
    type Precision = Precision.type

    /** The seconds count, or a count in a finer unit, lies beyond the 64-bit range. */
    case object Range extends Error("beyond the 64-bit range")
    type Range = Range.type
  end Error

  private val nanosPerSecond = 1000000000L

  /** From a seconds count and a nanosecond-of-second, normalised: a nano outside [0, 1e9)
    * carries into the seconds, so `Moment.of(5, -1)` is the last nanosecond of second 4. The
    * carry can leave the seconds range at its edges, which is the refusal.
    */
  def of(seconds: Long, nano: Int): Either[Error.Range, Moment] =
    val carry = Math.floorDiv(nano, 1000000000).toLong
    val s = seconds + carry
    // Overflow iff the sum's sign differs from both operands' (Hacker's Delight 2-13).
    if ((seconds ^ s) & (carry ^ s)) < 0 then Left(Error.Range)
    else Right(new Moment(s, Math.floorMod(nano, 1000000000)))

  // Normalised parts from a computation whose range the caller has already checked, and the
  // literal's emitted call (binary-public for it).
  @scala.annotation.publicInBinary
  private[world] def make(seconds: Long, nano: Int): Moment = new Moment(seconds, nano)

  /** The lossless widening of an instant. */
  def apply(instant: Instant): Moment = new Moment(instant.seconds, 0)

  /** A literal of the wire form, validated while compiling (`Moment("1700000000.5")`); text
    * known only at run time goes to [[parse]].
    */
  inline def apply(inline value: String): Moment = ${ civil.momentLiteral('value) }

  /** Ingestion from an epoch-nanosecond reading (trace and span clocks). */
  def nanos(value: Long): Moment =
    new Moment(Math.floorDiv(value, nanosPerSecond), Math.floorMod(value, nanosPerSecond).toInt)

  /** Ingestion from an epoch-microsecond reading (interaction timers, database clocks). */
  def micros(value: Long): Moment =
    new Moment(Math.floorDiv(value, 1000000L), (Math.floorMod(value, 1000000L) * 1000L).toInt)

  /** Ingestion from an epoch-millisecond reading (platform clocks). */
  def millis(value: Long): Moment =
    new Moment(Math.floorDiv(value, 1000L), (Math.floorMod(value, 1000L) * 1000000L).toInt)

  /** Parses the wire form: an optional minus, ASCII digits, and at most nine fractional
    * digits after a point - the RFC 3339 `time-secfrac` shape; exponents, signs other than
    * a leading minus, and any non-ASCII digit are refused.
    */
  def parse(raw: String): Either[Error.Form | Error.Range, Moment] =
    val negative = raw.startsWith("-")
    val body = if negative then raw.drop(1) else raw
    val dot = body.indexOf('.')
    val (whole, fraction) = if dot < 0 then (body, "") else (body.substring(0, dot), body.substring(dot + 1))
    // A seconds count wider than nineteen digits cannot be a Long, and a wire parser never
    // sizes its work from the input's length.
    if !ascii.digits(whole) || whole.length > 19
      || (dot >= 0 && (fraction.isEmpty || fraction.length > 9 || !ascii.digits(fraction)))
    then Left(Error.Form)
    else
      val part = fraction.padTo(9, '0').foldLeft(0)((n, ch) => n * 10 + (ch - '0'))
      downward(whole, 0, 0L) match
        case Some(down) if !negative && down != Long.MinValue => Right(new Moment(-down, part))
        case Some(down) if negative && part == 0              => Right(new Moment(down, 0))
        // A negative count with a fraction lies in the second below it, the fraction counted up
        // from there: -0.5 is second -1 and 500000000 nanos.
        case Some(down) if negative && down != Long.MinValue => Right(new Moment(down - 1, (nanosPerSecond - part).toInt))
        case _                                               => Left(Error.Range)
    end if
  end parse

  // The digit run read below zero, where the Long range reaches 9223372036854775808, the one count
  // only a minus admits; None past it.
  @scala.annotation.tailrec
  private def downward(run: String, i: Int, n: Long): Option[Long] =
    if i == run.length then Some(n)
    else
      val d = run.charAt(i) - '0'
      if n < Long.MinValue / 10 || n * 10 < Long.MinValue + d then None
      else downward(run, i + 1, n * 10 - d)

  extension (m: Moment)
    /** The containing instant - the explicit narrowing, flooring the sub-second part. */
    def instant: Instant = Instant.seconds(m.seconds)

    /** The epoch-nanosecond count, where the Long range admits it (1678 to 2262). */
    @scala.annotation.targetName("nanosOf")
    def nanos: Either[Error.Range, Long] = within(m.seconds, nanosPerSecond, m.nano)

    /** The epoch-microsecond count, flooring, where the Long range admits it. */
    @scala.annotation.targetName("microsOf")
    def micros: Either[Error.Range, Long] = within(m.seconds, 1000000L, m.nano / 1000)

    /** The epoch-millisecond count, flooring, where the Long range admits it (beyond about 292
      * million years from 1970 it does not).
      */
    @scala.annotation.targetName("millisOf")
    def millis: Either[Error.Range, Long] = within(m.seconds, 1000L, m.nano / 1000000)

    /** The wire form - the argument that reconstructs the moment through `parse`. */
    def value: String =
      if m.nano == 0 then java.lang.Long.toString(m.seconds)
      else
        // A negative moment's fraction counts down from the second above it: second -2 and
        // 500000000 nanos is -1.5.
        val below = m.seconds < 0
        val whole = if below then -(m.seconds + 1) else m.seconds
        val fraction = digits.padded(if below then (nanosPerSecond - m.nano).toInt else m.nano, 9)
        (if below then "-" else "") + java.lang.Long.toString(whole) + "." + fraction.substring(0, fraction.lastIndexWhere(_ != '0') + 1)

    /** The moment written at a fixed offset, its nanoseconds carried - the RFC 3339
      * date-time with its fraction; `stamp.moment` is the inverse.
      */
    def at(offset: Offset): Either[Date.Error.Year, Stamp] =
      Instant.at(m.instant)(offset).map(s => Stamp.make(s.civil, m.nano, offset))
  end extension

  // The count is checked against the Long range before it is formed, so the multiply, which wraps
  // on the way at the lowest second, lands on the exact count.
  private def within(seconds: Long, unit: Long, part: Long): Either[Error.Range, Long] =
    val top = Long.MaxValue / unit
    val bottom = Math.floorDiv(Long.MinValue, unit)
    if seconds > top || seconds < bottom
      || (seconds == top && part > Long.MaxValue % unit)
      || (seconds == bottom && part < Math.floorMod(Long.MinValue, unit))
    then Left(Error.Range)
    else Right(seconds * unit + part)

  given ordering: Ordering[Moment] = Ordering.by(m => (m.seconds, m.nano))

  /** The wire codec: `parse` and `value`. */
  given codec: ValueCodec.Aux[Moment, Moment.Error.Form | Moment.Error.Range] = ValueCodec(parse, Moment.value(_))
  given classified: Classified[Moment] = Classified(Classification.None)
end Moment

/** A fixed offset from UTC - the `+03:00` a wire timestamp carries, and the one fact a
  * zone-free reading of it needs: RFC 3339's `time-numoffset` (hours 00 to 23, minutes
  * 00 to 59, signed), with `Z` as zero. An offset is not a zone: it carries no rules and
  * no name, only the displacement a moment was written at. Instances via
  * [[Offset$ Offset]].
  */
opaque type Offset = Int

/** Construction and the wire pair for [[Offset]]. */
object Offset:
  /** Why an offset could not be built or read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals, each naming the constraint the input broke. */
  object Error:
    /** What reading an offset's text can refuse. */
    sealed trait Text extends Error

    /** The text is not `Z`, or a sign, two digits, a colon and two digits. */
    case object Form extends Error("not Z or a signed HH:MM"), Text
    type Form = Form.type

    /** The written hours exceed 23. */
    case object Hour extends Error("offset hours above 23"), Text
    type Hour = Hour.type

    /** The written minutes exceed 59. */
    case object Minute extends Error("offset minutes above 59"), Text
    type Minute = Minute.type

    /** The displacement reaches a day or more, which RFC 3339 cannot write. */
    case object Range extends Error("an offset of a day or more")
    type Range = Range.type
  end Error

  /** Zero displacement - written `Z`. */
  val utc: Offset = 0

  // In-package construction from minutes a caller has already proven in range (zone
  // rules, the literal).
  @scala.annotation.publicInBinary
  private[world] def make(minutes: Int): Offset = minutes

  /** A compile-time-validated offset literal from the RFC 3339 form (`+03:00`, `Z`); a
    * non-constant is directed to [[Offset.parse]].
    */
  inline def apply(inline value: String): Offset = ${ civil.offsetLiteral('value) }

  /** An offset from signed minutes east of UTC, within RFC 3339's day-bounded range. */
  def of(minutes: Int): Either[Error.Range, Offset] =
    if minutes > -1440 && minutes < 1440 then Right(minutes) else Left(Error.Range)

  /** Parses `Z` (either case), or `+HH:MM`/`-HH:MM` with ASCII digits; `-00:00` - RFC
    * 3339's "offset unknown" spelling - reads as zero, the only fact it carries for a
    * timeline reading.
    */
  def parse(raw: String): Either[Error.Text, Offset] =
    if raw == "Z" || raw == "z" then Right(0)
    else if raw.length == 6 && (raw(0) == '+' || raw(0) == '-') && raw(3) == ':'
      && ascii.digits(raw.substring(1, 3)) && ascii.digits(raw.substring(4))
    then
      val hours = ascii.int(raw.substring(1, 3)).getOrElse(-1)
      val minutes = ascii.int(raw.substring(4)).getOrElse(-1)
      // Within these bounds the displacement is under a day, so no range refusal follows.
      if hours > 23 then Left(Error.Hour)
      else if minutes > 59 then Left(Error.Minute)
      else Right((if raw(0) == '-' then -1 else 1) * (hours * 60 + minutes))
    else Left(Error.Form)

  extension (o: Offset)
    /** Signed minutes east of UTC - the argument that reconstructs the offset. */
    def minutes: Int = o

    /** The wire form: `Z` at zero, else the signed `HH:MM`. */
    def value: String =
      if o == 0 then "Z"
      else
        val sign = if o < 0 then "-" else "+"
        val abs = Math.abs(o)
        sign + digits.padded(abs / 60, 2) + ":" + digits.padded(abs % 60, 2)

  given equality: CanEqual[Offset, Offset] = CanEqual.derived

  /** The wire codec: `parse` and `value`. */
  given codec: ValueCodec.Aux[Offset, Offset.Error.Text] = ValueCodec(parse, Offset.value(_))
  given ordering: Ordering[Offset] = Ordering.Int.on(identity)
end Offset

/** An RFC 3339 date-time as written: the civil date-time, its nanosecond-of-second, and
  * the offset it was written at - the interchange form of every API, log line, database
  * timestamp, and trace export, carried whole so the writer's offset is never lost on the
  * way to the timeline. `instant` and `moment` read it onto the timeline; `Instant.at` and
  * `Moment.at` write it back at an offset. The civil part never reads 24:00 (the form
  * normalises through the timeline), and second 60 is the calendar's refusal - world's
  * civil time carries no leap second. `stated` is false only for RFC 3339's `-00:00` (section
  * 4.3): the civil time is UTC and the writer's local offset is unknown, which differs from `Z`,
  * UTC as the preferred reference - so the stamp reads and writes back as written, and a reader
  * presenting local time knows there is none. Instances via [[Stamp$ Stamp]].
  */
final case class Stamp private (civil: DateTime, nano: Int, offset: Offset, stated: Boolean) derives CanEqual

/** Construction, the RFC 3339 wire pair, and the timeline readings for [[Stamp]]. */
object Stamp:
  /** Why a stamp could not be built or read; a refusal of its date, time or offset part is
    * that part's own.
    */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals of the stamp's own form. */
  object Error:
    /** The text is not a full date, `T`, `HH:MM:SS`, an optional fraction of one to nine
      * ASCII digits, and an offset.
      */
    case object Form extends Error("not the RFC 3339 date-time form")
    type Form = Form.type

    /** The nanosecond-of-second lies outside 0 to 999999999. */
    case object Nano extends Error("nanosecond outside 0 to 999999999")
    type Nano = Nano.type

  // In-package construction for values proven normalised (the timeline readings, the
  // literal).
  @scala.annotation.publicInBinary
  private[world] def make(civil: DateTime, nano: Int, offset: Offset): Stamp =
    Stamp(civil, nano, offset, true)

  // The same, keeping whether the offset was stated (the parse and the literal).
  @scala.annotation.publicInBinary
  private[world] def make(civil: DateTime, nano: Int, offset: Offset, stated: Boolean): Stamp =
    Stamp(civil, nano, offset, stated)

  /** A compile-time-validated stamp literal from the RFC 3339 form; a non-constant is
    * directed to [[Stamp.parse]].
    */
  inline def apply(inline value: String): Stamp = ${ civil.stampLiteral('value) }

  /** A stamp at whole seconds; normalised through the timeline, so a 24:00 civil time
    * becomes the next day's midnight.
    */
  def of(civil: DateTime, offset: Offset): Either[Date.Error.Year, Stamp] =
    Instant.at(Instant.seconds(Instant.seconds(DateTime.utc(civil)) - Offset.minutes(offset) * 60L))(offset)

  /** A stamp with its nanosecond-of-second (0 to 999999999), normalised through the
    * timeline.
    */
  def of(civil: DateTime, nano: Int, offset: Offset): Either[Error.Nano | Date.Error.Year, Stamp] =
    if nano < 0 || nano > 999999999 then Left(Error.Nano)
    else of(civil, offset).map(s => make(s.civil, nano, offset))

  /** Parses RFC 3339 `date-time`: the full date, `T` (either case), `HH:MM:SS`, an
    * optional fraction of one to nine ASCII digits, and the offset - `-00:00` read as UTC with
    * the local offset unstated.
    */
  def parse(raw: String): Either[Error.Form | Date.Error | Time.Error | Offset.Error.Text, Stamp] =
    if raw.length < 20 || (raw(10) != 'T' && raw(10) != 't') then Left(Error.Form)
    else
      val datePart = raw.substring(0, 10)
      val rest = raw.substring(11)
      val offsetAt =
        if rest.endsWith("Z") || rest.endsWith("z") then rest.length - 1
        else Math.max(rest.lastIndexOf('+'), rest.lastIndexOf('-'))
      if offsetAt < 8 then Left(Error.Form)
      else
        val timePart = rest.substring(0, offsetAt)
        val offsetPart = rest.substring(offsetAt)
        val dot = timePart.indexOf('.')
        val hms = if dot < 0 then timePart else timePart.substring(0, dot)
        val fraction = if dot < 0 then "" else timePart.substring(dot + 1)
        val shaped = hms.length == 8 && hms(2) == ':' && hms(5) == ':'
          && (dot < 0 || (fraction.nonEmpty && fraction.length <= 9 && ascii.digits(fraction)))
        if !shaped then Left(Error.Form)
        else
          // The fraction is at most nine ASCII digits, so the nanosecond is in range and the
          // only refusal left from `of` is the year the offset carries the date into.
          val nano = if fraction.isEmpty then 0 else fraction.padTo(9, '0').toInt
          // Each part's refusal joins the declared union as it is: under -Wall the compiler
          // would otherwise report the union it infers for each step.
          type Refusal = Error.Form | Date.Error | Time.Error | Offset.Error.Text
          for
            d <- Date.parse(datePart): Either[Refusal, Date]
            t <- Time.parse(hms): Either[Refusal, Time]
            o <- Offset.parse(offsetPart): Either[Refusal, Offset]
            s <- of(DateTime(d, t), o): Either[Refusal, Stamp]
          yield make(s.civil, nano, o, offsetPart != "-00:00")
        end if
      end if

  extension (s: Stamp)
    /** The instant the stamp denotes, at whole seconds (the fraction floors). */
    def instant: Instant =
      Instant.seconds(Instant.seconds(DateTime.utc(s.civil)) - Offset.minutes(s.offset) * 60L)

    /** The exact moment the stamp denotes. */
    def moment: Moment = Moment.make(Instant.seconds(s.instant), s.nano)

    /** The RFC 3339 form - the argument that reconstructs the stamp through `parse`: the
      * fraction trimmed of trailing zeros and omitted at zero, the offset as written, an
      * unstated one as `-00:00`.
      */
    def value: String =
      val fraction =
        if s.nano == 0 then ""
        else "." + digits.padded(s.nano, 9).reverse.dropWhile(_ == '0').reverse
      s"${DateTime.value(s.civil)}$fraction${if s.stated then Offset.value(s.offset) else "-00:00"}"
  end extension

  given ordering: Ordering[Stamp] = Ordering.by(s => (Instant.seconds(s.instant), s.nano))

  /** The wire codec: `parse` and `value`. */
  given codec: ValueCodec.Aux[Stamp, Stamp.Error.Form | Date.Error | Time.Error | Offset.Error.Text] = ValueCodec(parse, Stamp.value(_))
  given classified: Classified[Stamp] = Classified(Classification.None)
end Stamp
