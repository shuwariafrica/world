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

/** An exact rational number: the representation quantities compute in, so unit conversion and
  * division never lose precision. Decimal expansion happens only at an explicit boundary.
  * Instances via [[Ratio$ Ratio]].
  */
opaque type Ratio = (BigInt, BigInt)

/** Factories and exact arithmetic for [[Ratio]]. */
object Ratio:
  val Zero: Ratio = (BigInt(0), BigInt(1))
  val One: Ratio = (BigInt(1), BigInt(1))

  def apply(value: Int): Ratio = (BigInt(value), BigInt(1))
  def apply(value: Long): Ratio = (BigInt(value), BigInt(1))
  def apply(value: BigInt): Ratio = (value, BigInt(1))
  // Binary floating-point is barred by construction: 0.1d is not the decimal 0.1, and an
  // exact rational of a binary double is silent contamination.
  inline def apply(value: Double): Ratio =
    scala.compiletime.error("binary floating-point cannot carry exact amounts; construct from a decimal string or integer")
  inline def apply(value: Float): Ratio =
    scala.compiletime.error("binary floating-point cannot carry exact amounts; construct from a decimal string or integer")

  /** A compile-time-validated rational literal: a zero denominator fails the build, so a constant
    * needs no `Either`. Non-constant arguments are directed to [[Ratio.of]].
    */
  // Same-file transparency makes the normalised Expr[(BigInt, BigInt)] the opaque result.
  inline def apply(inline numerator: Long, inline denominator: Long): Ratio =
    ${ rational.literal('numerator, 'denominator) }

  def of(numerator: Long, denominator: Long): Either[Undefined, Ratio] =
    if denominator == 0 then Left(Undefined)
    else Right(make(BigInt(numerator), BigInt(denominator)))

  /** The exact rational value of a decimal; total, since every decimal is rational. */
  def apply(value: BigDecimal): Ratio =
    val scale = value.scale
    val unscaled = BigInt(value.underlying.unscaledValue)
    if scale >= 0 then make(unscaled, BigInt(10).pow(scale))
    else (unscaled * BigInt(10).pow(-scale), BigInt(1))

  private[world] def make(n: BigInt, d: BigInt): Ratio = rational.normalise(n, d)

  extension (r: Ratio)
    def numerator: BigInt = r._1
    def denominator: BigInt = r._2

    @targetName("add") def +(o: Ratio): Ratio =
      make(r._1 * o._2 + o._1 * r._2, r._2 * o._2)
    @targetName("subtract") def -(o: Ratio): Ratio =
      make(r._1 * o._2 - o._1 * r._2, r._2 * o._2)
    @targetName("multiply") def *(o: Ratio): Ratio = make(r._1 * o._1, r._2 * o._2)
    @targetName("multiplyInt") def *(k: Int): Ratio = make(r._1 * k, r._2)
    @targetName("negated") def unary_- : Ratio = (-r._1, r._2)
    @targetName("divide") def /(o: Ratio): Either[Undefined, Ratio] =
      if o._1.signum == 0 then Left(Undefined) else Right(make(r._1 * o._2, r._2 * o._1))
    @targetName("divideInt") def /(k: Int): Either[Undefined, Ratio] = r / Ratio(k)

    /** The exact integer power - what compounding needs, since `(1+i)^n` is rational for a
      * rational rate. `Undefined` only for a negative power of zero.
      */
    def pow(n: Int): Either[Undefined, Ratio] =
      if n >= 0 then Right(make(r._1.pow(n), r._2.pow(n)))
      else r.inverse.flatMap(_.pow(-n))

    def inverse: Either[Undefined, Ratio] =
      if r._1.signum == 0 then Left(Undefined) else Right(make(r._2, r._1))

    /** The decimal expansion at an explicit scale and mode: the rounding boundary. */
    def decimal(scale: Int, mode: Rounding): BigDecimal =
      BigDecimal
        (
          java.math
            .BigDecimal(r._1.bigInteger)
            .divide(java.math.BigDecimal(r._2.bigInteger), scale, rounder.jdk(mode)))

    /** The exact decimal form, when one exists (denominator a product of twos and fives). */
    def exact: Option[BigDecimal] =
      // Counted in place: a recursive form returns a pair for every factor of two or five stripped.
      // scalafix:off DisableSyntax.var, DisableSyntax.while
      var d = r._2
      var twos = 0
      var fives = 0
      while d % 2 == 0 do
        d /= 2; twos += 1
      while d % 5 == 0 do
        d /= 5; fives += 1
      // scalafix:on DisableSyntax.var, DisableSyntax.while
      if d == BigInt(1) then
        val scale = math.max(twos, fives)
        Some(BigDecimal(r._1 * BigInt(10).pow(scale) / r._2, scale))
      else None
    end exact

    def whole: Option[BigInt] = if r._2 == BigInt(1) then Some(r._1) else None
    def isZero: Boolean = r._1.signum == 0
    def signum: Int = r._1.signum

    @targetName("lessThan") def <(o: Ratio): Boolean = r._1 * o._2 < o._1 * r._2
    @targetName("lessOrEqual") def <=(o: Ratio): Boolean = r._1 * o._2 <= o._1 * r._2
    @targetName("greaterThan") def >(o: Ratio): Boolean = r._1 * o._2 > o._1 * r._2
    @targetName("greaterOrEqual") def >=(o: Ratio): Boolean = r._1 * o._2 >= o._1 * r._2

    // Callers prove the divisor nonzero (measure factors are validated positive).
    private[world] def over(o: Ratio): Ratio = make(r._1 * o._2, r._2 * o._1)
  end extension

  given equality: CanEqual[Ratio, Ratio] = CanEqual.derived
  given ordering: Ordering[Ratio] = Ordering.fromLessThan((a, b) => a < b)
end Ratio
