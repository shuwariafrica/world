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
// `read` takes a lent view (`Slice[Read]^`) and keeps no reference to it once it returns. Capture
// checking refuses a field typed to hold the view; it does not see one kept in a Java container or an
// effect value, and the reader keeps it in neither.
import scala.language.experimental.captureChecking
import scala.quoted.*

import world.Zone.Rules
import world.Zone.Tail

import boilerplate.Bytes
import boilerplate.Read
import boilerplate.Slice
import boilerplate.Write

// The TZif and POSIX TZ readers live beside the literal macros, so a literal is read while compiling by
// the same code that reads at run time.
@publicInBinary
private[world] object zoneinfo:
  private def array[A: scala.reflect.ClassTag](a: IArray[A]): Array[A] = Array.tabulate(a.length)(a(_))

  // A TZif file (RFC 9636, versions 1 to 4) read by index from its size and its unsigned octets, each
  // index checked against the size before it is read: the 64-bit block and footer of a version 2+
  // file, the 32-bit block of a version 1 file. A literal is read while compiling, where Scala
  // Native's Slice cannot be built, so the walk takes its octets from whichever source the caller
  // holds: the array base64 decodes to, or a view read in place.
  private inline def walk(inline size: Int, inline octet: Int => Int): Either[Zone.Error.File, Rules] =
    val n = size
    def be32(at: Int): Int = (octet(at) << 24) | (octet(at + 1) << 16) | (octet(at + 2) << 8) | octet(at + 3)
    def be64(at: Int): Long = (be32(at).toLong << 32) | (be32(at + 4).toLong & 0xffffffffL)
    def magic(at: Int): Boolean = octet(at) == 'T' && octet(at + 1) == 'Z' && octet(at + 2) == 'i' && octet(at + 3) == 'f'
    // The header at `at`: the magic, the version, fifteen reserved octets and six counts, in the wire's
    // order - isutcnt, isstdcnt, leapcnt, timecnt, typecnt, charcnt (RFC 9636 s3.1).
    def count(at: Int, k: Int): Int = be32(at + 20 + 4 * k)
    def sound(at: Int): Boolean =
      count(at, 0) >= 0 && count(at, 1) >= 0 && count(at, 2) >= 0 && count(at, 3) >= 0 && count(at, 4) >= 1 && count(at, 5) >= 0
    // The length of the data block after the header at `at`, for times `width` octets wide.
    def blockSize(at: Int, width: Int): Long =
      count(at, 3).toLong * (width + 1) + count(at, 4) * 6L + count(at, 5) + count(at, 2).toLong * (width + 4) + count(at, 1)
        + count(at, 0)
    // The block after the header at `at`: its changes are held to the bound and its length to what is left
    // before it is read; each change must name a type the block defines, each offset lie in the range TZif
    // admits, and the changes run in order. The daylight flags, abbreviations and leap, standard and UT
    // records are not read.
    def block(header: Int, width: Int): Either[Zone.Error.File, (IArray[Int], IArray[Long], IArray[Byte])] =
      val at = header + 44
      val time = count(header, 3)
      val types = count(header, 4)
      if time > Rules.changes then Left(Zone.Error.Changes(time))
      else if blockSize(header, width) > n - at then Left(Zone.Error.Truncated)
      else
        val indicesAt = at + time * width
        val typesAt = indicesAt + time
        val times = IArray.tabulate(time)(k => if width == 8 then be64(at + k * 8) else be32(at + k * 4).toLong)
        val indices = IArray.tabulate(time)(k => octet(indicesAt + k).toByte)
        val offsets = IArray.tabulate(types)(k => be32(typesAt + k * 6))
        if indices.exists(i => (i & 0xff) >= types) then Left(Zone.Error.Types)
        else if offsets.exists(o => o < Rules.least || o > Rules.most) then Left(Zone.Error.Offset)
        else
          Iterator.range(1, time).find(i => times(i) <= times(i - 1)) match
            case Some(k) => Left(Zone.Error.Order(k))
            case None    => Right((offsets, times, indices))
      end if
    end block
    // A newline, the TZ string, a newline; an empty string is no tail. Each byte reads as the character of its
    // value, so a byte outside ASCII is a character the TZ grammar admits nowhere, and the footer is refused.
    def footer(at: Int): Either[Zone.Error.File, Option[Tail]] =
      if at >= n || octet(at) != '\n' then Left(Zone.Error.Newline)
      else
        Iterator.range(at + 1, n).find(k => octet(k) == '\n') match
          case None        => Left(Zone.Error.Newline)
          case Some(close) =>
            if close == at + 1 then Right(None)
            else tail(String(Array.tabulate[Char](close - at - 1)(k => octet(at + 1 + k).toChar))).map(Some(_)).toRight(Zone.Error.Footer)
    // The footer governs from the last transition (RFC 9636); a footer with no saving that differs from the
    // last transition's offset contradicts it and is refused.
    def consistent(offsets: IArray[Int], times: IArray[Long], indices: IArray[Byte], tail: Option[Tail]): Either[Zone.Error.File, Rules] =
      (times.lastOption, tail) match
        case (Some(_), Some(Tail(standard, None))) if standard.minutes * 60 != offsets(indices(times.length - 1) & 0xff) =>
          Left(Zone.Error.Tail)
        case _ => Right(Rules.make(offsets, times, indices, tail, times.lastOption.getOrElse(Long.MinValue)))
    if n < 44 || !magic(0) then Left(Zone.Error.Magic)
    else
      val version = octet(4)
      if version != 0 && version != '2' && version != '3' && version != '4' then Left(Zone.Error.Version)
      else if !sound(0) then Left(Zone.Error.Counts)
      else if version == 0 then block(0, 4).map((offsets, times, indices) => Rules.make(offsets, times, indices, None, Long.MinValue))
      else if 44 + blockSize(0, 4) + 44 > n then Left(Zone.Error.Header)
      else
        val second = 44 + blockSize(0, 4).toInt
        if !magic(second) then Left(Zone.Error.Header)
        else if !sound(second) then Left(Zone.Error.Counts)
        else
          block(second, 8).flatMap { (offsets, times, indices) =>
            footer(second + 44 + blockSize(second, 8).toInt).flatMap(consistent(offsets, times, indices, _))
          }
      end if
    end if
  end walk

  // A TZif file from a lent view, read in place.
  def read(bytes: Slice[Read]^): Either[Zone.Error.File, Rules] = walk(bytes.length, i => bytes(i) & 0xff)

  // A TZif file from the bytes a wire form decodes to: the path a literal reads while compiling.
  def decoded(bytes: Array[Byte]): Either[Zone.Error.File, Rules] = walk(bytes.length, i => bytes(i) & 0xff)

  // "TZif" read as a big-endian Int.
  private val signature = 0x545a6966

  // RFC 9636 version 2, written at its size in place: a minimal 32-bit block (the first offset
  // alone), the 64-bit block with one empty abbreviation, and the tail as the footer. Where the tail
  // governs from later than the last change, zic's own marker is written: a transition at that
  // instant to the offset already in force. The bound on changes keeps the size within an array.
  // A new Bytes starts zeroed, so the reserved octets, the empty counts and flags, and the
  // abbreviation's NUL are left unwritten.
  def write(r: Rules): Bytes =
    val n = r.transitions.length
    val marker = r.tail.isDefined && r.from > (if n > 0 then r.transitions(n - 1) else Long.MinValue)
    val count = if marker then n + 1 else n
    val types = r.offsets.length
    val text = r.tail.fold("")(render)
    val second = 44 + 7
    val timesAt = second + 44
    val indicesAt = timesAt + count * 8
    val typesAt = indicesAt + count
    val footerAt = typesAt + types * 6 + 1
    Bytes.fill(footerAt + text.length + 2) { out =>
      header(out, 0, 0, 1)
      out.writeBE[Int](44, r.offsets(0))
      header(out, second, count, types)
      Iterator.range(0, n).foreach { i =>
        out.writeBE[Long](timesAt + i * 8, r.transitions(i))
        out(indicesAt + i) = r.indices(i)
      }
      if marker then
        out.writeBE[Long](timesAt + n * 8, r.from)
        out(indicesAt + n) = if n > 0 then r.indices(n - 1) else 0.toByte
      Iterator.range(0, types).foreach(i => out.writeBE[Int](typesAt + i * 6, r.offsets(i)))
      out(footerAt) = '\n'.toByte
      Iterator.range(0, text.length).foreach(i => out(footerAt + 1 + i) = text.charAt(i).toByte)
      out(footerAt + 1 + text.length) = '\n'.toByte
    }
  end write

  // A version 2 header at `at`, with no UT, standard or leap records and one abbreviation.
  private def header(out: Slice[Write]^, at: Int, timecnt: Int, typecnt: Int): Unit =
    out.writeBE[Int](at, signature)
    out(at + 4) = '2'.toByte
    out.writeBE[Int](at + 32, timecnt)
    out.writeBE[Int](at + 36, typecnt)
    out.writeBE[Int](at + 40, 1)

  // The POSIX TZ string (RFC 9636's footer): each reader takes the string and a position and
  // answers the value and the position after it.

  // A quoted name holds three or more ASCII letters, digits, `+` and `-` (POSIX.1-2024 XBD 8.3).
  private def name(s: String, i: Int): Option[Int] =
    if i < s.length && s(i) == '<' then
      val close = s.indexOf('>', i)
      Option.when(close - i - 1 >= 3 && Iterator.range(i + 1, close).forall(k => quotable(s(k))))(close + 1)
    else
      val end = Iterator.range(i, s.length).find(k => !ascii.letter(s(k))).getOrElse(s.length)
      Option.when(end - i >= 3)(end)

  private def quotable(c: Char): Boolean = ascii.letter(c) || ascii.digit(c) || c == '+' || c == '-'

  private def digits(s: String, i: Int, max: Int): Option[(Int, Int)] =
    val limit = math.min(s.length, i + max)
    val end = Iterator.range(i, limit).find(k => !ascii.digit(s(k))).getOrElse(limit)
    Option.when(end > i)((s.substring(i, end).toInt, end))

  private def part(s: String, i: Int): Option[(Int, Int)] =
    if i < s.length && s(i) == ':' then digits(s, i + 1, 2).filter(_._1 <= 59) else Some((0, i))

  // `[+-]h[h[h]][:mm[:ss]]` as signed seconds.
  private def hms(s: String, i: Int, maxHours: Int): Option[(Int, Int)] =
    val (sign, j) = if i < s.length && (s(i) == '+' || s(i) == '-') then (if s(i) == '-' then -1 else 1, i + 1) else (1, i)
    for
      hours <- digits(s, j, 3).filter(_._1 <= maxHours)
      minutes <- part(s, hours._2)
      seconds <- part(s, minutes._2)
    yield (sign * (hours._1 * 3600 + minutes._1 * 60 + seconds._1), seconds._2)

  // A POSIX offset is written west of UTC; world's is east, in whole minutes within RFC 3339.
  private def offset(west: Int): Option[Offset] =
    Option.when(west % 60 == 0)(-west / 60).flatMap(m => Offset.of(m).toOption)

  private def expect(s: String, i: Int, c: Char): Option[Int] = Option.when(i < s.length && s(i) == c)(i + 1)

  private def switch(s: String, i: Int): Option[(Tail.Switch, Int)] =
    for
      j <- expect(s, i, 'M')
      month <- digits(s, j, 2).filter(m => m._1 >= 1 && m._1 <= 12)
      k <- expect(s, month._2, '.')
      week <- digits(s, k, 1).filter(w => w._1 >= 1 && w._1 <= 5)
      l <- expect(s, week._2, '.')
      day <- digits(s, l, 1).filter(_._1 <= 6)
      time <- if day._2 < s.length && s(day._2) == '/' then hms(s, day._2 + 1, 167) else Some((7200, day._2))
    yield (Tail.Switch.make
             (Month.fromNumber(month._1), Tail.Switch.Occurrence.fromOrdinal(week._1 - 1), Weekday.fromOrdinal((day._1 + 6) % 7), time._1),
           time._2)

  def tail(value: String): Option[Tail] =
    for
      afterName <- name(value, 0)
      std <- hms(value, afterName, 24)
      standard <- offset(std._1)
      result <-
        if std._2 == value.length then Some(Tail(standard))
        else
          for
            afterDst <- name(value, std._2)
            dst <- if afterDst < value.length && value(afterDst) != ',' then hms(value, afterDst, 24) else Some((std._1 - 3600, afterDst))
            saving <- offset(dst._1)
            i <- expect(value, dst._2, ',')
            starts <- switch(value, i)
            j <- expect(value, starts._2, ',')
            ends <- switch(value, j)
            if ends._2 == value.length
          yield Tail(standard, Some(Tail.Saving(saving, starts._1, ends._1)))
    yield result

  private def clock(seconds: Int, sign: String): String =
    val a = Math.abs(seconds)
    val (h, m, s) = (a / 3600, a % 3600 / 60, a % 60)
    if s != 0 then s"$sign$h:" + world.digits.padded(m, 2) + ":" + world.digits.padded(s, 2)
    else if m != 0 then s"$sign$h:" + world.digits.padded(m, 2)
    else s"$sign$h"

  private def quoted(o: Offset): String =
    val minutes = Offset.minutes(o)
    val sign = if minutes < 0 then "-" else "+"
    val a = Math.abs(minutes)
    if a % 60 != 0 then "<" + sign + world.digits.padded(a / 60, 2) + world.digits.padded(a % 60, 2) + ">"
    else "<" + sign + world.digits.padded(a / 60, 2) + ">"

  private def posix(o: Offset): String =
    val west = -Offset.minutes(o) * 60
    clock(west, if west < 0 then "-" else "")

  def render(t: Tail): String =
    val std = quoted(t.standard) + posix(t.standard)
    t.saving match
      case None    => std
      case Some(v) =>
        def sw(s: Tail.Switch): String =
          val time = if s.seconds == 7200 then "" else "/" + clock(s.seconds, if s.seconds < 0 then "-" else "")
          s"M${s.month.value}.${s.week.ordinal + 1}.${(s.weekday.ordinal + 1) % 7}$time"
        val dst =
          if Offset.minutes(v.offset) == Offset.minutes(t.standard) + 60 then quoted(v.offset)
          else quoted(v.offset) + posix(v.offset)
        s"$std$dst,${sw(v.starts)},${sw(v.ends)}"
  end render

  // Compile-time validation of a rules literal: the wire form is decoded and read here, and
  // the emitted value is the decoded rules - arrays and the tail as constructor calls.
  def literal(value: Expr[String])(using Quotes): Expr[Rules] =
    import quotes.reflect.report
    value.value match
      case Some(raw) =>
        Rules.parse(raw) match
          case Right(r)  => emit(r)
          case Left(bad) => report.errorAndAbort(s"invalid zone rules: ${bad.getMessage}")
      case None =>
        report.errorAndAbort("Zone.Rules literals must be constant; use Zone.Rules.parse for runtime input")

  // A tail as constructor calls, from the decoded value.
  private def emitTail(t: Tail)(using Quotes): Expr[Tail] =
    def offset(o: Offset): Expr[Offset] = '{ Offset.make(${ Expr(Offset.minutes(o)) }) }
    def switch(s: Tail.Switch): Expr[Tail.Switch] =
      '{
        Tail.Switch.make
          (
            Month.fromOrdinal(${ Expr(s.month.ordinal) }),
            Tail.Switch.Occurrence.fromOrdinal(${ Expr(s.week.ordinal) }),
            Weekday.fromOrdinal(${ Expr(s.weekday.ordinal) }),
            ${ Expr(s.seconds) }
          )
      }
    t.saving match
      case None    => '{ Tail(${ offset(t.standard) }, None) }
      case Some(v) =>
        '{ Tail(${ offset(t.standard) }, Some(Tail.Saving(${ offset(v.offset) }, ${ switch(v.starts) }, ${ switch(v.ends) }))) }
  end emitTail

  // Compile-time validation of a tail literal: the POSIX TZ string read here, the tail emitted.
  def tailLiteral(value: Expr[String])(using Quotes): Expr[Tail] =
    import quotes.reflect.report
    value.value match
      case Some(raw) =>
        Tail.parse(raw) match
          case Right(t)  => emitTail(t)
          case Left(bad) => report.errorAndAbort(s"invalid zone tail: ${bad.getMessage}")
      case None => report.errorAndAbort("Zone.Tail literals must be constant; use Zone.Tail.parse for runtime input")

  private def emit(r: Rules)(using Quotes): Expr[Rules] =
    val tail: Expr[Option[Tail]] = r.tail match
      case None    => '{ None }
      case Some(t) => '{ Some(${ emitTail(t) }) }
    val offsets = Expr(array(r.offsets))
    val transitions = Expr(array(r.transitions))
    val indices = Expr(array(r.indices))
    val from = Expr(r.from)
    '{ Rules.make(IArray.unsafeFromArray($offsets), IArray.unsafeFromArray($transitions), IArray.unsafeFromArray($indices), $tail, $from) }
end zoneinfo
