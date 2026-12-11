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
import world.quantity.*

import munit.ScalaCheckSuite

import consumer.diagnostics.refuses
import org.scalacheck.Prop.forAll

class KindSuite extends ScalaCheckSuite:

  test("a row naming a shipped kind reaches the shipped value, its ASCII letters read in either case"):
    assertEquals(Kind.from("mass"), Right(Kind.Mass))
    assertEquals(Kind.from("data"), Right(Kind.Data))
    assertEquals(Kind.from("Mass"), Right(Kind.Mass))
    assertEquals(Kind.from("MASS"), Right(Kind.Mass))
    assertEquals(Kind.from("DURATION"), Right(Kind.Duration))
    Kind.all.foreach(k => assertEquals(Kind.from(k.name), Right(k), k.name))

  // The long s, the dotless i and the dotted capital I: Java's case-insensitive comparison folds each
  // onto an ASCII letter of a shipped name.
  test("a spelling that matches a shipped name only beyond ASCII case is no shipped kind's"):
    assertEquals(Kind.from("ma\u017Fs"), Left(Kind.Error.Unknown))
    assertEquals(Kind.from("durat\u0131on"), Left(Kind.Error.Unknown))
    assertEquals(Kind.from("DURAT\u0130ON"), Left(Kind.Error.Unknown))
    assertEquals(Kind.of("ma\u017Fs").map(_.name), Right("ma\u017Fs"))
    assertEquals(Kind.of("DURAT\u0130ON").map(_.name), Right("DURAT\u0130ON"))

  test("a name no shipped kind has is unknown to the shipped kinds"):
    assertEquals(Kind.from("crates"), Left(Kind.Error.Unknown))
    assertEquals(Kind.from(""), Left(Kind.Error.Unknown))
    assertEquals(Kind.from(" mass"), Left(Kind.Error.Unknown))

  test("minting refuses a shipped kind's name in either ASCII case, an empty name and a padded one"):
    assertEquals(Kind.of("Mass"), Left(Kind.Error.Shipped))
    assertEquals(Kind.of("MASS"), Left(Kind.Error.Shipped))
    assertEquals(Kind.of("energy"), Left(Kind.Error.Shipped))
    assertEquals(Kind.of(""), Left(Kind.Error.Name))
    assertEquals(Kind.of("crates "), Left(Kind.Error.Name))
    assertEquals(Kind.of("\tcrates"), Left(Kind.Error.Name))
    assertEquals(Kind.of(" "), Left(Kind.Error.Name))
    assertEquals(Kind.of("crates\u200B"), Left(Kind.Error.Name))

  test("minting refuses a name padded with a no-break space or a control character, and takes it unpadded"):
    assertEquals(Kind.of("crates\u00A0"), Left(Kind.Error.Name))
    assertEquals(Kind.of("\u00A0crates"), Left(Kind.Error.Name))
    assertEquals(Kind.of("crates\u0007"), Left(Kind.Error.Name))
    assertEquals(Kind.of("\u0000crates"), Left(Kind.Error.Name))
    assertEquals(Kind.of("crates"), Right(deployment.crates))
    assertEquals(Kind.of("bales\u00A0of cotton").map(_.name), Right("bales\u00A0of cotton"))

  test("a kind literal padded with a no-break space or a control character does not compile"):
    refuses
      (
        typeCheckErrors("world.quantity.Kind(\"sacks\\u00A0\")"),
        "a kind's name is empty or padded with white space, a control or a character that shows as nothing"
      )
    refuses
      (
        typeCheckErrors("world.quantity.Kind(\"\\u0007sacks\")"),
        "a kind's name is empty or padded with white space, a control or a character that shows as nothing"
      )
    assert(typeChecks("world.quantity.Kind(\"sacks\")"))

  test("a deployment's own kind mints from data, its inner spaces kept"):
    assertEquals(Kind.of("bales of cotton").map(_.name), Right("bales of cotton"))
    assertEquals(Kind.of("crates").map(_.toString), Right("crates"))

  test("a kind is a value: read twice, or written at two sites, it is one kind"):
    assertEquals(Kind.of("crates"), Right(deployment.crates))
    assertEquals(Kind.of("bales").toOption, Some(deployment.bales))
    assertEquals(Kind("sacks"), deployment.sacks)
    assertEquals(Kind.of("sacks"), Right(Kind("sacks")))
    assertEquals(Kind.of("crates").map(_.hashCode), Right(deployment.crates.hashCode))
    assertNotEquals(deployment.crates, deployment.bales)

  test("a kind read again meets the first reading on the dynamic arm, and another kind does not"):
    val again = Kind.of("crates").fold(e => fail(e.getMessage), identity)
    val crate = Measure.of(again, "crate", Ratio.One).fold(e => fail(e.getMessage), identity)
    assertEquals((crate(2).dynamic + deployment.crate(3).dynamic).map(_.base), Right(Ratio(5)))
    assertEquals(crate(2).dynamic + deployment.bale(1).dynamic, Left(Kind.Error.Mismatch(deployment.crates, deployment.bales)))

  test("a kind literal compiles for a constant name and is the value that name mints"):
    assert(typeChecks("""world.quantity.Kind("pallets")"""))
    assertEquals(Kind("pallets"), Kind.of("pallets").fold(e => fail(e.getMessage), identity))

  test("a kind literal naming a shipped kind, an empty name or a padded one does not compile"):
    refuses(typeCheckErrors("""world.quantity.Kind("mass")"""), "invalid kind \"mass\": the name is a shipped kind's")
    refuses(typeCheckErrors("""world.quantity.Kind("Area")"""), "invalid kind \"Area\": the name is a shipped kind's")
    refuses
      (typeCheckErrors("""world.quantity.Kind("")"""),
       "a kind's name is empty or padded with white space, a control or a character that shows as nothing")
    refuses
      (
        typeCheckErrors("""world.quantity.Kind(" sacks")"""),
        "a kind's name is empty or padded with white space, a control or a character that shows as nothing"
      )

  test("a kind literal over a name known only at run time is directed to the data door"):
    refuses
      (typeCheckErrors("""{ def name = "sacks"; world.quantity.Kind(name) }"""),
       "Kind literals must be constant; use Kind.of for runtime input")

  test("a kind read from data and held in a stable val indexes quantities as a shipped kind does"):
    assertEquals((deployment.crate24(1) + deployment.crate(24)).amount, Ratio(2))
    assert(typeChecks("consumer.deployment.crate24(1) + consumer.deployment.crate(1)"))
    refuses(typeCheckErrors("consumer.deployment.crate24(1) + consumer.deployment.bale(1)"), "Required: world.quantity.Quantity[")

  test("no measure is indexed by a union of kinds"):
    refuses
      (
        typeCheckErrors
          ("val m: world.quantity.Measure[world.quantity.Kind.Mass | world.quantity.Kind.Length] = world.quantity.Measure.Kilogram"),
        "Required: world.quantity.Measure[world.quantity.Kind.Mass | world.quantity.Kind.Length]"
      )
    assert(typeChecks("val m: world.quantity.Measure[world.quantity.Kind.Mass] = world.quantity.Measure.Kilogram"))

  test("a measure is built only through its doors, never by its constructor"):
    refuses
      (
        typeCheckErrors
          ("new world.quantity.Measure[world.quantity.Kind.Mass | world.quantity.Kind.Length](world.quantity.Kind.Mass, \"x\", world.Ratio.One)"),
        "private[quantity] constructor Measure"
      )

  test("quantities drawn from measures of different kinds never add statically, under inference either"):
    refuses
      (
        typeCheckErrors("val ms = List(world.quantity.Measure.Kilogram, world.quantity.Measure.Metre); ms(0)(1) + ms(1)(1)"),
        "Required: world.quantity.Quantity["
      )
    assert(typeChecks("val ms = List(world.quantity.Measure.Kilogram, world.quantity.Measure.Gram); ms(0)(1) + ms(1)(1)"))
    refuses
      (
        typeCheckErrors
          (
            "def c = scala.util.Random.nextBoolean(); val a = if c then world.quantity.Measure.Kilogram else world.quantity.Measure.Metre; " +
              "val b = if c then world.quantity.Measure.Kilogram else world.quantity.Measure.Metre; a(1) + b(1)"),
        "Required: world.quantity.Quantity["
      )
    assert
      (
        typeChecks
          ("def c = scala.util.Random.nextBoolean(); val a = if c then world.quantity.Measure.Kilogram else world.quantity.Measure.Gram; " +
            "val b = if c then world.quantity.Measure.Kilogram else world.quantity.Measure.Gram; a(1) + b(1)"))

  property("minting refuses exactly the empty, the padded and the shipped names, and a minted kind reads back as itself"):
    forAll(generators.kindName) { n =>
      val padding = Set(' ', '\t', '\u00A0', '\u0007')
      val padded = n.isEmpty || padding.contains(n.head) || padding.contains(n.last)
      val shipped = Kind.all.exists(_.name == n.map(c => if c >= 'A' && c <= 'Z' then (c + 32).toChar else c))
      val expected = if padded then Left(Kind.Error.Name) else if shipped then Left(Kind.Error.Shipped) else Right(n)
      assertEquals(Kind.of(n).map(_.name), expected, n)
      assertEquals(Kind.of(n), Kind.of(n), n)
      assertEquals(Kind.from(n).isRight, shipped, n)
    }
end KindSuite
