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

import scala.compiletime.testing.Error
import scala.compiletime.testing.typeCheckErrors

import munit.FunSuite

import boilerplate.ErrorTest
import boilerplate.TypedError

// The refusals of the rules concepts ride boilerplate's typed effect channels, and their doors share
// one construction vocabulary.
class RulesSurfaceSuite extends FunSuite:

  private def refused(errors: List[Error], expected: String): Unit =
    assert(errors.exists(_.message.contains(expected)), errors.map(_.message).mkString("\n"))

  private val roots: Vector[(String, ErrorTest[?], Throwable)] = Vector
    (
      ("Matter", summon[ErrorTest[Matter.Error]], Matter.Error.Name),
      ("Authority", summon[ErrorTest[Authority.Error]], Authority.Error.Name),
      ("Scheme", summon[ErrorTest[Scheme.Error]], Scheme.Error.Check(0)),
      ("Effective", summon[ErrorTest[Effective.Error]], Effective.Error.Empty),
      ("Hierarchy", summon[ErrorTest[Hierarchy.Error]], Hierarchy.Error.Empty),
      ("Place", summon[ErrorTest[Place.Error]], Place.Error.Level),
      ("Places", summon[ErrorTest[Places.Error]], Places.Error.Rows(Vector.empty)),
      ("Classification.Category", summon[ErrorTest[Classification.Category.Error]], Classification.Category.Error.Name),
      ("Undefined", summon[ErrorTest[Undefined]], Undefined)
    )

  test("every rules concept's root is a TypedError that catches its own refusal and no other root's"):
    val typed = summon[ErrorTest[TypedError]]
    roots.foreach((name, test, arm) => assert(test.test(arm) && typed.test(arm), name))
    for
      (a, test, _) <- roots
      (b, _, arm) <- roots
      if a != b
    do assert(!test.test(arm), s"$a catches $b's refusal")

  test("every door family is a named sealed type a test derives for, holding its members and no outsider"):
    val families: Vector[(ErrorTest[?], Throwable, Throwable)] = Vector
      (
        (summon[ErrorTest[Scheme.Error.Invalid]], Scheme.Error.Checksum, Scheme.Error.Rows),
        (summon[ErrorTest[Scheme.Error.Invalid]], Scheme.Error.Code, Scheme.Error.Unwritable),
        (summon[ErrorTest[Scheme.Error.Rules]], Scheme.Error.Rows, Scheme.Error.Checksum),
        (summon[ErrorTest[Scheme.Error.Rules]], Scheme.Error.Segment(1), Scheme.Error.Key),
        (summon[ErrorTest[Scheme.Error.Completion]], Scheme.Error.Uncomputable, Scheme.Error.Checksum),
        (summon[ErrorTest[Scheme.Error.Completion]], Scheme.Error.Key, Scheme.Error.Code),
        (summon[ErrorTest[Places.Error.Issue]], Places.Error.Within(0), Places.Error.Rows(Vector.empty))
      )
    families.foreach
      ((test, member, outsider) => assert(test.test(member) && !test.test(outsider), s"${member.getMessage} / ${outsider.getMessage}"))

  test("a refusal is a value with no stack trace, its message the constraint it names"):
    roots.foreach((name, _, arm) => assert(arm.getStackTrace.isEmpty && arm.getMessage.nonEmpty, name))
    assertEquals(Scheme.Error.Unwritable.getMessage, "no check the form can write completes the body")
    assertEquals(Places.Error.Dangling(3, Date(2024, 1, 1)).getMessage, "a parent with no placement in force")

  test("a door's channel names exactly what it can refuse"):
    assertEquals
      (typeCheckErrors("val e: Either[world.Scheme.Error.Invalid, String] = Left(world.Scheme.Error.Checksum)").map(_.message), Nil)
    refused(typeCheckErrors("val e: Either[world.Scheme.Error.Invalid, String] = Left(world.Scheme.Error.Unwritable)"), "Required:")
    refused(typeCheckErrors("val e: Either[world.Scheme.Error.Completion, String] = Left(world.Scheme.Error.Checksum)"), "Required:")
    assertEquals
      (
        typeCheckErrors
          (
            "val e: Either[world.Place.Error.Level | world.Scheme.Error.Invalid, world.Place] = " +
              "world.Place.parse(world.ISO3166.Codes, \"territory\", \"KE\")")
          .map(_.message),
        Nil
      )

  test("a total builder is apply, and the names the vocabulary retired are gone"):
    assertEquals(typeCheckErrors("world.Classified[Int](world.Classification.None)").map(_.message), Nil)
    refused(typeCheckErrors("world.Classified.of[Int](world.Classification.None)"), "value of is not a member of object world.Classified")
    refused(typeCheckErrors("world.Authority.declared(\"x\")"), "value declared is not a member of object world.Authority")

  test("at reads a register at a key, and the register has no second verb for it"):
    assertEquals(typeCheckErrors("(s: world.Schemes, j: world.Jurisdiction) => s.at(j)").map(_.message), Nil)
    refused(typeCheckErrors("(s: world.Schemes, j: world.Jurisdiction) => s.in(j)"), "value in is not a member of world.Schemes")

  test("a data subject's request is a Request, the one Kind being the kind of quantity"):
    assertEquals(typeCheckErrors("world.Statutory.Response.Request.Access").map(_.message), Nil)
    refused(typeCheckErrors("world.Statutory.Response.Kind.Access"), "value Kind is not a member of object world.Statutory.Response")
end RulesSurfaceSuite
