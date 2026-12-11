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

import world.Undefined
import world.quantity.*

import munit.FunSuite

import boilerplate.ErrorTest
import consumer.diagnostics.refuses

class RefusalSuite extends FunSuite:

  private val roots: Vector[(String, ErrorTest[?], Vector[Throwable])] = Vector
    (
      (
        "Kind",
        summon[ErrorTest[Kind.Error]],
        Vector(Kind.Error.Name, Kind.Error.Shipped, Kind.Error.Unknown, Kind.Error.Mismatch(Kind.Mass, Kind.Area))
      ),
      (
        "Measure",
        summon[ErrorTest[Measure.Error]],
        Vector
          (Measure.Error.Symbol, Measure.Error.Factor, Measure.Error.Rows(Vector.empty), Measure.Error.Code(0), Measure.Error.Repeated(1))
      ),
      ("Quantity", summon[ErrorTest[Quantity.Error]], Vector(Quantity.Error.Fractional, Quantity.Error.Outside)),
      ("Undefined", summon[ErrorTest[Undefined]], Vector(Undefined))
    )

  test("each refusal root catches its own refusals and no other root's"):
    roots.foreach((name, catches, arms) => arms.foreach(arm => assert(catches.test(arm), s"$name: ${arm.toString}")))
    for
      (name, catches, _) <- roots
      (other, _, arms) <- roots
      if name != other
      arm <- arms
    do assert(!catches.test(arm), s"$name caught $other's ${arm.toString}")

  test("a refusal is a value with no stack trace, its message the constraint"):
    roots.flatMap(_._3).foreach { arm =>
      assertEquals(arm.getStackTrace.length, 0, arm)
      assert(arm.getMessage.nonEmpty, arm)
    }

  test("minting's refusals are a family of their own, apart from a lookup's and a mismatch"):
    val invalid = summon[ErrorTest[Kind.Error.Invalid]]
    assert(invalid.test(Kind.Error.Name))
    assert(invalid.test(Kind.Error.Shipped))
    assert(!invalid.test(Kind.Error.Unknown))
    assert(!invalid.test(Kind.Error.Mismatch(Kind.Mass, Kind.Area)))

  test("a code list's row issues are a family of their own, apart from the refusal that carries them"):
    val issue = summon[ErrorTest[Measure.Error.Issue]]
    assert(issue.test(Measure.Error.Code(3)))
    assert(issue.test(Measure.Error.Repeated(3)))
    assert(!issue.test(Measure.Error.Rows(Vector(Measure.Error.Code(3)))))
    assert(!issue.test(Measure.Error.Factor))

  test("each door names exactly what it can refuse"):
    assert(typeChecks("val e: Either[world.quantity.Kind.Error.Invalid, world.quantity.Kind] = world.quantity.Kind.of(\"crates\")"))
    assert(typeChecks("val e: Either[world.quantity.Kind.Error.Unknown, world.quantity.Kind] = world.quantity.Kind.from(\"mass\")"))
    assert
      (
        typeChecks
          ("val e: Either[world.quantity.Measure.Error.Symbol | world.quantity.Measure.Error.Factor, world.quantity.Measure[world.quantity.Kind.Mass.type]] = " +
            "world.quantity.Measure.of(world.quantity.Kind.Mass, \"kg\", world.Ratio.One)"))
    assert
      (typeChecks
        ("val e: Either[world.quantity.Measure.Error.Rows, world.quantity.Measure.Codes] = world.quantity.Measure.Codes.of(\"U\" -> world.quantity.Measure.Each.dynamic)"))
    refuses
      (
        typeCheckErrors("val e: Either[world.quantity.Kind.Error.Invalid, world.quantity.Kind] = world.quantity.Kind.from(\"mass\")"),
        "world.quantity.Kind.Error.Unknown"
      )
end RefusalSuite
