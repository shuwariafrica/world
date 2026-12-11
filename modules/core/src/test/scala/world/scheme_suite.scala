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
import scala.util.Try

import world.rulesFixtures.*
import world.rulesGenerators.*

import munit.ScalaCheckSuite

import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class SchemeSuite extends ScalaCheckSuite:

  private def refused(errors: List[Error], expected: String): Unit =
    assert(errors.exists(_.message.contains(expected)), errors.map(_.message).mkString("\n"))

  private val preserve = Scheme.Normalisation("", Scheme.Fold.Preserve)

  private def rowsOf(label: String, rules: Scheme.Rules): Scheme[Product.Item, ?] =
    val issuer = Authority.of(label).fold(e => fail(e.getMessage), identity)
    Scheme.of(issuer, Product.Item, label, rules).fold(e => fail(e.getMessage), identity)

  private def single(mask: Vector[Scheme.Segment], check: Scheme.Check): Scheme.Rules = Scheme.Rules(preserve, mask, check)

  private val lei = rowsOf
    (
      "Global Legal Entity Identifier Foundation",
      Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Upper),
          Vector(Scheme.Segment.Run("0-9A-Z", 18, 18), Scheme.Segment.Run("0-9", 2, 2)),
          Scheme.Check.Mod97(Scheme.Anchor.Right)
        )
    )

  private val creditorReference = rowsOf
    (
      "creditor reference",
      Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Upper),
          Vector(Scheme.Segment.Text("RF"), Scheme.Segment.Number(2, 2, 98), Scheme.Segment.Run("0-9A-Z", 1, 21)),
          Scheme.Check.Mod97(Scheme.Anchor.Left)
        )
    )

  test("each tier of a refusal is reached and named: characters, length, structure, check, key and code"):
    assertEquals(KRA.PIN.parse("A12345678*B"), Left(Scheme.Error.Characters))
    assertEquals(KRA.PIN.parse("A12345678B"), Left(Scheme.Error.Length))
    assertEquals(KRA.PIN.parse("Z123456789B"), Left(Scheme.Error.Mask))
    assertEquals(SARS.IncomeTax.parse("0001339051"), Left(Scheme.Error.Checksum))
    assertEquals(EU.VAT.parse("ZZ12345"), Left(Scheme.Error.Key))
    assertEquals(MPS.Resident.parse("110105194912310021"), Left(Scheme.Error.Code))

  test("a control at either end of an identifier is outside its alphabet, refused by the character tier as within"):
    assertEquals(KRA.PIN.parse("A123456789B\n"), Left(Scheme.Error.Characters))
    assertEquals(KRA.PIN.parse("\tA123456789B"), Left(Scheme.Error.Characters))
    assertEquals(KRA.PIN.parse("A12345\r6789B"), Left(Scheme.Error.Characters))

  test("input is stripped of the scheme's separators wherever they stand and folded as the scheme says before it is read"):
    assertEquals(SWIFT.IBAN.parse(" gb29-nwbk 6016-1331 9268 19 ").map(_.value), Right("GB29NWBK60161331926819"))
    assertEquals(KENIC.Label.parse(" Safaricom ").map(_.value), Right("safaricom"))
    assertEquals
      (rowsOf("upper-case codes", single(Vector(Scheme.Segment.Run("A-Z", 3, 3)), Scheme.Check.None)).parse("abc"),
       Left(Scheme.Error.Characters))

  test("a literal is the canonical form parse reads, and a literal the check refuses fails the build"):
    assertEquals(SWIFT.IBAN("gb29 nwbk 6016 1331 9268 19"), SWIFT.IBAN.parse("GB29NWBK60161331926819").toOption.get)
    assertEquals(EU.VAT("DE136695976").value, "DE136695976")
    refused(typeCheckErrors("EU.VAT(\"DE136695977\")"), "the check fails: DE136695977")
    assertEquals(GS1.GTIN("4006381333931").value, "4006381333931")
    refused(typeCheckErrors("GS1.GTIN(\"4006381333937\")"), "the check fails: 4006381333937")
    assertEquals(GTBank.NUBAN("0000014570").value, "0000014570")
    refused(typeCheckErrors("GTBank.NUBAN(\"0000014571\")"), "the check fails: 0000014571")
    assertEquals(ISBN.Ten("0-8044-2957-X").value, "080442957X")
    assertEquals(DHA.ID("8001015009087").value, "8001015009087")

  test("a number segment holds its bounds, so an impossible month is refused whatever the check"):
    assert(DHA.ID.parse("8001015009087").isRight)
    assertEquals(DHA.ID.parse("8013015009082"), Left(Scheme.Error.Mask))
    assertEquals(DHA.ID.parse("8000015009088"), Left(Scheme.Error.Mask))
    assertEquals(DHA.ID.parse("8001015009086"), Left(Scheme.Error.Checksum))

  test("a keyed scheme reads each row by its own selector, and refuses a selector it lacks"):
    assertEquals(EU.VAT.parse("EL123456789").map(_.value.take(2)), Right("EL"))
    assertEquals(EU.VAT.parse("xi 1234 5678 9").map(_.value), Right("XI123456789"))
    assertEquals(SWIFT.IBAN.parse("DE89370400440532013000").map(_.value), Right("DE89370400440532013000"))
    assertEquals(SWIFT.IBAN.parse("XK051212012345678906").map(_.value), Right("XK051212012345678906"))
    assertEquals(SWIFT.IBAN.parse("ZZ051212012345678906"), Left(Scheme.Error.Key))

  test("Luhn reads its worked example and a card test number, and refuses a changed digit"):
    val luhnOnly = rowsOf("card numbers", single(Vector(Scheme.Segment.Run("0-9", 11, 19)), Scheme.Check.Luhn))
    assert(luhnOnly.parse("79927398713").isRight)
    assert(luhnOnly.parse("4111111111111111").isRight)
    assertEquals(luhnOnly.parse("79927398710"), Left(Scheme.Error.Checksum))
    assert(SARS.IncomeTax.parse("0001339050").isRight)
    assertEquals(SARS.IncomeTax.parse("4001339052"), Left(Scheme.Error.Mask))

  test("a weighted check reads the GRA TIN and both ISBNs, the second ending in X"):
    assert(GRA.TIN.parse("C0000803561").isRight)
    assertEquals(GRA.TIN.parse("C0000803562"), Left(Scheme.Error.Checksum))
    assertEquals(ISBN.Ten.parse("0-306-40615-2").map(_.value), Right("0306406152"))
    assertEquals(ISBN.Ten.parse("0-8044-2957-x").map(_.value), Right("080442957X"))
    assertEquals(ISBN.Ten.parse("0306406153"), Left(Scheme.Error.Checksum))

  test("ISO 7064 MOD 11,10 reads the standard's example and the German VAT row"):
    val hybrid = rowsOf("ISO 7064 MOD 11,10", single(Vector(Scheme.Segment.Run("0-9", 5, 5)), Scheme.Check.Mod1110))
    assert(hybrid.parse("07945").isRight)
    assertEquals(hybrid.parse("07946"), Left(Scheme.Error.Checksum))
    assertEquals(hybrid.of("0794").map(_.value), Right("07945"))
    assert(EU.VAT.parse("DE136695976").isRight)
    assertEquals(EU.VAT.parse("DE136695977"), Left(Scheme.Error.Checksum))

  test("ISO 7064 MOD 97-10 at the left reads ISO 13616's IBAN examples and refuses a changed check"):
    assert(SWIFT.IBAN.parse("GB29NWBK60161331926819").isRight)
    assertEquals(SWIFT.IBAN.parse("GB28NWBK60161331926819"), Left(Scheme.Error.Checksum))
    assertEquals(SWIFT.IBAN.parse("GB29NWBK60161331926818"), Left(Scheme.Error.Checksum))

  test("ISO 7064 MOD 97-10 at the right reads the standard's example and an LEI, its check over the whole string"):
    val worked = rowsOf
      ("ISO 7064 MOD 97-10",
       single(Vector(Scheme.Segment.Run("0-9", 3, 3), Scheme.Segment.Run("0-9", 2, 2)), Scheme.Check.Mod97(Scheme.Anchor.Right)))
    assertEquals(worked.of("794").map(_.value), Right("79444"))
    assert(worked.parse("79444").isRight)
    assert(lei.parse("213800KUD8LAJWSQ9D15").isRight)
    assertEquals(lei.parse("213800KUD8LAJWSQ9D16"), Left(Scheme.Error.Checksum))
    assertEquals(lei.of("213800KUD8LAJWSQ9D").map(_.value), Right("213800KUD8LAJWSQ9D15"))

  test("a cyclic check anchored at the right is GS1's, and one anchored at the left over a seed is the NUBAN's"):
    assert(GS1.GTIN.parse("5901234123457").isRight)
    assert(GS1.GTIN.parse("4006381333931").isRight)
    assertEquals(GS1.GTIN.parse("4006381333937"), Left(Scheme.Error.Checksum))
    assertEquals(GTBank.NUBAN.parse("0000014570").map(_.value), Right("0000014570"))
    assertEquals(GTBank.NUBAN.parse("0000014571"), Left(Scheme.Error.Checksum))
    // The same serial under another bank's code is another account's check.
    val zenith = rowsOf
      ("Zenith Bank",
       single(Vector(Scheme.Segment.Run("0-9", 10, 10)), Scheme.Check.Cyclic(Vector(3, 7, 3), 10, Scheme.Anchor.Left, "057")))
    assertEquals(zenith.of("000001457").map(_.value), Right("000001457" + nuban("057", "000001457")))
    assertNotEquals(nuban("057", "000001457"), nuban("058", "000001457"))

  test("a body whose check digit is zero completes with zero, in each family that offers digits"):
    assertEquals(SARS.IncomeTax.of("000133905").map(_.value), Right("0001339050"))
    assertEquals(EU.VAT.of("DE13669595").map(_.value), Right("DE136695950"))
    assertEquals(GS1.GTIN.of("400638133390").map(_.value), Right("4006381333900"))
    assertEquals(GTBank.NUBAN.of("000001457").map(_.value), Right("0000014570"))

  property("a GTIN body completes with GS1's published check digit, and the completed key reads back"):
    forAll(digits(12)) { body =>
      GS1.GTIN.of(body).map(_.value) == Right(body + gs1(body))
      && GS1.GTIN.of(body).toOption.flatMap(k => GS1.GTIN.parse(k.value).toOption) == GS1.GTIN.of(body).toOption
    }

  property("a NUBAN serial completes with the CBN's check over the bank's code and the serial"):
    forAll(digits(9))(serial => GTBank.NUBAN.of(serial).map(_.value) == Right(serial + nuban("058", serial)))

  property("a Luhn body completes with the published Luhn digit"):
    forAll(Gen.oneOf('0', '1', '2', '3', '9'), digits(8)) { (lead, serial) =>
      val body = s"$lead$serial"
      SARS.IncomeTax.of(body).map(_.value) == Right(body + luhn(body))
    }

  property("a MOD 11,10 body completes with ISO 7064's digit"):
    forAll(digits(8))(serial => EU.VAT.of("DE" + serial).map(_.value) == Right("DE" + serial + mod1110(serial)))

  property("an IBAN completes with ISO 7064 MOD 97-10's digits placed after its country"):
    forAll(Gen.listOfN(4, Gen.alphaUpperChar).map(_.mkString), digits(14)) { (bank, account) =>
      val bban = bank + account
      SWIFT.IBAN.of("GB" + bban).map(_.value) == Right("GB" + padded(mod97(bban + "GB00").toLong, 2) + bban)
    }

  property("an LEI completes with ISO 7064 MOD 97-10's digits over the whole string, at its end"):
    forAll(digits(14)) { serial =>
      val body = "5493" + serial
      lei.of(body).map(_.value) == Right(body + padded(mod97(body + "00").toLong, 2))
    }

  test("ISO 13616's examples complete from their bodies with the check after the country"):
    assertEquals(SWIFT.IBAN.of("GBNWBK60161331926819").map(_.value), Right("GB29NWBK60161331926819"))
    assertEquals(SWIFT.IBAN.of("XK1212012345678906").map(_.value), Right("XK051212012345678906"))
    assertEquals(SWIFT.IBAN.of("DE370400440532013000").map(_.value), Right("DE89370400440532013000"))
    assertEquals(SWIFT.IBAN.of("ZZ1212012345678906"), Left(Scheme.Error.Key))

  test("ISO 11649's reference completes and reads, its check 98 less the remainder and never 00, 01 or 99"):
    assertEquals(creditorReference.parse("RF71 2348 231").map(_.value), Right("RF712348231"))
    assertEquals(creditorReference.of("RF2348231").map(_.value), Right("RF712348231"))
    assertEquals(creditorReference.of("RF539007547034").map(_.value), Right("RF18539007547034"))
    assertEquals(creditorReference.of("RF54").map(_.value), Right("RF9854"))
    assertEquals(creditorReference.of("RF72").map(_.value), Right("RF9772"))

  test("a MOD 97-10 row computes ISO 7064's check digits whether or not its mask bounds them"):
    val unbounded = rowsOf
      (
        "unbounded reference",
        Scheme.Rules
          (
            Scheme.Normalisation(" ", Scheme.Fold.Upper),
            Vector(Scheme.Segment.Text("RF"), Scheme.Segment.Run("0-9", 2, 2), Scheme.Segment.Run("0-9A-Z", 1, 21)),
            Scheme.Check.Mod97(Scheme.Anchor.Left)
          )
      )
    assertEquals(unbounded.of("RF54").map(_.value), Right("RF9854"))
    assertEquals(unbounded.of("RF72").map(_.value), Right("RF9772"))
    assertEquals(unbounded.of("RF2348231").map(_.value), Right("RF712348231"))

  test("a mod-11 check of ten is written X, and the completed check is the only one that parses"):
    assertEquals(GRA.TIN.of("C000080356").map(_.value), Right("C0000803561"))
    assertEquals(ISBN.Ten.of("080442957").map(_.value), Right("080442957X"))
    val bodies = (0 until 300).map(i => "C00008" + padded(i.toLong, 4))
    def candidates(body: String) = (0 to 9).map(d => body + d.toString) :+ (body + "X")
    bodies.foreach
      (b => assertEquals(GRA.TIN.of(b).toOption.map(_.value).toVector, candidates(b).filter(GRA.TIN.parse(_).isRight).toVector, b))
    assert(bodies.exists(b => GRA.TIN.of(b).exists(_.value.endsWith("X"))))

  test("a body whose check the form cannot write is refused as unwritable, never as a failed check"):
    val noX = rowsOf
      ("mod-11 digits", single(Vector(Scheme.Segment.Run("0-9", 10, 10)), Scheme.Check.Weighted(Vector(1, 2, 3, 4, 5, 6, 7, 8, 9), 11)))
    val bodies = (0 until 1000).map(i => padded((i * 104729L) % 100000000L, 8) + "1")
    def ten(b: String) = b.zipWithIndex.map((ch, i) => (ch - '0') * (i + 1)).sum % 11 == 10
    assert(bodies.exists(ten))
    bodies.foreach(b => if ten(b) then assertEquals(noX.of(b), Left(Scheme.Error.Unwritable), b) else assert(noX.of(b).isRight, b))

  test("a completion counts only under the row whose arithmetic computed it"):
    val twoForms = rowsOf
      (
        "two forms",
        Scheme.Rules
          (
            preserve,
            Vector
              (
                Scheme.Row("", Vector(Scheme.Segment.Run("0-9", 10, 10)), Scheme.Check.Luhn),
                Scheme.Row("", Vector(Scheme.Segment.Run("0-9", 11, 11)), Scheme.Check.None)
              )
          )
      )
    assertEquals(twoForms.of("123456789").map(_.value), Right("123456789" + luhn("123456789")))
    assertEquals(twoForms.of("1234567890"), Left(Scheme.Error.Length))

  test("a completion whose structure an earlier row claims is refused as that structure"):
    val claimed = rowsOf
      (
        "claimed",
        Scheme.Rules
          (
            preserve,
            Vector
              (
                Scheme.Row("", Vector(Scheme.Segment.Run("0-9", 10, 10)), Scheme.Check.Code(_ => false)),
                Scheme.Row("", Vector(Scheme.Segment.Run("0-9", 10, 10)), Scheme.Check.Luhn)
              )
          )
      )
    assertEquals(claimed.of("000000000"), Left(Scheme.Error.Mask))

  test("a scheme with no check takes the body whole, and one whose check is code computes none"):
    assertEquals(TRA.TIN.of("123-456-789").map(_.value), Right("123456789"))
    assertEquals(KENIC.Label.of("Safaricom").map(_.value), Right("safaricom"))
    assertEquals(MPS.Resident.of("11010519491231002"), Left(Scheme.Error.Uncomputable))

  test("a body the form cannot complete is refused by the tier it breaks"):
    assertEquals(GS1.GTIN.of("40063813339"), Left(Scheme.Error.Length))
    assertEquals(GS1.GTIN.of("40063813339a"), Left(Scheme.Error.Characters))
    assertEquals(KRA.PIN.of("Z123456789B"), Left(Scheme.Error.Mask))
    assertEquals(SARS.IncomeTax.of("0" + "00001457" + "1"), Left(Scheme.Error.Length))

  test("a check reads only its own alphabet, refusing a character it does not define"):
    def foreign(check: Scheme.Check, set: String) = rowsOf("foreign alphabet", single(Vector(Scheme.Segment.Run(set, 8, 12)), check))
    val cases = Vector
      (
        (Scheme.Check.Mod97(Scheme.Anchor.Right), "0-9A-Z-", "549300ABC", "549300-AB"),
        (Scheme.Check.Luhn, "0-9A-Z", "12345678", "1234A678"),
        (Scheme.Check.Weighted(Vector(1, 2, 3, 4, 5, 6, 7, 8, 9), 11), "0-9A-Z", "123456781", "12345A781")
      )
    cases.foreach { (check, set, own, other) =>
      val s = foreign(check, set)
      assert(s.of(own).exists(id => s.parse(id.value).isRight), check.toString)
      assertEquals(s.of(other), Left(Scheme.Error.Unwritable), check.toString)
      (0 to 99).foreach(n => assertEquals(s.parse(other + padded(n.toLong, 2)), Left(Scheme.Error.Checksum), check.toString))
      ((0 to 9).map(_.toString) :+ "X").foreach(ch => assertEquals(s.parse(other + ch), Left(Scheme.Error.Checksum), check.toString))
    }

  test("rows read from data that check nothing or admit nothing are refused, each naming its row"):
    val weighted = Scheme.Rules
      (preserve, Vector(Scheme.Row("", Vector(Scheme.Segment.Run("0-9", 5, 5)), Scheme.Check.Weighted(Vector(3, 2), 0))))
    val unweighted = Scheme.Rules
      (preserve, Vector(Scheme.Row("", Vector(Scheme.Segment.Run("0-9", 5, 5)), Scheme.Check.Weighted(Vector.empty, 11))))
    val cyclic = Scheme.Rules
      (
        preserve,
        Vector
          (
            Scheme.Row("A", Vector(Scheme.Segment.Run("0-9", 5, 5)), Scheme.Check.None),
            Scheme.Row("B", Vector(Scheme.Segment.Run("0-9", 5, 5)), Scheme.Check.Cyclic(Vector.empty, 10, Scheme.Anchor.Right, ""))
          )
      )
    val seeded = Scheme.Rules
      (preserve,
       Vector(Scheme.Row("", Vector(Scheme.Segment.Run("0-9", 5, 5)), Scheme.Check.Cyclic(Vector(3, 7, 3), 10, Scheme.Anchor.Left, "05B"))))
    val reversed = Scheme.Rules(preserve, Vector(Scheme.Row("", Vector(Scheme.Segment.Number(2, 9, 1)), Scheme.Check.None)))
    val negative = Scheme.Rules(preserve, Vector(Scheme.Row("", Vector(Scheme.Segment.Run("0-9", -1, 3)), Scheme.Check.None)))
    val empty = Scheme.Rules
      (preserve, Vector(Scheme.Row("", Vector(Scheme.Segment.Text("X"), Scheme.Segment.Run("", 1, 3)), Scheme.Check.None)))
    val narrow = Scheme.Rules(preserve, Vector(Scheme.Row("", Vector(Scheme.Segment.Number(0, 0, 9)), Scheme.Check.None)))
    def screened(rules: Scheme.Rules) = Scheme.of(read.board, Tax, "rows", rules).map(_.label)
    assertEquals(screened(weighted), Left(Scheme.Error.Check(0)))
    assertEquals(screened(unweighted), Left(Scheme.Error.Check(0)))
    assertEquals(screened(cyclic), Left(Scheme.Error.Check(1)))
    assertEquals(screened(seeded), Left(Scheme.Error.Check(0)))
    assertEquals(screened(reversed), Left(Scheme.Error.Segment(0)))
    assertEquals(screened(negative), Left(Scheme.Error.Segment(0)))
    assertEquals(screened(empty), Left(Scheme.Error.Segment(0)))
    assertEquals(screened(narrow), Left(Scheme.Error.Segment(0)))
    assertEquals(screened(Scheme.Rules(preserve, Vector.empty)), Left(Scheme.Error.Rows))

  test("no rows Scheme.of admits make parse throw: a wide number, a weighted row that admits the empty string"):
    val wide = Scheme.Rules(preserve, Vector(Scheme.Row("", Vector(Scheme.Segment.Number(10, 0, Int.MaxValue)), Scheme.Check.None)))
    val blank = Scheme.Rules
      (Scheme.Normalisation(" ", Scheme.Fold.Preserve),
       Vector(Scheme.Row("", Vector(Scheme.Segment.Run("0-9", 0, 10)), Scheme.Check.Weighted(Vector(1, 2), 11))))
    val w = Scheme.of(read.board, Tax, "wide", wide).fold(e => fail(e.getMessage), identity)
    val b = Scheme.of(read.board, Tax, "blank", blank).fold(e => fail(e.getMessage), identity)
    assertEquals(Try(w.parse("9999999999")).toOption, Some(Left(Scheme.Error.Mask)))
    assertEquals(Try(w.parse("0000000042").map(_.value)).toOption, Some(Right("0000000042")))
    assertEquals(Try(b.parse("   ")).toOption, Some(Left(Scheme.Error.Checksum)))

  test("rules declared in source, which never meet the screen, make no parse throw"):
    val hostile = Unscreened.Hostile
    assert(Try(hostile.parse("A123")).toOption.exists(_.isLeft))
    assert(Try(hostile.parse("B1x")).toOption.exists(_.isLeft))
    assertEquals(Try(hostile.parse("B12").map(_.value)).toOption, Some(Right("B12")))
    assertEquals(Try(hostile.parse("C12")).toOption, Some(Left(Scheme.Error.Checksum)))
    assertEquals(Try(hostile.parse("C")).toOption, Some(Left(Scheme.Error.Checksum)))
    assertEquals(Try(hostile.parse("C123")).toOption, Some(Left(Scheme.Error.Checksum)))

  test("a match tries each state once, so its cost does not grow with the runs, and its result is exact"):
    val two = Scheme.Rules
      (preserve,
       Vector
         (
           Scheme.Row
             ("", Vector(Scheme.Segment.Run("0-9", 0, 2), Scheme.Segment.Run("0-9", 0, 2), Scheme.Segment.Text("X")), Scheme.Check.None)))
    val seven = Scheme.Rules
      (preserve, Vector(Scheme.Row("", Vector.fill(7)(Scheme.Segment.Run("0-9", 0, 30)) :+ Scheme.Segment.Text("X"), Scheme.Check.None)))
    def scheme(rules: Scheme.Rules) = Scheme.of(read.board, Tax, "runs", rules).fold(e => fail(e.getMessage), identity)
    assertEquals(scheme(two).parse("1234X").map(_.value), Right("1234X"))
    assertEquals(scheme(two).parse("12345X"), Left(Scheme.Error.Length))
    assert(scheme(seven).parse("1" * 30).isLeft)
    assertEquals(scheme(seven).parse("1" * 29 + "X").map(_.value), Right("1" * 29 + "X"))
end SchemeSuite
