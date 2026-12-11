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

import scala.annotation.publicInBinary
import scala.annotation.targetName
// `Rules.tzif` takes a lent view (`Slice[Read]^`) and hands it to `zoneinfo.read`, which reads it in place
// and keeps no reference to it.
import scala.language.experimental.captureChecking

import boilerplate.Bytes
import boilerplate.Read
import boilerplate.Slice
import boilerplate.TypedError
import boilerplate.ValueCodec

/** A time zone: the rules by which civil time at a place has been set against the timeline,
  * named by its IANA identifier. The rules are a value ([[Zone.Rules]]), so one engine serves
  * every source of them: a TZif file read from the system, rules a consumer writes or corrects,
  * a literal compiled into the program. Equality is structural: two values naming one zone with
  * different rules are different facts. Instances via [[Zone$ Zone]].
  */
final case class Zone(id: String, rules: Zone.Rules) derives CanEqual

/** The readings between the timeline and civil time in a zone, the rule value and its
  * TZif and tail-rule readers, for [[Zone]].
  */
object Zone:
  /** Why a zone could not be resolved, read, or have its rules built: one root over the
    * zone, its [[Rules]] and its [[Tail]], each door naming the refusals it can give.
    */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** What building rules from recorded facts ([[Rules.of]]) can refuse. */
    sealed trait Facts extends Error

    /** What reading a TZif file or its wire form ([[Rules.tzif]], [[Rules.parse]]) can
      * refuse.
      */
    sealed trait File extends Error

    /** No zone with the identifier in a register of zones. No door of world's resolves a zone by
      * identifier; the arm is the refusal for a consumer's own lookup.
      */
    case object Unknown extends Error("no zone with this identifier")
    type Unknown = Unknown.type

    /** The offset in force is one RFC 3339 cannot write - a local mean time's seconds, or a
      * displacement of a day or more - so no [[Stamp]] can carry the reading; the seconds
      * east of UTC in force are the payload.
      */
    final case class Unwritable(offset: Int) extends Error("an offset RFC 3339 cannot write")

    /** The civil window lies wholly inside a gap the clocks skipped: no instant reads it. */
    case object Skipped extends Error("the civil window lies wholly in a skipped gap")
    type Skipped = Skipped.type

    /** The bytes do not begin with the TZif magic (RFC 9636 s3.1). */
    case object Magic extends Error("not a TZif file"), File
    type Magic = Magic.type

    /** A TZif version this reader does not admit (0, 2, 3 and 4 are read). */
    case object Version extends Error("a TZif version this reader does not admit"), File
    type Version = Version.type

    /** A header count that is negative, or a header with no local time type. */
    case object Counts extends Error("a header count that is negative or names no local time type"), File
    type Counts = Counts.type

    /** A version 2+ file without its second header where the first block's counts place it. */
    case object Header extends Error("no second header where the first block ends"), File
    type Header = Header.type

    /** The file ends before the data its header counts. */
    case object Truncated extends Error("the file ends before the data its header counts"), File
    type Truncated = Truncated.type

    /** A transition names a local time type the file does not define. */
    case object Types extends Error("a transition names an undefined local time type"), File
    type Types = Types.type

    /** The footer is not enclosed in newlines. */
    case object Newline extends Error("a footer not enclosed in newlines"), File
    type Newline = Newline.type

    /** The wire form is not padded base64 (RFC 4648 s4) in its one canonical encoding. */
    case object Base64 extends Error("a wire form that is not base64"), File
    type Base64 = Base64.type

    /** The change at `index` is not later than the one before it. */
    final case class Order(index: Int) extends Error("transitions out of order"), Facts, File

    /** A recorded offset lies outside -89999 to 93599 seconds, the range TZif admits. */
    case object Offset extends Error("an offset outside the range TZif admits"), Facts, File
    type Offset = Offset.type

    /** More distinct offsets than a TZif type index can name; `count` is how many. */
    final case class Offsets(count: Int) extends Error("more distinct offsets than TZif can index"), Facts

    /** More recorded changes than the 65,536 a zone may hold; `count` is how many. tzdata's largest
      * zone records a few hundred, and the bound keeps a written TZif file, and the work of reading
      * one, small.
      */
    final case class Changes(count: Int) extends Error("more changes than any zone records"), Facts, File

    /** A tail rule outside the POSIX grammar this reader admits: the `Jn` and `n` day forms
      * `zic` never emits, a saving with no rule, an offset RFC 3339 cannot write, or anything
      * else outside the grammar - from a TZif footer or from [[Tail.parse]].
      */
    case object Footer extends Error("a tail rule outside the POSIX grammar"), File
    type Footer = Footer.type

    /** A tail with no saving that contradicts the last recorded change. */
    case object Tail extends Error("the tail contradicts the last change"), Facts, File
    type Tail = Tail.type

    /** A yearly switch the week form cannot express: a time a week or more from the day's
      * midnight, or a day the month never has.
      */
    case object Switch extends Error("a switch the week form cannot express")
    type Switch = Switch.type
  end Error

  /** What a civil date-time denotes in a zone: exactly one moment; two when the clocks were
    * set back over it; or none when they were set forward over it. Every reading here is a
    * true one - `z.at(s.instant) == s` - so a skipped time's two readings are the civil time
    * taken at the offset after the gap (an instant before the transition) and at the offset
    * before it (an instant after), each read as the zone reads it: for London's skipped 01:30
    * on 29 March 2026, `00:30Z` and `02:30+01:00`, an hour apart for an hour's gap. The two
    * readings of a repeated time share their civil part and differ in offset. The caller
    * chooses; the library never does silently.
    */
  enum Local derives CanEqual:
    case Unique(stamp: Stamp)
    case Ambiguous(earlier: Stamp, later: Stamp)
    case Skipped(earlier: Stamp, later: Stamp)

  object Local:
    extension (l: Local)
      /** The one reading, where there is exactly one. */
      def unique: Option[Stamp] = l match
        case Unique(s) => Some(s)
        case _         => None

  /** The rules of a zone in the shape RFC 9636's TZif carries them: the offsets the clocks
    * have been set to, the instants at which they changed, and the standing rule that
    * continues them - governing from the last recorded transition, as the RFC reads a footer,
    * so a rule whose phase differs in the year of the last change takes over only where the
    * source says (`zic` marks that instant with a final transition to the offset already in
    * force). Before the first change the first offset holds (local mean time, in the IANA
    * database); with no changes at all, the tail. Offsets are seconds east of UTC, because
    * local mean times were; a reading whose offset RFC 3339 cannot write is refused at the
    * door that would write it. Only what a reading needs is carried: a change that leaves the
    * offset where it was is a change only as that marker, and a tail that merely continues
    * the last offset is not kept, so one record through any door is one value. Instances via
    * [[Rules$ Rules]].
    */
  final case class Rules private[world] (private[world] val offsets: IArray[Int],
                                         private[world] val transitions: IArray[Long],
                                         private[world] val indices: IArray[Byte],
                                         tail: Option[Tail],
                                         private[world] val from: Long)
      derives CanEqual:
    override def equals(other: Any): Boolean = other match
      case r: Rules =>
        offsets.sameElements(r.offsets) && transitions.sameElements(r.transitions)
        && indices.sameElements(r.indices) && tail == r.tail && from == r.from
      case _ => false
    override def hashCode: Int = (offsets.toSeq, transitions.toSeq, indices.toSeq, tail, from).hashCode
  end Rules

  /** Construction from facts, from TZif bytes, and the wire pair for [[Rules]]. */
  object Rules:
    @publicInBinary private[world] val least = -89999
    @publicInBinary private[world] val most = 93599
    @publicInBinary private[world] val changes = 65536

    // Total construction from arrays already validated - the literal macro's target and the
    // reader's. The record is made canonical here: changes that leave the offset where it was
    // are dropped (the instant the tail governs from, `from`, keeps the last one's meaning),
    // the offsets table is rebuilt in order of first use, and a tail that merely continues
    // the last offset is dropped.
    @publicInBinary private[world] def make
        (offsets: IArray[Int], transitions: IArray[Long], indices: IArray[Byte], tail: Option[Tail], from: Long): Rules =
      val initial = offsets(0)
      val kept = Iterator
        .range(0, transitions.length)
        .foldLeft((Vector.empty[(Long, Int)], initial)) { case ((acc, current), k) =>
          val off = offsets(indices(k).toInt & 0xff)
          if off == current then (acc, current) else (acc :+ (transitions(k), off), off)
        }
        ._1
      val table = (initial +: kept.map(_._2)).distinct
      val last = kept.lastOption.fold(initial)(_._2)
      val standing = tail.filterNot(t => t.saving.isEmpty && t.standard.minutes * 60 == last)
      val governs = standing.fold(Long.MinValue)(_ => math.max(kept.lastOption.fold(Long.MinValue)(_._1), from))
      new Rules(IArray.from(table), IArray.from(kept.map(_._1)), IArray.from(kept.map(k => table.indexOf(k._2).toByte)), standing, governs)
    end make

    /** Rules that never change: one offset - a fixed-offset zone. */
    def fixed(offset: world.Offset): Rules =
      make(IArray(offset.minutes * 60), IArray.empty, IArray.empty, None, Long.MinValue)

    /** Rules from their facts, as a consumer writes a corrected or private zone: the offset in
      * force before the first change, the changes in order, and the standing rule that governs
      * from the last of them where one exists. A tail with no saving that differs from the last
      * change contradicts it and is refused; with no changes, a tail governs every instant.
      */
    def of(initial: world.Offset, transitions: Vector[(Instant, world.Offset)], tail: Option[Tail]): Either[Zone.Error.Facts, Rules] =
      // The count is refused before any walk over the changes, as at the overload in seconds.
      if transitions.length > changes then Left(Zone.Error.Changes(transitions.length))
      else facts(initial.minutes * 60, transitions.map((at, o) => (at, o.minutes * 60)), tail)

    /** The same with the recorded offsets in seconds east of UTC, as TZif and the JDK carry a
      * local mean time; each within the range TZif admits.
      */
    @targetName("ofSeconds")
    def of(initial: Int, transitions: Vector[(Instant, Int)], tail: Option[Tail]): Either[Zone.Error.Facts, Rules] =
      // The count is refused before any walk over the changes.
      if transitions.length > changes then Left(Zone.Error.Changes(transitions.length)) else facts(initial, transitions, tail)

    private def facts(initial: Int, transitions: Vector[(Instant, Int)], tail: Option[Tail]): Either[Zone.Error.Facts, Rules] =
      val disorder = Iterator.range(1, transitions.length).find { k =>
        Instant.seconds(transitions(k)._1) <= Instant.seconds(transitions(k - 1)._1)
      }
      val table = (initial +: transitions.map(_._2)).distinct
      val contradiction = (transitions.lastOption, tail) match
        case (Some((_, offset)), Some(Tail(standard, None))) => standard.minutes * 60 != offset
        case _                                               => false
      if table.exists(o => o < least || o > most) then Left(Zone.Error.Offset)
      else
        disorder match
          case Some(k) => Left(Zone.Error.Order(k))
          case None    =>
            if table.size > 256 then Left(Zone.Error.Offsets(table.size))
            else if contradiction then Left(Zone.Error.Tail)
            else
              Right
                (
                  make
                    (
                      IArray.from(table),
                      IArray.from(transitions.map(t => Instant.seconds(t._1))),
                      IArray.from(transitions.map(t => table.indexOf(t._2).toByte)),
                      tail,
                      transitions.lastOption.fold(Long.MinValue)(t => Instant.seconds(t._1))
                    ))
      end if
    end facts

    /** A compile-time-validated rules literal from the wire form (a TZif file in base64): a
      * blob that is not a TZif file this reader admits fails the build, and the emitted value
      * is the decoded rules.
      */
    inline def apply(inline value: String): Rules = ${ zoneinfo.literal('value) }

    /** Rules read from a TZif file (RFC 9636, versions 1 to 4): the 64-bit block and the
      * footer of a version 2+ file, the 32-bit block of a version 1 file; leap-second records
      * are skipped.
      */
    def tzif(bytes: Slice[Read]^): Either[Zone.Error.File, Rules] = zoneinfo.read(bytes)

    /** Rules from their wire form, a TZif file in padded base64: any file [[Rules.tzif]] reads,
      * and the version 2 file with one empty abbreviation that `value` writes.
      */
    def parse(value: String): Either[Zone.Error.File, Rules] =
      boilerplate.codec.Base64.decode(value) match
        case Right(bytes) => zoneinfo.decoded(bytes)
        case Left(_)      => Left(Zone.Error.Base64)

    /** The wire codec: `parse` and `value`, for a configuration value that carries a zone's rules. */
    given codec: ValueCodec.Aux[Rules, Zone.Error.File] = ValueCodec(parse, Rules.value(_))

    extension (r: Rules)
      /** The TZif encoding of these rules, version 2. */
      def tzif: Bytes = zoneinfo.write(r)

      /** The wire form - the argument that reconstructs the rules through `parse`. */
      def value: String = boilerplate.codec.Base64.encode(r.tzif.toSlice)

      /** The offset in force at the instant, in seconds east of UTC. */
      def seconds(i: Instant): Int = r.offsetAt(Instant.seconds(i))

      // The offset in force, in seconds: the hot path of every zoned reading, so no value
      // is built - a bisection over the change instants, or the tail's arithmetic.
      private[world] def offsetAt(i: Long): Int =
        val idx = r.index(i)
        if idx < 0 then r.tail.fold(r.offsets(0))(_.offsetAt(i)) else r.offsets(idx)

      // The offsets index in force at `i`, or -1 where the tail governs.
      private[world] def index(i: Long): Int =
        val n = r.transitions.length
        if r.tail.isDefined && i >= r.from then -1
        else if n == 0 then 0
        else
          // The count of change instants at or before `i`, by bisection.
          // scalafix:off DisableSyntax.var, DisableSyntax.while
          var lo = 0
          var hi = n
          while lo < hi do
            val mid = (lo + hi) >>> 1
            if r.transitions(mid) <= i then lo = mid + 1 else hi = mid
          // scalafix:on DisableSyntax.var, DisableSyntax.while
          if lo == 0 then 0 else r.indices(lo - 1).toInt & 0xff
        end if
      end index

      // Every instant in (lo, hi] at which the offset changes: the recorded changes in the
      // range and the tail's switches for the years the range touches.
      private[world] def changes(lo: Long, hi: Long): Vector[Long] =
        // The recorded changes from the first after `lo`, found by bisection: every zoned reading
        // asks this, so it walks the transitions as `index` does, building only its answer.
        // scalafix:off DisableSyntax.var, DisableSyntax.while
        var first = 0
        var last = r.transitions.length
        while first < last do
          val mid = (first + last) >>> 1
          if r.transitions(mid) <= lo then first = mid + 1 else last = mid
        val recorded = Vector.newBuilder[Long]
        while first < r.transitions.length && r.transitions(first) <= hi do
          recorded += r.transitions(first)
          first += 1
        // scalafix:on DisableSyntax.var, DisableSyntax.while
        val fromTail = r.tail match
          case Some(t) if hi >= r.from => t.switches(lo, hi).filter(_ >= r.from)
          case _                       => Vector.empty
        (recorded.result() ++ fromTail).distinct.sorted
      end changes
    end extension

  end Rules

  /** The standing rule that continues a zone's clocks after its last recorded change: the
    * standard offset and, where the zone keeps daylight saving, the saving's offset with the
    * two yearly switches - what the footer of a TZif file carries as a POSIX TZ string, and
    * what a consumer writes when correcting a zone. Every value renders and reads back through
    * [[Tail.parse]]. Instances via [[Tail$ Tail]].
    */
  final case class Tail(standard: Offset, saving: Option[Tail.Saving]) derives CanEqual

  /** The switch vocabulary, the POSIX TZ string pair, and the arithmetic for [[Tail]]. */
  object Tail:
    /** The saving's offset and the two switches into and out of it, each at a wall-clock
      * time on the offset then in force.
      */
    final case class Saving(offset: Offset, starts: Switch, ends: Switch) derives CanEqual

    /** A yearly switch: the `weekday` of the given week of `month`, at `seconds` past that
      * day's midnight on the clock then in force - which may run before the day or past it by
      * up to a week less a second, as the database's own rules do (`-3600` is the previous
      * day's 23:00, `93600` the next day's 02:00). Instances via [[Switch$ Switch]].
      */
    final case class Switch private (month: Month, week: Switch.Occurrence, weekday: Weekday, seconds: Int) derives CanEqual

    /** Construction of [[Switch]]: at a time of day, at any time the POSIX form admits, or on
      * the weekday on or after a day of the month.
      */
    object Switch:
      /** Which occurrence of the weekday in the month: the first four, or the last. */
      enum Occurrence derives CanEqual:
        case First, Second, Third, Fourth, Last

      // POSIX writes hours from -167 to 167.
      private val reach = 168 * 3600

      @publicInBinary private[world] def make(month: Month, week: Occurrence, weekday: Weekday, seconds: Int): Switch =
        new Switch(month, week, weekday, seconds)

      /** A switch at a civil time of day. */
      @targetName("atTime")
      def apply(month: Month, week: Occurrence, weekday: Weekday, at: Time): Switch =
        new Switch(month, week, weekday, Time.seconds(at))

      /** A switch at `seconds` past the day's midnight, within the week either side POSIX
        * admits.
        */
      def of(month: Month, week: Occurrence, weekday: Weekday, seconds: Int): Either[Zone.Error.Switch, Switch] =
        if seconds <= -reach || seconds >= reach then Left(Zone.Error.Switch)
        else Right(new Switch(month, week, weekday, seconds))

      /** The switch on the first `weekday` on or after `day` of `month`, at `seconds` past
        * that day's midnight - the form the database's own rules and the JDK's take (`Sun>=2`,
        * `Fri>=23`, `lastSun` compiled to `Sun>=25`), in the week form as `zic` writes it: the
        * last such weekday where `day` is the month's length less six; the week-aligned weekday
        * before it with the time carried forward by whole days otherwise (`Fri>=23` at 02:00 is
        * the fourth Thursday at 26:00; Egypt's `Fri>=26` the last Thursday at 24:00), which also
        * spills into the next month exactly as the source does. A day the month never has
        * (February's 29th and beyond, the 31st of a 30-day month) is refused.
        */
      def onOrAfter(month: Month, day: Int, weekday: Weekday, seconds: Int): Either[Zone.Error.Switch, Switch] =
        val length = world.civil.length(2025, month.value)
        def shifted(week: Occurrence, by: Int): Either[Zone.Error.Switch, Switch] =
          of(month, week, Weekday.fromOrdinal((weekday.ordinal - by + 7) % 7), seconds + by * 86400)
        if day < 1 || day > length then Left(Zone.Error.Switch)
        else if day <= 22 then
          val by = (day - 1) % 7
          shifted(Occurrence.fromOrdinal((day - 1 - by) / 7), by)
        else if length >= 30 && day >= length - 6 then shifted(Occurrence.Last, day - (length - 6))
        else shifted(Occurrence.Fourth, day - 22)
    end Switch

    /** A tail with no daylight saving. */
    def apply(standard: Offset): Tail = Tail(standard, None)

    /** A literal of the POSIX TZ string, validated while compiling (`Zone.Tail("EAT-3")`); text
      * known only at run time goes to [[parse]].
      */
    inline def apply(inline value: String): Tail = ${ zoneinfo.tailLiteral('value) }

    /** Parses a POSIX TZ string as RFC 9636's footer carries it - `std offset[dst[offset]
      * [,start[/time],end[/time]]]`, names alphabetic or `<...>`-quoted, offsets west-positive
      * as POSIX writes them and within RFC 3339's range, switches in the `Mm.w.d` form.
      */
    def parse(value: String): Either[Zone.Error.Footer, Tail] =
      zoneinfo.tail(value).toRight(Zone.Error.Footer)

    /** The wire codec: `parse` and `value` - the POSIX `TZ` an environment variable carries. */
    given codec: ValueCodec.Aux[Tail, Zone.Error.Footer] = ValueCodec(parse, Tail.value(_))

    extension (t: Tail)
      /** The POSIX TZ string with numeric `<...>` names - what `parse` reads back. */
      def value: String = zoneinfo.render(t)

      private[world] def offsetAt(i: Long): Int =
        t.saving match
          case Some(v) if t.inSaving(v, i) => v.offset.minutes * 60
          case _                           => t.standard.minutes * 60

      // Whether daylight saving is in force at `i`: the year is read on the standard clock,
      // and a saving that runs across the new year (the southern hemisphere; Ireland's
      // negative saving) is the complement of the standard stretch inside it.
      private def inSaving(v: Saving, i: Long): Boolean =
        val standard = t.standard.minutes * 60
        val year = world.civil.civilOf(Math.floorDiv(i + standard, 86400L).toInt)._1
        val starts = v.starts.instant(year, standard)
        val ends = v.ends.instant(year, v.offset.minutes * 60)
        if starts < ends then i >= starts && i < ends else !(i >= ends && i < starts)

      // The switch instants in (lo, hi] - the tail's changes, for resolution.
      private[world] def switches(lo: Long, hi: Long): Vector[Long] =
        t.saving match
          case None    => Vector.empty
          case Some(v) =>
            val standard = t.standard.minutes * 60
            val y0 = world.civil.civilOf(Math.floorDiv(lo + standard, 86400L).toInt)._1
            val y1 = world.civil.civilOf(Math.floorDiv(hi + standard, 86400L).toInt)._1
            // On every resolution, so a while loop over the years the window touches: each year's start
            // and end, in that order, where it falls inside the window.
            val within = Vector.newBuilder[Long]
            // scalafix:off DisableSyntax.var, DisableSyntax.while
            var y = y0 - 1
            while y <= y1 + 1 do
              val start = v.starts.instant(y, standard)
              val end = v.ends.instant(y, v.offset.minutes * 60)
              if start > lo && start <= hi then within += start
              if end > lo && end <= hi then within += end
              y += 1
            // scalafix:on DisableSyntax.var, DisableSyntax.while
            within.result()
    end extension

    extension (s: Switch)
      // The instant of this switch in `year`, the wall time read on the offset `before`.
      private[world] def instant(year: Int, before: Int): Long =
        val length = world.civil.length(year, s.month.value)
        val first = world.civil.fromCivil(year, s.month.value, 1)
        val ahead = (s.weekday.ordinal - Math.floorMod(first + 3, 7) + 7) % 7
        val day =
          if s.week == Switch.Occurrence.Last then
            val candidate = 1 + ahead + 28
            if candidate > length then candidate - 7 else candidate
          else 1 + ahead + 7 * s.week.ordinal
        (first + day - 1).toLong * 86400L + s.seconds - before
    end extension
  end Tail

  /** The one zone with no rules. */
  val utc: Zone = Zone("UTC", Rules.fixed(Offset.utc))

  // The timeline range that can have a civil reading at all (0001-01-01T00:00:00Z to
  // 9999-12-31T23:59:59Z), widened by the largest offset TZif admits.
  private val floor: Long = -62135596800L - 93600L
  private val ceiling: Long = 253402300799L + 93600L

  extension (z: Zone)
    /** The instant read in the zone: the civil date-time and the offset in force, as one
      * [[Stamp]] - the reading shape `Instant.at(offset)` gives, so it renders, travels and
      * returns to the timeline (`stamp.instant`) like any other. The calendar's own refusal
      * outside years 1 to 9999; the zone's where the offset in force is one RFC 3339 cannot
      * write.
      */
    def at(i: Instant): Either[Date.Error.Year | Zone.Error.Unwritable, Stamp] =
      val s = Instant.seconds(i)
      if s < floor || s > ceiling then Left(Date.Error.Year)
      else
        val offset = z.rules.offsetAt(s)
        if offset % 60 != 0 || offset <= -86400 || offset >= 86400 then Left(Zone.Error.Unwritable(offset))
        else i.at(Offset.make(offset / 60))

    /** The moment read in the zone, its nanoseconds carried. */
    def at(m: Moment): Either[Date.Error.Year | Zone.Error.Unwritable, Stamp] =
      z.at(m.instant).map(s => Stamp.make(s.civil, m.nano, s.offset))

    /** The civil date-time the instant reads as in the zone, under any offset - a local
      * mean time included, since no RFC 3339 form is written; only the calendar refuses.
      */
    def civil(i: Instant): Either[Date.Error.Year, DateTime] =
      val s = Instant.seconds(i)
      if s < floor || s > ceiling then Left(Date.Error.Year)
      else Instant.seconds(s + z.rules.offsetAt(s)).utc

    /** The civil day the instant falls on in the zone - the operator's calendar day a
      * posting belongs to.
      */
    def date(i: Instant): Either[Date.Error.Year, Date] = z.civil(i).map(_.date)

    /** The instant(s) a civil date-time denotes in the zone: the daylight-saving question
      * answered as a value, never a policy default; refused only where a reading it would
      * write cannot be written.
      */
    def resolve(dt: DateTime): Either[Date.Error.Year | Zone.Error.Unwritable, Local] =
      val utc = Instant.seconds(DateTime.utc(dt))
      z.analyse(utc) match
        case (Vector(one), _)                    => z.at(Instant.seconds(one)).map(Local.Unique(_))
        case (readings, _) if readings.size >= 2 =>
          // More than two readings would need the clocks set back twice within a day, which
          // the database has never recorded; the earliest and latest are reported.
          for
            earlier <- z.at(Instant.seconds(readings.head))
            later <- z.at(Instant.seconds(readings.last))
          yield Local.Ambiguous(earlier, later)
        case (_, gap) =>
          val t = gap.getOrElse(utc)
          for
            earlier <- z.at(Instant.seconds(utc - z.rules.offsetAt(t)))
            later <- z.at(Instant.seconds(utc - z.rules.offsetAt(t - 1)))
          yield Local.Skipped(earlier, later)
      end match
    end resolve

    /** The first instant at which the zone's clock reads `dt` or later: the unique reading;
      * the earlier of a repeated one; the transition itself where `dt` was skipped, since the
      * clock passes it there without showing it. Monotone in `dt`, which is what lets a civil
      * bound become a timeline bound without a policy; total, since it writes no reading.
      */
    def first(dt: DateTime): Instant = Instant.seconds(z.reach(Instant.seconds(DateTime.utc(dt))))

    /** The civil day's extent on the timeline, half-open: from the first instant reading the
      * day to the first reading the next, so consecutive days tile the timeline and a day with
      * a skipped or repeated midnight begins where its date first shows. Refused where the
      * whole day was skipped (Samoa, 30 December 2011).
      */
    def window(day: Date): Either[Zone.Error.Skipped, Window[Instant]] = z.window(Interval(day))

    /** The civil interval's extent on the timeline, half-open, by the same derivation. */
    def window(interval: Interval): Either[Zone.Error.Skipped, Window[Instant]] =
      val start = Instant.seconds(DateTime.utc(DateTime(interval.start, Time.midnight)))
      val end = Instant.seconds(DateTime.utc(DateTime(interval.end, Time.midnight))) + 86400L
      z.bounded(start, end)

    /** A civil window's extent on the timeline: each bound the first instant reaching it.
      * Refused where the whole window fell in a gap.
      */
    def window(civil: Window[DateTime]): Either[Zone.Error.Skipped, Window[Instant]] =
      z.bounded(Instant.seconds(DateTime.utc(civil.start)), Instant.seconds(DateTime.utc(civil.end)))

    private def bounded(start: Long, end: Long): Either[Zone.Error.Skipped, Window[Instant]] =
      val a = z.reach(start)
      val b = z.reach(end)
      if a < b then Right(Window.make(Instant.seconds(a), Instant.seconds(b))) else Left(Zone.Error.Skipped)

    // The first instant reaching the civil time `utc` (its epoch seconds read as UTC).
    private def reach(utc: Long): Long =
      z.analyse(utc) match
        case (readings, _) if readings.nonEmpty => readings.head
        case (_, gap)                           => gap.getOrElse(utc)

    // The readings of a civil time, as instants, and the change whose gap holds it where it
    // has none: the candidate offsets are those in force within a day either side of the
    // civil time read as UTC, each yielding an instant that reads the civil time exactly
    // when the offset in force there is the one assumed.
    private def analyse(utc: Long): (Vector[Long], Option[Long]) =
      val changes = z.rules.changes(utc - 93600L, utc + 93600L)
      val offsets = (z.rules.offsetAt(utc - 93600L) +: changes.map(z.rules.offsetAt)).distinct
      val readings = offsets.map(o => utc - o).filter(i => z.rules.offsetAt(i) == utc - i).distinct.sorted
      val gap = changes.find { t =>
        val before = z.rules.offsetAt(t - 1)
        val after = z.rules.offsetAt(t)
        after > before && utc >= t + before && utc < t + after
      }
      (readings, gap)
  end extension
end Zone
