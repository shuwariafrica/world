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

  test("the shipped categories carry the names the statutes list them by"):
    assertEquals
      (
        Vector
          (
            Category.Origin,
            Category.Politics,
            Category.Belief,
            Category.Union,
            Category.Genetic,
            Category.Biometric,
            Category.Health,
            Category.SexLife,
            Category.Orientation,
            Category.Sex,
            Category.Criminal,
            Category.Property,
            Category.Marital,
            Category.Family
          ).map(_.name).distinct.length,
        14
      )
    assertEquals(Category.Criminal.name, "criminal convictions and offences")
end ClassificationSuite
