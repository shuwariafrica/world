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
package consumer

import scala.compiletime.testing.typeCheckErrors
import scala.compiletime.testing.typeChecks

import world.Ratio
import world.Rounding
import world.Undefined
import world.quantity.*
import world.quantity.Measure.*

import munit.ScalaCheckSuite

import consumer.diagnostics.refuses
import org.scalacheck.Prop.forAll

class QuantitySuite extends ScalaCheckSuite:

  test("stock in mixed measures adds exactly, keeping the receiver's measure"):
    val stock = Dozen(3) + Each(5)
    assertEquals(stock.measure, Dozen)
    assertEquals(stock.amount, Ratio(41, 12))
    assertEquals(stock.base, Ratio(41))
    assertEquals(stock.in(Each), Each(41))

  test("a weighed quantity subtracts exactly, keeping the receiver's measure"):
    assertEquals(Kilogram(BigDecimal("2.5")) - Gram(300), Kilogram(BigDecimal("2.2")))
    assertEquals(Each(30) - Dozen(1), Each(18))
    assertEquals(Gram(300) - Kilogram(1), Gram(-700))

  test("a quantity converts to another measure of its kind exactly"):
    assertEquals(Each(5).in(Dozen).amount, Ratio(5, 12))
    assertEquals(Kilometre(1).in(Metre), Metre(1000))
    assertEquals(Quantity.in(Kilometre(1), Metre), Metre(1000))
    assertEquals(Pound(2).base, Ratio(BigDecimal("0.90718474")))
    assertEquals(Pound(2).kind, Kind.Mass)

  test("equivalence compares magnitudes and equality compares presentation"):
    assert(Dozen(1) =~ Each(12))
    assertNotEquals(Dozen(1), Each(12))
    assert(Measure(Kind.Count, "crate24", 24)(2) =~ Dozen(4))
    assert(!(Dozen(1) =~ Each(13)))

  test("quantities of one kind order by magnitude across measures"):
    assert(Gram(999) < Kilogram(1))
    assert(Gram(1000) <= Kilogram(1))
    assert(!(Gram(1000) < Kilogram(1)))
    assert(Kilogram(1) > Gram(999))
    assert(Kilogram(1) >= Gram(1000))
    assert(!(Kilogram(1) > Gram(1000)))
    assertEquals(Vector(Kilogram(1), Gram(999), Pound(2)).sorted, Vector(Pound(2), Gram(999), Kilogram(1)))

  test("stock splits exactly, and a split into no parts is undefined"):
    assertEquals(Kilogram(1) / 3, Right(Kilogram(Ratio(1, 3))))
    assertEquals(Kilogram(1) / 0, Left(Undefined))

  test("a quantity rounds only where asked, to the stated scale, keeping its measure"):
    assertEquals((Kilogram(1) / 3).map(_.rounded(3, Rounding.Down)), Right(Kilogram(BigDecimal("0.333"))))
    assertEquals((Kilogram(2) / 3).map(_.rounded(3, Rounding.HalfUp)), Right(Kilogram(BigDecimal("0.667"))))
    assertEquals(Quantity.rounded(Litre(Ratio(1, 8)), 2, Rounding.HalfEven), Litre(BigDecimal("0.12")))

  test("a figure stated within a declared scale is its own rounding there, and a finer one is not"):
    assert(Kilogram(BigDecimal("7.380")).rounded(3, Rounding.HalfUp) =~ Kilogram(BigDecimal("7.380")))
    assert(!(Kilogram(BigDecimal("7.3805")).rounded(3, Rounding.HalfUp) =~ Kilogram(BigDecimal("7.3805"))))

  test("whole packs and the loose rest are a rounding down and a subtraction"):
    val crate = Measure(Kind.Count, "crate24", 24)
    val q = Each(30)
    val packs = q.in(crate).rounded(0, Rounding.Down)
    val rest = q - packs
    assertEquals(packs, crate(1))
    assertEquals(rest, Each(6))
    assert((packs + rest) =~ q)
    assertEquals(Each(23).in(crate).rounded(0, Rounding.Down), crate(0))

  test("negation and scaling keep the measure"):
    assertEquals(-Kilogram(2), Kilogram(-2))
    assertEquals(Each(6) * 4, Each(24))
    assertEquals(Kilogram(2) * Ratio(1, 4), Kilogram(Ratio(1, 2)))
    assert(Each(0).isZero)
    assert(!Each(1).isZero)

  test("a measure takes an amount as an integer, a long, a decimal or a ratio, exactly"):
    assertEquals(Kilogram(BigDecimal("0.1")).amount, Ratio(1, 10))
    assertEquals(Byte(5368709120L).amount, Ratio(5368709120L))
    assert(Byte(5368709120L) =~ Gibibyte(5))
    assertEquals(Each(Ratio(9, 2)).amount, Ratio(9, 2))

  test("a binary floating-point amount or factor does not compile"):
    refuses(typeCheckErrors("world.quantity.Measure.Kilogram(2.5)"), "binary floating-point cannot carry exact amounts")
    refuses(typeCheckErrors("world.quantity.Measure.Kilogram(2.5f)"), "binary floating-point cannot carry exact amounts")
    refuses(typeCheckErrors("world.quantity.Measure.Kilogram(1) * 0.5"), "binary floating-point cannot carry exact amounts")
    assert(typeChecks("world.quantity.Measure.Kilogram(BigDecimal(\"2.5\"))"))

  test("quantities of one kind combine on the static arm"):
    assert(typeChecks("world.quantity.Measure.Kilogram(1) + world.quantity.Measure.Gram(1)"))
    assert(typeChecks("world.quantity.Measure.Kilogram(1).in(world.quantity.Measure.Pound)"))

  test("quantities of different kinds do not combine on the static arm"):
    refuses
      (
        typeCheckErrors("world.quantity.Measure.Kilogram(1) + world.quantity.Measure.Litre(1)"),
        "Required: world.quantity.Quantity[(world.quantity.Kind.Mass"
      )
    refuses
      (
        typeCheckErrors("world.quantity.Measure.Kilogram(1) + world.quantity.Measure.Metre(1)"),
        "Required: world.quantity.Quantity[(world.quantity.Kind.Mass"
      )
    refuses
      (typeCheckErrors("world.quantity.Measure.Kilogram(1).in(world.quantity.Measure.Litre)"),
       "Required: world.quantity.Measure[(world.quantity.Kind.Mass")
    refuses
      (
        typeCheckErrors("world.quantity.Measure.Dozen(1) =~ world.quantity.Measure.Kilogram(12)"),
        "Required: world.quantity.Quantity[(world.quantity.Kind.Count"
      )
    refuses
      (typeCheckErrors("world.quantity.Measure.Joule(1) + world.quantity.Measure.Bit(1)"),
       "Required: world.quantity.Quantity[(world.quantity.Kind.Energy")
    refuses
      (
        typeCheckErrors("world.quantity.Measure.Hour(1) < world.quantity.Measure.Metre(1)"),
        "Required: world.quantity.Quantity[(world.quantity.Kind.Duration"
      )

  test("quantities on the dynamic arm have no order, since their kinds may differ"):
    refuses
      (
        typeCheckErrors("summon[Ordering[world.quantity.Quantity[world.quantity.Kind]]]"),
        "No given instance of type Ordering[world.quantity.Quantity[world.quantity.Kind]]"
      )

  test("length by length is area, and area by length is volume, either way round"):
    assertEquals(Metre(3) * Metre(2), SquareMetre(6))
    assertEquals(Centimetre(30) * Centimetre(30), SquareMetre(Ratio(9, 100)))
    assert((SquareMetre(6) * Metre(2)) =~ Litre(12000))
    assertEquals(Metre(2) * SquareMetre(6), CubicMetre(12))
    assertEquals(Centimetre(120) * Centimetre(80) * Centimetre(150), CubicMetre(Ratio(36, 25)))
    assert(Metre(100) * Metre(100) =~ Hectare(1))

  test("on the dynamic arm, quantities of one kind add and two kinds are a typed mismatch"):
    val lines = deployment.lines
    assertEquals((lines(0) + lines(1)).map(_.base), Right(Ratio(51)))
    assertEquals(lines(1) + lines(0), Right(deployment.crate(51).dynamic))
    assertEquals(lines(0) + lines(2), Left(Kind.Error.Mismatch(deployment.crates, deployment.bales)))
    assertEquals(lines(2) + lines(0), Left(Kind.Error.Mismatch(deployment.bales, deployment.crates)))

  test("on the dynamic arm, quantities of one kind subtract and two kinds are a typed mismatch"):
    val lines = deployment.lines
    assertEquals(lines(0) - lines(1), Right(deployment.crate24(Ratio(15, 8)).dynamic))
    assertEquals(lines(0) - lines(2), Left(Kind.Error.Mismatch(deployment.crates, deployment.bales)))

  test("on the dynamic arm, a quantity converts to a measure of its kind and not another"):
    val lines = deployment.lines
    assertEquals(lines(0).in(deployment.crate.dynamic), Right(deployment.crate(48).dynamic))
    assertEquals(lines(2).in(deployment.crate24.dynamic), Left(Kind.Error.Mismatch(deployment.bales, deployment.crates)))
    assertEquals(Quantity.in(lines(1), deployment.crate24.dynamic), Right(deployment.crate24(Ratio(1, 8)).dynamic))
    assertEquals(Quantity.in(Kilogram(1).dynamic, Litre.dynamic), Left(Kind.Error.Mismatch(Kind.Mass, Kind.Volume)))

  test("a dynamic quantity re-enters its static kind and no other"):
    assertEquals(Kilogram(2).dynamic.in[Kind.Mass], Some(Kilogram(2)))
    assertEquals(Kilogram(2).dynamic.in[Kind.Length], None)
    assertEquals(deployment.lines(0).in[deployment.crates.type], Some(deployment.crate24(2)))
    assertEquals(deployment.lines(2).in[deployment.crates.type], None)

  test("a deployment's own kind composes with the whole algebra"):
    val sack = Measure(deployment.sacks, "sack50", 50)
    val small = Measure(deployment.sacks, "sack25", 25)
    assertEquals(sack(2).base, Ratio(100))
    assertEquals(sack(1) + small(3), sack(Ratio(5, 2)))
    assert(small(2) =~ sack(1))

  property("a quantity converted to another measure of its kind and back is the same quantity"):
    forAll(generators.massQuantity, generators.mass) { (q, m) =>
      assertEquals(q.in(m).in(q.measure), q)
      assert(q.in(m) =~ q)
    }

  property("addition commutes in magnitude, and subtracting what was added restores the quantity"):
    forAll(generators.massQuantity, generators.massQuantity) { (a, b) =>
      assert((a + b) =~ (b + a))
      assertEquals((a + b) - b, a)
      assertEquals((a + b).measure, a.measure)
    }

  property("the order of quantities agrees with their equivalence"):
    forAll(generators.massQuantity, generators.massQuantity) { (a, b) =>
      assertEquals(Ordering[Quantity[Kind.Mass]].compare(a, b) == 0, a =~ b)
      assertEquals(a < b, b > a)
      assertEquals(a <= b, !(a > b))
    }

  property("the dynamic arm agrees with the static arm over one kind"):
    forAll(generators.massQuantity, generators.massQuantity) { (a, b) =>
      assertEquals(a.dynamic + b.dynamic, Right((a + b).dynamic))
      assertEquals(a.dynamic - b.dynamic, Right((a - b).dynamic))
      assertEquals(a.dynamic.in(b.measure.dynamic), Right(a.in(b.measure).dynamic))
    }
end QuantitySuite
