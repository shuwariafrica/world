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
import world.quantity.*
import world.quantity.Measure.*

import munit.ScalaCheckSuite

import consumer.diagnostics.refuses
import org.scalacheck.Prop.forAll

class CodesSuite extends ScalaCheckSuite:

  private def list(rows: (String, Measure[Kind])*): Codes = Codes.of(rows*).fold(e => fail(e.issues.toString), identity)

  private def fiscal: Codes = list("KG" -> Kilogram.dynamic, "U" -> Each.dynamic, "L" -> Litre.dynamic)

  // A tax portal's quantity codes, where several codes name the one measure a piece is.
  private def portal: Vector[(String, Measure[Kind])] =
    Vector("NOS" -> Each.dynamic, "PCS" -> Each.dynamic, "UNT" -> Each.dynamic, "KGS" -> Kilogram.dynamic, "DOZ" -> Dozen.dynamic)

  test("an authority's list reads each of its codes to its measure, across kinds"):
    assertEquals(fiscal.at("KG"), Some(Kilogram.dynamic))
    assertEquals(fiscal.at("U"), Some(Each.dynamic))
    assertEquals(fiscal.at("L"), Some(Litre.dynamic))
    assertEquals(fiscal.at("U").flatMap(_.in[Kind.Count]).map(_(3) =~ Dozen(Ratio(1, 4))), Some(true))

  test("an authority's list writes each measure it holds as its code"):
    assertEquals(fiscal.code(Kilogram), Some("KG"))
    assertEquals(fiscal.code(Litre), Some("L"))
    assertEquals(fiscal.code(Each.dynamic), Some("U"))

  test("a measure listed under several codes reads from each and is written as the first"):
    val codes = list(portal*)
    assertEquals(codes.at("NOS"), Some(Each.dynamic))
    assertEquals(codes.at("PCS"), Some(Each.dynamic))
    assertEquals(codes.at("UNT"), Some(Each.dynamic))
    assertEquals(codes.code(Each), Some("NOS"))
    assertEquals(codes.code(Dozen), Some("DOZ"))

  test("a deployment's list adds its own measures to an authority's codes"):
    val box = Measure(Kind.Count, "box12", 12)
    val codes = list((portal :+ ("BOX" -> box.dynamic))*)
    assertEquals(codes.at("BOX"), Some(box.dynamic))
    assertEquals(codes.code(box), Some("BOX"))
    assertEquals(codes.at("KGS"), Some(Kilogram.dynamic))
    assertEquals(codes.at("BOX").flatMap(_.in[Kind.Count]).map(b => b(2) =~ Dozen(2)), Some(true))

  test("a measure the list does not hold has no code, and a code it does not list names no measure"):
    assertEquals(fiscal.code(Gram), None)
    assertEquals(fiscal.code(Kibibyte), None)
    assertEquals(fiscal.at("KGM"), None)
    assertEquals(fiscal.at(""), None)

  test("a line in a measure the list lacks is written by re-expressing it in a measure the list holds"):
    val line = Gram(1250).in(Kilogram)
    assertEquals(fiscal.code(line.measure), Some("KG"))
    assertEquals(line.amount, Ratio(5, 4))

  test("a measure read from data with a listed measure's parts is written as that measure's code"):
    assertEquals(Measure.of(Kind.Mass, "kg", Ratio.One).map(fiscal.code(_)), Right(Some("KG")))
    assertEquals(Measure.of(Kind.Mass, "kilo", Ratio.One).map(fiscal.code(_)), Right(None))

  test("a code is matched exactly as the list writes it"):
    assertEquals(fiscal.at("kg"), None)
    assertEquals(fiscal.at("Kg"), None)
    assertEquals(fiscal.at("u"), None)
    assertEquals(fiscal.at("KG "), None)
    assertEquals(fiscal.at("KG"), Some(Kilogram.dynamic))

  test("the companion's lookups read as the extensions do"):
    assertEquals(Codes.at(fiscal, "U"), Some(Each.dynamic))
    assertEquals(Codes.code(fiscal, Kilogram), Some("KG"))
    assertEquals(Codes.at(fiscal, "X"), None)
    assertEquals(Codes.code(fiscal, Gram), None)

  test("a list keeps its rows as given, and two lists of the same rows are one list"):
    assertEquals(list(portal*).rows, portal)
    assertEquals(list(portal*), list(portal*))
    assertEquals(Codes.of().map(_.rows), Right(Vector.empty))

  test("a list's rows are refused with every issue at once, each by its row"):
    assertEquals
      (
        Codes.of("" -> Each.dynamic, "NOS" -> Each.dynamic, " KGS" -> Gram.dynamic, "NOS" -> Gram.dynamic, "GMS" -> Gram.dynamic),
        Left(Measure.Error.Rows(Vector(Measure.Error.Code(0), Measure.Error.Code(2), Measure.Error.Repeated(3))))
      )

  test("a code padded with any white space or a control character is refused at its row"):
    assertEquals
      (
        Codes.of
          ("KG\u00A0" -> Kilogram.dynamic,
           "\u2003U" -> Each.dynamic,
           "\u0007L" -> Litre.dynamic,
           "\tBX" -> Each.dynamic,
           "L" -> Litre.dynamic),
        Left(Measure.Error.Rows(Vector(Measure.Error.Code(0), Measure.Error.Code(1), Measure.Error.Code(2), Measure.Error.Code(3))))
      )

  test("a list repeating one of its authority's codes is refused at that row"):
    assertEquals(Codes.of((portal :+ ("PCS" -> Dozen.dynamic))*), Left(Measure.Error.Rows(Vector(Measure.Error.Repeated(portal.size)))))

  test("a refused padded code is no earlier listing of its unpadded form"):
    assertEquals(Codes.of(" U" -> Each.dynamic, "U" -> Each.dynamic), Left(Measure.Error.Rows(Vector(Measure.Error.Code(0)))))

  test("the one door from a code to a measure is a list"):
    refuses(typeCheckErrors("""world.quantity.Measure.from("KG")"""), "value from is not a member of object world.quantity.Measure")
    refuses(typeCheckErrors("world.quantity.Measure.Kilogram.code"), "value code is not a member of world.quantity.Measure")

  property("a list is refused with exactly its padded and repeated rows, else reads every code and writes each measure's first"):
    val padded = Set("", " U", "KG ", "\u00A0L", "\tBX")
    forAll(generators.rows) { rows =>
      val expected = rows.indices.foldLeft(Vector.empty[Measure.Error.Issue]) { (found, i) =>
        val code = rows(i)._1
        if padded.contains(code) then found :+ Measure.Error.Code(i)
        else if rows.take(i).exists(_._1 == code) then found :+ Measure.Error.Repeated(i)
        else found
      }
      Codes.of(rows*) match
        case Left(Measure.Error.Rows(issues)) => assertEquals(issues, expected, rows)
        case Right(codes)                     =>
          assertEquals(expected, Vector.empty, rows)
          rows.foreach((code, m) => assertEquals(codes.at(code), Some(m), rows))
          rows.foreach((_, m) => assertEquals(codes.code(m), rows.find(_._2 == m).map(_._1), rows))
    }
end CodesSuite
