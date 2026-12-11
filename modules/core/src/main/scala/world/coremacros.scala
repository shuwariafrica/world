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

import scala.quoted.*

// Shared verifiers live beside the macros: the literal path and the runtime path run the
// same arithmetic, and this file depends on nothing the package compiles later.
@scala.annotation.publicInBinary
private[world] object civil:
  // Why civil components or a civil wire form were refused: each door maps a fault onto its
  // own concept's refusal, and the literal macros report it as the compile error.
  enum Fault(val text: String) derives CanEqual:
    case Form extends Fault("not the ISO 8601 extended form")
    case Year extends Fault("year outside 1 to 9999")
    case Month extends Fault("month outside 1 to 12")
    case Day extends Fault("no such day in the month")
    case Hour extends Fault("hour outside 0 to 23, or 24 other than 24:00:00")
    case Minute extends Fault("minute outside 0 to 59")
    case Second extends Fault("second outside 0 to 59")

  def leap(year: Int): Boolean = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0

  def length(year: Int, month: Int): Int = month match
    case 2              => if leap(year) then 29 else 28
    case 4 | 6 | 9 | 11 => 30
    case _              => 31

  // The epoch-day number of validated Gregorian components (days since 1970-01-01,
  // negative before): the calendar-neutral day the components label. Total; callers
  // validate first.
  def fromCivil(year: Int, month: Int, day: Int): Int =
    val y = if month <= 2 then year - 1 else year
    val era = Math.floorDiv(y, 400)
    val yoe = y - era * 400
    val doy = (153 * (if month > 2 then month - 3 else month + 9) + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    era * 146097 + doe - 719468

  // The Gregorian label of an epoch day (civil-from-days). Total within the range the
  // validated constructors admit.
  def civilOf(days: Int): (Int, Int, Int) =
    val z = days + 719468
    val era = Math.floorDiv(z, 146097)
    val doe = z - era * 146097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val day = doy - (153 * mp + 2) / 5 + 1
    val month = if mp < 10 then mp + 3 else mp - 9
    (if month <= 2 then y + 1 else y, month, day)

  // The epoch-day of the civil components, or the reason they are not a date. Shared
  // verbatim by `Date.of` and the literal macro: the emitted value is the day, the
  // calendar-neutral representation; the components are its Gregorian labelling.
  def date(year: Int, month: Int, day: Int): Either[Fault, Int] =
    if year < 1 || year > 9999 then Left(Fault.Year)
    else if month < 1 || month > 12 then Left(Fault.Month)
    else if day < 1 || day > length(year, month) then Left(Fault.Day)
    else Right(fromCivil(year, month, day))

  // The ISO 8601 extended calendar form only - the one reader of the wire grammar, shared
  // by `Date.parse` and the string-literal macro; ASCII-strict as every wire parser is.
  def parse(value: String): Either[Fault, Int] =
    ascii.fields(value, '-') match
      case y :: m :: d :: Nil if y.length == 4 && m.length == 2 && d.length == 2 =>
        (ascii.int(y), ascii.int(m), ascii.int(d)) match
          case (Some(yy), Some(mm), Some(dd)) => date(yy, mm, dd)
          case _                              => Left(Fault.Form)
      case _ => Left(Fault.Form)

  // The epoch-day bounds of the interchange labelling's validity: 0001-01-01..9999-12-31.
  val first: Int = fromCivil(1, 1, 1)
  val last: Int = fromCivil(9999, 12, 31)

  // The second-of-day of the civil components, or the reason they are not a time;
  // 24:00:00 is the end of the day. Shared by `Time.of` and the literal.
  def time(hour: Int, minute: Int, second: Int): Either[Fault, Int] =
    if hour == 24 && minute == 0 && second == 0 then Right(86400)
    else if hour < 0 || hour > 23 then Left(Fault.Hour)
    else if minute < 0 || minute > 59 then Left(Fault.Minute)
    else if second < 0 || second > 59 then Left(Fault.Second)
    else Right(hour * 3600 + minute * 60 + second)

  // Every component is exactly two digits, as the ISO 8601 extended form writes them.
  def parseTime(value: String): Either[Fault, Int] =
    def two(part: String): Option[Int] = Option.when(part.length == 2)(part).flatMap(ascii.int)
    val parts = ascii.fields(value, ':') match
      case h :: m :: Nil      => (two(h), two(m), Some(0))
      case h :: m :: s :: Nil => (two(h), two(m), two(s))
      case _                  => (None, None, None)
    parts match
      case (Some(h), Some(m), Some(s)) => time(h, m, s)
      case _                           => Left(Fault.Form)

  // The packed date-time of an epoch day and a second-of-day. 86401 admits 24:00:00
  // transiently: ISO 8601 defines day-T24:00 as the same instant as day+1-T00:00, so the
  // packing normalises it away and the dual denotation is unrepresentable - except at the
  // very range edge (9999-12-31), which has no following day to normalise onto.
  def pack(days: Int, seconds: Int): Long =
    if seconds == 86400 && days < last then (days + 1).toLong * 86401L
    else days.toLong * 86401L + seconds

  // The date-time form is a date and a time joined by one `T`; each part is read by its own
  // reader, which is what `DateTime.parse` composes at run time.
  def parseDateTime(value: String): Either[Fault, Long] =
    ascii.fields(value, 'T') match
      case d :: t :: Nil =>
        for
          days <- parse(d)
          seconds <- parseTime(t)
        yield pack(days, seconds)
      case _ => Left(Fault.Form)

  def yearMonth(year: Int, month: Int): Either[Fault, Int] =
    if year < 1 || year > 9999 then Left(Fault.Year)
    else if month < 1 || month > 12 then Left(Fault.Month)
    else Right(year * 100 + month)

  def parseYearMonth(value: String): Either[Fault, Int] =
    ascii.fields(value, '-') match
      case y :: m :: Nil if y.length == 4 && m.length == 2 =>
        (ascii.int(y), ascii.int(m)) match
          case (Some(yy), Some(mm)) => yearMonth(yy, mm)
          case _                    => Left(Fault.Form)
      case _ => Left(Fault.Form)

  // The literal entry points live on the verifier, not in a separate `literal` object: every
  // subpackage wildcard-imports `world.*`, so a root-package `literal` would shadow a subpackage's
  // own (`world.quantity.literal`) at its call sites.

  // Compile-time civil-date validation from components: an impossible constant is a compile
  // error carrying the scheme's own rendering of it, and the emitted constant is already the
  // packed representation.
  def literal(year: Expr[Int], month: Expr[Int], day: Expr[Int])(using Quotes): Expr[Int] =
    import quotes.reflect.report
    (year.value, month.value, day.value) match
      case (Some(y), Some(m), Some(d)) =>
        civil.date(y, m, d) match
          case Right(packed) => Expr(packed)
          case Left(fault)   => report.errorAndAbort(s"invalid date: ${fault.text}")
      case _ =>
        report.errorAndAbort("Date literals must be constant; use Date.of for runtime input")

  // The same validation over the ISO 8601 wire form.
  def literal(value: Expr[String])(using Quotes): Expr[Int] =
    import quotes.reflect.report
    value.value match
      case Some(raw) =>
        civil.parse(raw) match
          case Right(packed) => Expr(packed)
          case Left(fault)   => report.errorAndAbort(s"invalid date: ${fault.text}")
      case None =>
        report.errorAndAbort("Date literals must be constant; use Date.parse for runtime input")

  private def constant[A: FromExpr](e: Expr[A], what: String, door: String)(using Quotes): A =
    e.value.getOrElse(quotes.reflect.report.errorAndAbort(s"$what literals must be constant; use $door for runtime input"))

  def timeLiteral(hour: Expr[Int], minute: Expr[Int], second: Expr[Int])(using Quotes): Expr[Int] =
    import quotes.reflect.report
    time(constant(hour, "Time", "Time.of"), constant(minute, "Time", "Time.of"), constant(second, "Time", "Time.of")) match
      case Right(seconds) => Expr(seconds)
      case Left(fault)    => report.errorAndAbort(s"invalid time: ${fault.text}")

  def timeLiteral(value: Expr[String])(using Quotes): Expr[Int] =
    import quotes.reflect.report
    parseTime(constant(value, "Time", "Time.parse")) match
      case Right(seconds) => Expr(seconds)
      case Left(fault)    => report.errorAndAbort(s"invalid time: ${fault.text}")

  def dateTimeLiteral(value: Expr[String])(using Quotes): Expr[Long] =
    import quotes.reflect.report
    parseDateTime(constant(value, "DateTime", "DateTime.parse")) match
      case Right(packed) => Expr(packed)
      case Left(fault)   => report.errorAndAbort(s"invalid date-time: ${fault.text}")

  def yearMonthLiteral(year: Expr[Int], month: Expr[Int])(using Quotes): Expr[Int] =
    import quotes.reflect.report
    yearMonth(constant(year, "YearMonth", "YearMonth.of"), constant(month, "YearMonth", "YearMonth.of")) match
      case Right(packed) => Expr(packed)
      case Left(fault)   => report.errorAndAbort(s"invalid year-month: ${fault.text}")

  def yearMonthLiteral(value: Expr[String])(using Quotes): Expr[Int] =
    import quotes.reflect.report
    parseYearMonth(constant(value, "YearMonth", "YearMonth.parse")) match
      case Right(packed) => Expr(packed)
      case Left(fault)   => report.errorAndAbort(s"invalid year-month: ${fault.text}")

  // An offset literal: the RFC 3339 form read by the one runtime reader, emitted as its
  // minutes.
  def offsetLiteral(value: Expr[String])(using Quotes): Expr[Int] =
    import quotes.reflect.report
    Offset.parse(constant(value, "Offset", "Offset.parse")) match
      case Right(o)  => Expr(Offset.minutes(o))
      case Left(bad) => report.errorAndAbort(s"invalid offset: ${bad.getMessage}")

  def categoryLiteral(name: Expr[String])(using Quotes): Expr[Classification.Category] =
    import quotes.reflect.report
    val n = constant(name, "Category", "Classification.Category.of")
    if spaces.padded(n) then
      report.errorAndAbort(s"a category's name is empty or padded with white space, a control or a character that shows as nothing: \"$n\"")
    else '{ Classification.Category.make(${ Expr(n) }) }

  def momentLiteral(value: Expr[String])(using Quotes): Expr[Moment] =
    import quotes.reflect.report
    Moment.parse(constant(value, "Moment", "Moment.parse")) match
      case Right(m)  => '{ Moment.make(${ Expr(m.seconds) }, ${ Expr(m.nano) }) }
      case Left(bad) => report.errorAndAbort(s"invalid moment: ${bad.getMessage}")

  // Same-file transparency in `Interval`'s companion makes the packed Long its result.
  def intervalLiteral(value: Expr[String])(using Quotes): Expr[Long] =
    import quotes.reflect.report
    Interval.parse(constant(value, "Interval", "Interval.parse")) match
      case Right(i)  => Expr(Interval.packed(i))
      case Left(bad) => report.errorAndAbort(s"invalid interval: ${bad.getMessage}")

  // The emitted stamp keeps whether its offset was stated, so a `-00:00` literal writes back
  // as `-00:00`, not as `Z`.
  def stampLiteral(value: Expr[String])(using Quotes): Expr[Stamp] =
    import quotes.reflect.report
    Stamp.parse(constant(value, "Stamp", "Stamp.parse")) match
      case Right(s) =>
        val packed = Expr(DateTime.packed(s.civil))
        val nano = Expr(s.nano)
        val minutes = Expr(Offset.minutes(s.offset))
        val stated = Expr(s.stated)
        '{ Stamp.make(DateTime.fromPacked($packed), $nano, Offset.make($minutes), $stated) }
      case Left(bad) => report.errorAndAbort(s"invalid stamp: ${bad.getMessage}")
end civil

@scala.annotation.publicInBinary
private[world] object rational:
  // The canonical rational: sign on the numerator, common factors removed. Shared verbatim
  // by `Ratio.make` and the literal macro.
  def normalise(n: BigInt, d: BigInt): (BigInt, BigInt) =
    val sign = d.signum
    val g = n.gcd(d)
    if g.signum == 0 then (BigInt(0), BigInt(1))
    else (n * sign / g, d * sign / g)

  // Compile-time rational construction: a zero denominator is a compile error rather than
  // the `Undefined` a runtime divisor earns, and the emitted pair is already normalised.
  def literal(numerator: Expr[Long], denominator: Expr[Long])(using Quotes): Expr[(BigInt, BigInt)] =
    import quotes.reflect.report
    (numerator.value, denominator.value) match
      case (Some(n), Some(d)) if d != 0 =>
        val (nn, dd) = normalise(BigInt(n), BigInt(d))
        // The pair is emitted from its decimal spellings: `BigInt` has no constant form a
        // quote can lift, and the normalisation has already run here at compile time.
        val ln: Expr[String] = Expr(nn.toString)
        val ld: Expr[String] = Expr(dd.toString)
        '{ (BigInt.apply($ln), BigInt.apply($ld)) }
      case (Some(_), Some(_)) =>
        report.errorAndAbort("a ratio denominator cannot be zero")
      case _ =>
        report.errorAndAbort("Ratio literals must be constant; use Ratio.of for runtime input")
    end match
  end literal
end rational
