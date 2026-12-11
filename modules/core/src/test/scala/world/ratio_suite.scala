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

import scala.compiletime.testing.typeCheckErrors

import world.rulesGenerators.given

import munit.ScalaCheckSuite

import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class RatioSuite extends ScalaCheckSuite:

  private def ratio(n: Long, d: Long): Ratio = Ratio.of(n, d).fold(e => fail(e.getMessage), identity)

  private def refused(errors: List[scala.compiletime.testing.Error], expected: String): Unit =
    assert(errors.exists(_.message.contains(expected)), errors.map(_.message).mkString("\n"))

  test("a third and a sixth add to exactly a half"):
    assertEquals(ratio(1, 3) + ratio(1, 6), ratio(1, 2))
    assertEquals(ratio(1, 3) - ratio(1, 2), ratio(-1, 6))
    assertEquals(ratio(2, 3) * ratio(3, 4), ratio(1, 2))
    assertEquals(ratio(2, 3) * 3, Ratio(2))
    assertEquals(-ratio(2, 3), ratio(-2, 3))

  test("a rational is held in lowest terms with its sign on the numerator, so equal values are equal"):
    assertEquals(Ratio(2, 6), ratio(1, 3))
    assertEquals(Ratio(-1, -2), Ratio(1, 2))
    assertEquals(Ratio(1, -2).numerator, BigInt(-1))
    assertEquals(Ratio(1, -2).denominator, BigInt(2))
    assertEquals(ratio(0, -7), Ratio.Zero)
    assertEquals(Ratio.Zero.denominator, BigInt(1))

  property("every construction is canonical: lowest terms, a positive denominator, scaling changes nothing"):
    forAll(Gen.choose(-100000L, 100000L), Gen.choose(-100000L, 100000L).suchThat(_ != 0L), Gen.choose(1L, 1000L)) { (n, d, k) =>
      val r = ratio(n, d)
      r.denominator.signum == 1 && r.numerator.gcd(r.denominator) == BigInt(1) && ratio(n * k, d * k) == r
    }

  property("addition and subtraction undo each other, and so do multiplication and division by a nonzero value"):
    forAll { (a: Ratio, b: Ratio) =>
      (a + b) - b == a && (b.isZero || (a * b / b).contains(a))
    }

  property("ordering agrees with the sign of the difference"):
    forAll { (a: Ratio, b: Ratio) =>
      Ordering[Ratio].compare(a, b).sign == (a - b).signum
      && (a < b) == ((a - b).signum < 0) && (a <= b) == ((a - b).signum <= 0)
      && (a > b) == ((a - b).signum > 0) && (a >= b) == ((a - b).signum >= 0)
    }

  test("a decimal is its exact rational, whatever its scale"):
    assertEquals(Ratio(BigDecimal("0.125")), Ratio(1, 8))
    assertEquals(Ratio(BigDecimal("-2.50")), Ratio(-5, 2))
    assertEquals(Ratio(BigDecimal("1E+3")), Ratio(1000))
    assertEquals(Ratio(BigDecimal("0.1")), Ratio(1, 10))

  test("a decimal expansion is made only at the scale and rounding mode the caller names"):
    assertEquals(Ratio(1, 3).decimal(2, Rounding.HalfUp), BigDecimal("0.33"))
    assertEquals(Ratio(2, 3).decimal(4, Rounding.Down), BigDecimal("0.6666"))

  test("each rounding mode rounds as its name says, on both sides of zero"):
    val expected = Vector
      (
        Rounding.Up -> ("3", "-3", "2"),
        Rounding.Down -> ("2", "-2", "1"),
        Rounding.Ceiling -> ("3", "-2", "2"),
        Rounding.Floor -> ("2", "-3", "1"),
        Rounding.HalfUp -> ("3", "-3", "2"),
        Rounding.HalfDown -> ("2", "-2", "1"),
        Rounding.HalfEven -> ("2", "-2", "2")
      )
    expected.foreach { (mode, outcome) =>
      assertEquals(Ratio(5, 2).decimal(0, mode), BigDecimal(outcome._1), mode)
      assertEquals(Ratio(-5, 2).decimal(0, mode), BigDecimal(outcome._2), mode)
      assertEquals(Ratio(3, 2).decimal(0, mode), BigDecimal(outcome._3), mode)
    }

  test("a terminating rational recovers its exact decimal, and a recurring one has none"):
    assertEquals(Ratio(1, 8).exact, Some(BigDecimal("0.125")))
    assertEquals(Ratio(-7, 20).exact, Some(BigDecimal("-0.35")))
    assertEquals(Ratio(1, 3).exact, None)
    assertEquals(Ratio(5, 6).exact, None)

  test("every unit fraction whose denominator has only twos and fives as factors is exact, and its decimal reads back"):
    val terminating = Vector(1, 2, 4, 5, 8, 10, 16, 20, 25, 32, 40, 50, 64, 80, 100, 125, 128, 625)
    terminating.foreach(d => assertEquals(ratio(1, d.toLong).exact.map(Ratio(_)), Some(ratio(1, d.toLong)), d))
    Vector(3, 6, 7, 9, 11, 12, 15, 21, 30, 60, 97).foreach(d => assertEquals(ratio(1, d.toLong).exact, None, d))

  property("a rational over a product of twos and fives always has an exact decimal that reads back to it"):
    forAll(Gen.choose(-1000000L, 1000000L), Gen.choose(0, 20), Gen.choose(0, 20)) { (n, twos, fives) =>
      val r = Ratio.make(BigInt(n), BigInt(2).pow(twos) * BigInt(5).pow(fives))
      r.exact.map(Ratio(_)) == Some(r)
    }

  test("a whole rational yields its integer, and a fraction yields none"):
    assertEquals(Ratio(41).whole, Some(BigInt(41)))
    assertEquals(Ratio(82, 2).whole, Some(BigInt(41)))
    assertEquals(Ratio(1, 2).whole, None)

  test("a zero denominator, a division by zero and the inverse of zero are each Undefined"):
    assertEquals(Ratio.of(1, 0), Left(Undefined))
    assertEquals(Ratio(1) / Ratio.Zero, Left(Undefined))
    assertEquals(Ratio(1) / 0, Left(Undefined))
    assertEquals(Ratio.Zero.inverse, Left(Undefined))
    assertEquals(Undefined.getMessage, "division by zero")

  test("an integer divisor divides exactly"):
    assertEquals(Ratio(6) / 3, Right(Ratio(2)))
    assertEquals(Ratio(7) / 2, Right(Ratio(7, 2)))

  test("the inverse swaps the terms and keeps the sign on the numerator"):
    assertEquals(Ratio(3, 4).inverse, Right(Ratio(4, 3)))
    assertEquals(Ratio(-3, 4).inverse, Right(Ratio(-4, 3)))

  test("an integer power is exact, a negative power inverts, and a negative power of zero is Undefined"):
    assertEquals(Ratio(2).pow(10), Right(Ratio(1024)))
    assertEquals(Ratio(2).pow(-2), Right(Ratio(1, 4)))
    assertEquals(Ratio.Zero.pow(-1), Left(Undefined))
    assertEquals(Ratio(5).pow(0), Right(Ratio.One))

  test("a rate compounds exactly: ten per cent a year for two years is a factor of 121 over 100"):
    assertEquals((Ratio.One + Ratio(1, 10)).pow(2), Right(Ratio(121, 100)))
    assertEquals(Ratio(3, 2).pow(-3), Right(Ratio(8, 27)))

  test("a rational literal is normalised while compiling and equals the runtime construction"):
    assertEquals(Ratio(4, -10), ratio(-2, 5))
    assertEquals(Ratio(0, 5), Ratio.Zero)

  test("a ratio literal with a zero denominator does not compile"):
    refused(typeCheckErrors("world.Ratio(1, 0)"), "a ratio denominator cannot be zero")

  test("a ratio literal from a value known only at run time is sent to Ratio.of"):
    refused(typeCheckErrors("{ val d = 3L; world.Ratio(1L, d) }"), "use Ratio.of for runtime input")
    assertEquals(typeCheckErrors("{ val d = 3L; world.Ratio.of(1L, d) }"), Nil)

  test("binary floating point cannot construct a rational, while a decimal can"):
    refused(typeCheckErrors("world.Ratio(0.1)"), "binary floating-point cannot carry exact amounts")
    refused(typeCheckErrors("world.Ratio(0.1f)"), "binary floating-point cannot carry exact amounts")
    assertEquals(typeCheckErrors("world.Ratio(BigDecimal(\"0.1\"))"), Nil)
end RatioSuite
