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

// The scheme engine and the literal macro live beside each other: the literal path and the
// runtime path run the same interpretation of the same rules.
@scala.annotation.publicInBinary
private[world] object engine:
  import Scheme.*

  // The scheme's own separators go wherever they stand and nothing else is taken: a character outside the alphabet
  // is refused by the character tier at either end as within.
  private def fold(norm: Normalisation, raw: String): String =
    val stripped = raw.filterNot(ch => norm.strip.indexOf(ch.toInt) >= 0)
    norm.fold match
      case Fold.Upper    => ascii.upper(stripped)
      case Fold.Lower    => ascii.lower(stripped)
      case Fold.Preserve => stripped

  // Compact class notation: "0-9A-Z" ranges plus listed characters.
  private[world] def in(c: Char, set: String): Boolean =
    def walk(i: Int): Boolean =
      i < set.length && {
        if i + 2 < set.length && set(i + 1) == '-' then (c >= set(i) && c <= set(i + 2)) || walk(i + 3)
        else c == set(i) || walk(i + 1)
      }
    walk(0)

  // Summed in a Long: rules declared in source never pass `Scheme.of`'s screen, so a width or a
  // run's maximum may be anything an Int holds.
  private def spanOf(mask: Vector[Segment]): (low: Long, high: Long) =
    mask.foldLeft((low = 0L, high = 0L)) { (span, seg) =>
      seg match
        case Segment.Run(_, min, max)    => (low = span.low + min.max(0), high = span.high + max.max(0))
        case Segment.Text(value)         => (low = span.low + value.length, high = span.high + value.length)
        case Segment.Number(width, _, _) => (low = span.low + width.max(0), high = span.high + width.max(0))
    }

  private def alphabetOk(s: String, mask: Vector[Segment]): Boolean =
    s.forall { c =>
      mask.exists {
        case Segment.Run(set, _, _)  => in(c, set)
        case Segment.Text(value)     => value.indexOf(c.toInt) >= 0
        case Segment.Number(_, _, _) => ascii.digit(c)
      }
    }

  // Anchored greedy-with-backtracking match of the whole string against the mask. Total for any
  // rule values, since a scheme declared in source never passes `Scheme.of`'s screen: every
  // bound is compared in subtraction form (no Int sum can wrap), a number is read without
  // overflow, and a run tries only the widths the remaining text can hold. A (position, segment)
  // state that failed once fails again, so failures are memoised and each state is tried once:
  // the cost is bounded by positions x segments x widths, never exponential in the runs.
  private def matches(s: String, mask: Vector[Segment]): Boolean =
    val failed = scala.collection.mutable.LongMap.empty[Unit]
    def loop(pos: Int, i: Int): Boolean =
      if i == mask.length then pos == s.length
      else
        val key = pos.toLong * (mask.length + 1) + i
        if failed.contains(key) then false
        else
          val ok = attempt(pos, i)
          if !ok then failed.update(key, ())
          ok
    def attempt(pos: Int, i: Int): Boolean =
      val left = s.length - pos
      mask(i) match
        case Segment.Text(value) =>
          value.length <= left
          && s.regionMatches(pos, value, 0, value.length)
          && loop(pos + value.length, i + 1)
        case Segment.Number(width, min, max) =>
          width > 0 && width <= left && {
            val piece = s.substring(pos, pos + width)
            // Leading zeros dropped, ten digits bound every Int, so the read cannot overflow.
            val significant = piece.dropWhile(_ == '0')
            ascii.digits(piece) && significant.length <= 10 && {
              val n = significant.foldLeft(0L)((acc, ch) => acc * 10 + (ch - '0'))
              n >= min && n <= max && loop(pos + width, i + 1)
            }
          }
        case Segment.Run(set, min, max) =>
          // The members ahead are counted once, so a run costs its length, not its square; then each width
          // the run admits is tried, the shortest first. While loops: every read and completion runs here.
          val ahead = max.min(left)
          // scalafix:off DisableSyntax.var, DisableSyntax.while
          var members = 0
          while members < ahead && in(s(pos + members), set) do members += 1
          var n = min.max(0)
          var found = false
          while !found && n <= members do
            found = loop(pos + n, i + 1)
            n += 1
          // scalafix:on DisableSyntax.var, DisableSyntax.while
          found
      end match
    end attempt
    loop(0, 0)
  end matches

  // Each check family computes over its own alphabet alone, as `cyclic` does: a character outside it
  // refuses the input, so no check value is computed from a character the family does not define.
  private def luhn(s: String): Boolean =
    ascii.digits(s) && {
      val sum = s.reverse.zipWithIndex.map { (ch, i) =>
        val d = ch - '0'
        if i % 2 == 1 then
          val x = d * 2; if x > 9 then x - 9 else x
        else d
      }.sum
      sum % 10 == 0
    }

  // ISO 7064 MOD 97-10's remainder over the letter-expanded string as given, and over the string
  // with its first four characters rotated to the end (ISO 13616, ISO 11649): none for a string holding
  // a character outside 0-9 and A-Z, which the expansion does not define.
  private[world] def remainder(s: String): Option[Int] =
    Option.when(s.forall(ch => ascii.digit(ch) || (ch >= 'A' && ch <= 'Z')))
      (s.foldLeft(0) { (acc, ch) =>
        val v = if ascii.digit(ch) then ch - '0' else ch - 'A' + 10
        if v >= 10 then (acc * 100 + v) % 97 else (acc * 10 + v) % 97
      })
  private[world] def mod97(s: String): Option[Int] = remainder(s.drop(4) + s.take(4))

  // ISO 7064 MOD 11,10 over the digit content - all but the last digit, checking the last.
  private def mod1110(s: String): Boolean =
    val digits = s.filter(ascii.digit)
    val product = digits.dropRight(1).foldLeft(10) { (acc, ch) =>
      val sum = (ch - '0' + acc) % 10
      (if sum == 0 then 10 else sum) * 2 % 11
    }
    digits.nonEmpty && (11 - product) % 10 == digits.last - '0'

  // Refuses an empty string and a modulus that would divide by zero, as `cyclic` does.
  private def weighted(s: String, weights: Vector[Int], modulus: Int): Boolean =
    s.nonEmpty && modulus > 0 && {
      val body = s.slice(s.length - 1 - weights.length, s.length - 1)
      ascii.digits(body) && {
        val sum = weights.lazyZip(body).map((w, ch) => w * (ch - '0')).sum % modulus
        val expected = if sum == 10 then 'X' else ('0' + sum).toChar
        expected == s.last
      }
    }

  // The cycle is laid over seed ++ body; from the right, the body character nearest the check
  // takes the first weight, as GS1 lays its 3-1 cycle.
  private[world] def cyclic(s: String, weights: Vector[Int], modulus: Int, anchor: Anchor, seed: String): Option[Int] =
    val body = seed + s.dropRight(1)
    Option.when(ascii.digits(body) && weights.nonEmpty && modulus > 1) {
      val n = weights.length
      val sum = body.iterator.zipWithIndex.map { (ch, i) =>
        val w = anchor match
          case Anchor.Left  => weights(i % n)
          case Anchor.Right => weights((body.length - 1 - i) % n)
        (ch - '0') * w
      }.sum
      (modulus - sum % modulus) % modulus
    }
  end cyclic

  private def checked(s: String, check: Check): Boolean = check match
    case Check.None                                   => true
    case Check.Luhn                                   => luhn(s)
    case Check.Mod97(Anchor.Left)                     => mod97(s).contains(1)
    case Check.Mod97(Anchor.Right)                    => remainder(s).contains(1)
    case Check.Mod1110                                => mod1110(s)
    case Check.Weighted(weights, modulus)             => weighted(s, weights, modulus)
    case Check.Cyclic(weights, modulus, anchor, seed) =>
      s.nonEmpty && ascii.digit(s.last) && cyclic(s, weights, modulus, anchor, seed).contains(s.last - '0')
    case Check.Code(test) => test(s)

  // The row `run` decides by: among the rows whose key prefixes the normalised string, the first
  // whose mask fits.
  private def select(rules: Rules, s: String): Option[Int] =
    // By Iterator.range, not a Range: a Range a program keeps can reach Range.length, whose overflow
    // message formats through java.util.Formatter.
    Iterator.range(0, rules.rows.length).find(i => s.startsWith(rules.rows(i).key) && matches(s, rules.rows(i).mask))

  /** The engine: normalisation, row selection by prefix, structure, then the check - shared
    * verbatim by `Scheme.parse` and the literal macro, returning the canonical form.
    */
  def run(rules: Rules, raw: String): Either[Error.Invalid, String] =
    val s = fold(rules.norm, raw)
    val keyed = rules.rows.exists(_.key.nonEmpty)
    val candidates = rules.rows.filter(r => s.startsWith(r.key))
    if candidates.isEmpty then
      if keyed then Left(Error.Key)
      else Left(Error.Mask)
    else
      select(rules, s) match
        case Some(i) =>
          val row = rules.rows(i)
          if checked(s, row.check) then Right(s)
          else
            row.check match
              case Check.Code(_) => Left(Error.Code)
              case _             => Left(Error.Checksum)
        case None =>
          if candidates.exists(r => !alphabetOk(s, r.mask)) then Left(Error.Characters)
          else
            val fits = candidates.exists { r =>
              val span = spanOf(r.mask)
              s.length >= span.low && s.length <= span.high
            }
            if fits then Left(Error.Mask) else Left(Error.Length)
    end if
  end run

  /** Completes a body with its check: each row the body's key admits offers the bodies its
    * check arithmetic could complete it to, and the first that `run` reads under that same row
    * is the identifier - the same engine judging, so a completed identifier always parses, and
    * never under a row whose arithmetic did not compute it. Where none is, the refusal is what
    * the first such row alone says of its first offer: the body's characters, length or
    * structure, or its key; a check the form cannot write ([[Scheme.Error.Unwritable]]); or a
    * check carried as code, which nothing computes ([[Scheme.Error.Uncomputable]]).
    */
  def complete(rules: Rules, raw: String): Either[Error.Completion, String] =
    val s = fold(rules.norm, raw)
    // ISO 7064 MOD 97-10 gives 98 minus the remainder, so its check digits run 02 to 98 (ISO
    // 13616-1 6.3.3's NOTE): 97 consecutive values, exactly one of which satisfies the check.
    def offered(check: Check): Iterator[String] = check match
      case Check.None => Iterator(s)
      // Digits by Iterator.range: a Char range is a NumericRange, whose overflow message formats
      // through java.util.Formatter.
      case Check.Luhn | Check.Mod1110 | Check.Cyclic(_, _, _, _) => Iterator.range(0, 10).map(d => s + ('0' + d).toChar)
      case Check.Weighted(_, _)     => Iterator.range(0, 10).map(d => s + ('0' + d).toChar) ++ Iterator(s + "X")
      case Check.Mod97(Anchor.Left) =>
        // The verifier's own remainder names the digits, offered first; the rest follow only for a
        // body the verifier then refuses, so one run completes a well-formed body.
        val first = mod97(s.take(2) + "00" + s.drop(2)).map(98 - _)
        (first.iterator ++ Iterator.range(2, 99).filter(n => !first.contains(n))).map(n => s.take(2) + digits.padded(n, 2) + s.drop(2))
      case Check.Mod97(Anchor.Right) =>
        val first = remainder(s + "00").map(98 - _)
        (first.iterator ++ Iterator.range(2, 99).filter(n => !first.contains(n))).map(n => s + digits.padded(n, 2))
      case Check.Code(_) => Iterator.empty
    def coded(r: Row): Boolean = r.check match
      case Check.Code(_) => true
      case _             => false
    val admitted = Iterator.range(0, rules.rows.length).filter(i => s.startsWith(rules.rows(i).key)).toVector
    val done = admitted.iterator
      .flatMap { i =>
        offered(rules.rows(i).check).map(fold(rules.norm, _)).filter(c => select(rules, c).contains(i) && checked(c, rules.rows(i).check))
      }
      .nextOption()
    done match
      case Some(identifier) => Right(identifier)
      case None             =>
        admitted.find(i => !coded(rules.rows(i))) match
          case None if admitted.isEmpty => Left(Error.Key)
          case None                     => Left(Error.Uncomputable)
          case Some(i)                  =>
            val row = rules.rows(i)
            run(Rules(rules.norm, Vector(row)), offered(row.check).nextOption().getOrElse(s)) match
              case Left(Error.Characters)                  => Left(Error.Characters)
              case Left(Error.Length)                      => Left(Error.Length)
              case Left(Error.Mask)                        => Left(Error.Mask)
              case Left(Error.Key)                         => Left(Error.Key)
              case Left(Error.Checksum) | Left(Error.Code) => Left(Error.Unwritable)
              // Read under its own row alone it parses, so an earlier row claims its structure.
              case Right(_) => Left(Error.Mask)
    end match
  end complete

  // FromExpr decoding of the rule vocabulary: the literal macros read a scheme's inline rules, and
  // the places layer's a hierarchy's level forms, as data. Check.Code carries code and is
  // deliberately not decodable.
  private[world] given FromExpr[Fold] with
    def unapply(x: Expr[Fold])(using Quotes): Option[Fold] = x match
      case '{ Fold.Upper }    => Some(Fold.Upper)
      case '{ Fold.Lower }    => Some(Fold.Lower)
      case '{ Fold.Preserve } => Some(Fold.Preserve)
      case _                  => None

  private[world] given FromExpr[Anchor] with
    def unapply(x: Expr[Anchor])(using Quotes): Option[Anchor] = x match
      case '{ Anchor.Left }  => Some(Anchor.Left)
      case '{ Anchor.Right } => Some(Anchor.Right)
      case _                 => None

  private[world] given FromExpr[Normalisation] with
    def unapply(x: Expr[Normalisation])(using Quotes): Option[Normalisation] = x match
      case '{ Normalisation($s, $f) } => for ss <- s.value; ff <- f.value yield Normalisation(ss, ff)
      case _                          => None

  private[world] given FromExpr[Segment] with
    def unapply(x: Expr[Segment])(using Quotes): Option[Segment] = x match
      case '{ Segment.Run($set, $min, $max) } =>
        for s <- set.value; a <- min.value; b <- max.value yield Segment.Run(s, a, b)
      case '{ Segment.Text($value) }               => value.value.map(Segment.Text(_))
      case '{ Segment.Number($width, $min, $max) } =>
        for w <- width.value; a <- min.value; b <- max.value yield Segment.Number(w, a, b)
      case _ => None

  private[world] given FromExpr[Check] with
    def unapply(x: Expr[Check])(using Quotes): Option[Check] = x match
      case '{ Check.None }                         => Some(Check.None)
      case '{ Check.Luhn }                         => Some(Check.Luhn)
      case '{ Check.Mod97($at) }                   => at.value.map(Check.Mod97(_))
      case '{ Check.Mod1110 }                      => Some(Check.Mod1110)
      case '{ Check.Weighted($weights, $modulus) } =>
        for w <- weights.value; m <- modulus.value yield Check.Weighted(w, m)
      case '{ Check.Cyclic($weights, $modulus, $anchor, $seed) } =>
        for w <- weights.value; m <- modulus.value; a <- anchor.value; s <- seed.value
        yield Check.Cyclic(w, m, a, s)
      case _ => None
  end given

  private[world] given FromExpr[Row] with
    def unapply(x: Expr[Row])(using Quotes): Option[Row] = x match
      case '{ Row($key, $mask, $check) } =>
        for k <- key.value; m <- mask.value; c <- check.value yield Row(k, m, c)
      case _ => None

  private[world] given [A] => (FromExpr[A], Type[A]) => FromExpr[Vector[A]]:
    def unapply(x: Expr[Vector[A]])(using Quotes): Option[Vector[A]] = x match
      case '{ Vector[A](${ Varargs(elems) }*) } =>
        elems.foldLeft(Some(Vector.empty[A]): Option[Vector[A]]) { (acc, e) =>
          for v <- acc; d <- e.value yield v :+ d
        }
      case _ => None

  private[world] given FromExpr[Rules] with
    def unapply(x: Expr[Rules])(using Quotes): Option[Rules] = x match
      case '{ Rules($norm, $rows) } =>
        for n <- norm.value; r <- rows.value yield Rules(n, r)
      case '{ Rules($norm, $mask, $check) } =>
        for n <- norm.value; m <- mask.value; c <- check.value
        yield Rules(n, Vector(Row("", m, c)))
      case _ => None

  /** Compile-time validation and canonicalisation under the scheme's own rules: the emitted
    * constant is the canonical form, an invalid constant is a compile error naming the tier
    * it violated, and rules carrying code direct to `parse`.
    */
  def literal[M <: Matter: Type, A <: Authority & Singleton: Type](raw: Expr[String], rules: Expr[Scheme.Rules])(using Quotes): Expr[
    Identifier[M, A]] =
    import quotes.reflect.report
    raw.value match
      case None =>
        report.errorAndAbort("scheme literals must be constant; use parse for runtime input")
      case Some(r) =>
        rules.value match
          case None =>
            report.errorAndAbort("this scheme's rules are not compile-time evaluable; use parse")
          case Some(rr) =>
            run(rr, r) match
              case Right(s) => '{ Identifier.make[M, A](${ Expr(s) }) }
              // The build error names the rejected constant: it is source the author is reading,
              // unlike the runtime failure, which keeps the value off the log.
              case Left(e) => report.errorAndAbort(s"${e.getMessage}: $r")
    end match
  end literal
end engine
