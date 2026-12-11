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

import world.Ratio
import world.Undefined
import world.quantity.*
import world.quantity.Measure.*

import munit.ScalaCheckSuite

import consumer.diagnostics.refuses
import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class ConversionSuite extends ScalaCheckSuite:

  private def declared[A <: Kind, B <: Kind](from: Quantity[A], to: Quantity[B]): Conversion[A, B] =
    Conversion.of(from, to).fold(e => fail(e.getMessage), identity)

  test("a supplier's kilograms become the shelf's pieces at the product's own rate"):
    val pieces = declared(Kilogram(5), Each(3))
    assert(Kilogram(BigDecimal("7.5")).via(pieces) =~ Each(Ratio(9, 2)))
    assertEquals(Kilogram(50).via(declared(Kilogram(2), Each(1))), Each(25))

  test("a conversion applies from any measure of its source kind, into its declared target measure"):
    val packs = declared(Kilogram(2), Each(1))
    assertEquals(Tonne(1).via(packs), Each(500))
    assertEquals(Gram(500).via(packs), Each(Ratio(1, 4)))
    assertEquals(Kilogram(18).via(declared(Kilogram(6), Dozen(1))), Dozen(3))

  test("a conversion stated in other measures states the same rate"):
    assertEquals(declared(Gram(5000), Dozen(Ratio(1, 4))).factor, declared(Kilogram(5), Each(3)).factor)
    assertEquals(Conversion.of(Kilogram(5), Each(3)), Conversion.of(Kilogram(10), Each(6)))

  test("the declared conversion inverts"):
    val pieces = declared(Kilogram(5), Each(3))
    val back = pieces.inverse.fold(e => fail(e.getMessage), identity)
    assert(Each(3).via(back) =~ Kilogram(5))
    assertEquals(Each(6).via(back), Kilogram(10))
    assertEquals((back.source, back.target), (Each, Kilogram))

  test("a conversion from a zero quantity is undefined, and one to a zero quantity has no inverse"):
    assertEquals(Conversion.of(Kilogram(0), Each(3)), Left(Undefined))
    assertEquals(Conversion.of(Kilogram(5), Each(0)).flatMap(_.inverse), Left(Undefined))

  test("the companion applies a conversion as the extension does"):
    val pieces = declared(Kilogram(5), Each(3))
    assertEquals(Quantity.via(Kilogram(10), pieces), Each(6))

  test("a conversion converts only from its source kind"):
    refuses
      (
        typeCheckErrors
          ("world.quantity.Measure.Litre(1).via(world.quantity.Conversion.of(world.quantity.Measure.Kilogram(5), world.quantity.Measure.Each(3)).toOption.get)"),
        "Required: world.quantity.Conversion[(world.quantity.Kind.Volume"
      )

  property("a quantity converted through a declared rate and back is the same magnitude"):
    forAll(generators.massQuantity, Gen.choose(1, 100000), Gen.choose(1, 100000)) { (q, k, n) =>
      val there = declared(Kilogram(k), Each(n))
      val back = there.inverse.fold(e => fail(e.getMessage), identity)
      assert(q.via(there).via(back) =~ q)
      assertEquals((q.base * n) / k, Right(q.via(there).base))
    }
end ConversionSuite
