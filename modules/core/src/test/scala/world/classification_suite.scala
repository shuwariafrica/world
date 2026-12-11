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

import world.Classification.Category

import munit.FunSuite

class ClassificationSuite extends FunSuite:

  private def refused(errors: List[Error], expected: String): Unit =
    assert(errors.exists(_.message.contains(expected)), errors.map(_.message).mkString("\n"))

  test("a record joins its fields: personal if any is, revealing every category any reveals"):
    assertEquals(Classification.None.and(Classification.personal()), Classification.personal())
    assertEquals(Classification.personal().and(Classification.None), Classification.personal())
    assertEquals(Classification.None.and(Classification.None), Classification.None)
    assertEquals
      (
        Classification.personal(Category.Health).and(Classification.personal(Category.Family)),
        Classification.personal(Category.Family, Category.Health)
      )
    assertEquals(Classification.personal(Category.Health).and(Classification.None), Classification.personal(Category.Health))
    assertEquals(Classification.None.and(Classification.personal(Category.Biometric)), Classification.personal(Category.Biometric))

  test("a patient record of a diagnosis, a ward and a spouse's name reveals health and family details"):
    val record = Classified[(String, String, String)]
      ("diagnosis" -> Classification.personal(Category.Health),
       "ward" -> Classification.None,
       "spouse" -> Classification.personal(Category.Family))
    assertEquals(record.classification, Classification.personal(Category.Health, Category.Family))
    assertEquals(record.fields.map(_._1), Vector("diagnosis", "ward", "spouse"))
    assertEquals(Classified[Int]().classification, Classification.None)

  test("the categories a value reveals are listed in the order they were named, joined ones after"):
    def listed(c: Classification): Vector[String] = c match
      case Classification.Personal(categories) => categories.toVector.map(_.name)
      case Classification.None                 => Vector.empty
    assertEquals(listed(Classification.personal(Category.Family, Category.Health, Category.Family)), Vector("family details", "health"))
    assertEquals
      (listed(Classification.personal(Category.Health).and(Classification.personal(Category.Origin))),
       Vector("health", "racial or ethnic origin"))

  test("a consumer's type joins with one line, uniform across its fields"):
    given Classified[Array[Byte]] = Classified(Classification.personal(Category.Biometric))
    assertEquals(summon[Classified[Array[Byte]]].classification, Classification.personal(Category.Biometric))
    assertEquals(summon[Classified[Array[Byte]]].fields, Vector.empty)

  test("a civil date, a moment and a timestamp are about no one"):
    assertEquals(summon[Classified[Date]].classification, Classification.None)
    assertEquals(summon[Classified[Date]].fields, Vector.empty)
    assertEquals(summon[Classified[Moment]].classification, Classification.None)
    assertEquals(summon[Classified[Stamp]].classification, Classification.None)

  test("a category written in source is the one its name reads, checked while compiling"):
    assertEquals(Category("health"), Category.Health)
    assertEquals(Category("financial information"), Category.of("financial information").toOption.get)
    assertEquals(Category("financial information").name, "financial information")

  test("a category literal that is padded or known only at run time does not compile"):
    refused(typeCheckErrors("world.Classification.Category(\" health\")"), "padded")
    refused(typeCheckErrors("world.Classification.Category(\"health\\u00A0\")"), "padded")
    refused(typeCheckErrors("{ val n = \"tribe\"; world.Classification.Category(n) }"), "Classification.Category.of")
    assertEquals(typeCheckErrors("world.Classification.Category(\"tribe\")").map(_.message), Nil)

  test("a category read from data is the shipped one of its name, and a padded or empty name makes none"):
    assertEquals(Category.of("health"), Right(Category.Health))
    assertEquals(Category.of("tribe").map(_.name), Right("tribe"))
    assertEquals(Category.of(" health"), Left(Category.Error.Name))
    assertEquals(Category.of("health\u00A0"), Left(Category.Error.Name))
    assertEquals(Category.of("health\u2007"), Left(Category.Error.Name))
    assertEquals(Category.of("\u0007health"), Left(Category.Error.Name))
    assertEquals(Category.of(""), Left(Category.Error.Name))

  // A zero width space, a byte order mark, a Hangul filler, a combining grapheme joiner and a tag letter each show as
  // nothing. A heart's emoji presentation selector, the cancel tag closing a subdivision flag and an ideographic
  // variation selector each end a name by closing the sequence before them; an Arabic number sign is seen.
  test("a name beginning or ending with a character that shows as nothing is refused, and one closing a sequence is not"):
    assertEquals(Category.of("health\u200B"), Left(Category.Error.Name))
    assertEquals(Authority.of("\uFEFFKenya Revenue Authority"), Left(Authority.Error.Name))
    assertEquals(Category.of("tribe\u3164"), Left(Category.Error.Name))
    assertEquals(Category.of("\u034Ftribe"), Left(Category.Error.Name))
    assertEquals(Category.of("tribe\uDB40\uDC61"), Left(Category.Error.Name))
    assertEquals(Category.of("\uDB40\uDC61tribe"), Left(Category.Error.Name))
    assertEquals(Category.of("\uFE0Ftribe"), Left(Category.Error.Name))
    val closed = Vector
      (
        "caring \u2764\uFE0F",
        "fan of \uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC73\uDB40\uDC63\uDB40\uDC74\uDB40\uDC7F",
        "tribe \u845B\uDB40\uDD00",
        "\u0600number"
      )
    closed.foreach(name => assertEquals(Category.of(name).map(_.name), Right(name), name))

  // Each case reads a name through the category door; `name` is accepted where it is read back whole.
  private def accepted(name: String): Unit = assertEquals(Category.of(name).map(_.name), Right(name), name)
  private def refused(name: String): Unit = assertEquals(Category.of(name), Left(Category.Error.Name), name)

  test("a closing character hides nothing before it and closes nothing alone"):
    refused("health\u200B\uFE0F")
    refused("\uFE0F")
    refused("\uDB40\uDC7F")
    refused("health\uDB40\uDC7F")
    accepted("caring \u2764\uFE0F")

  // A Latin letter has no emoji or standardized variant, and an ideographic variation selector varies only a unified
  // ideograph; a Mongolian free variation selector closes the form StandardizedVariants.txt lists for its letter.
  test("a variation selector closes only a sequence Unicode defines"):
    refused("Acme\uFE0F")
    refused("tribe a\uDB40\uDD00")
    refused("\u2764\uFE0F\uFE0F")
    accepted("tribe \u845B\uDB40\uDD00")
    accepted("tribe \u1820\u180B")

  // The black flag's tag sequences spell England, Scotland and Wales alone among the RGI emoji.
  test("tag characters close only an RGI emoji tag sequence after its base"):
    refused("\uD83C\uDFF4\uDB40\uDC75\uDB40\uDC73\uDB40\uDC63\uDB40\uDC61\uDB40\uDC7F")
    refused("A\uDB40\uDC67\uDB40\uDC62\uDB40\uDC73\uDB40\uDC63\uDB40\uDC74\uDB40\uDC7F")
    refused("\uD83C\uDFF4\uDB40\uDC7F")
    accepted("\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC77\uDB40\uDC6C\uDB40\uDC73\uDB40\uDC7F")

  test("a name holding a surrogate that pairs with none is refused wherever it stands"):
    refused("\uD800tribe")
    refused("tribe\uDC00")
    refused("tri\uD800be")
    refused("tri\uDC00be")
    accepted("\uD83D\uDE00 tribe")
    accepted("tribe \uD83D\uDE00")

  test("the shipped categories carry the names the statutes list them by"):
    val named = Vector
      (
        Category.Origin -> "racial or ethnic origin",
        Category.Politics -> "political opinions",
        Category.Belief -> "religious or philosophical beliefs",
        Category.Union -> "trade union membership",
        Category.Genetic -> "genetic data",
        Category.Biometric -> "biometric data",
        Category.Health -> "health",
        Category.SexLife -> "sex life",
        Category.Orientation -> "sexual orientation",
        Category.Sex -> "sex",
        Category.Criminal -> "criminal convictions and offences",
        Category.Property -> "property details",
        Category.Marital -> "marital status",
        Category.Family -> "family details"
      )
    named.foreach((category, name) => assertEquals(category.name, name))
end ClassificationSuite
