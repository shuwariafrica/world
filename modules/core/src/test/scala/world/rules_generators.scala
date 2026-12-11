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

import world.rulesFixtures.*

import org.scalacheck.Arbitrary
import org.scalacheck.Gen

// Values as their own doors build them, so each is canonical for the codec laws; and the check-digit
// arithmetic as each standard publishes it, written apart from the engine.
object rulesGenerators:

  private def right[E, A](e: Either[E, A]): A = e.fold(error => sys.error(error.toString), identity)

  def digits(n: Int): Gen[String] = Gen.listOfN(n, Gen.numChar).map(_.mkString)
  private def letters(n: Int): Gen[String] = Gen.listOfN(n, Gen.alphaUpperChar).map(_.mkString)

  def padded(n: Long, width: Int): String =
    val text = n.toString
    "0" * (width - text.length).max(0) + text

  // Luhn's check digit for a body (ISO/IEC 7812-1 Annex B).
  def luhn(body: String): Char =
    val sum = body.reverse.zipWithIndex.map { (ch, i) =>
      val d = (ch - '0') * (if i % 2 == 0 then 2 else 1)
      d / 10 + d % 10
    }.sum
    ('0' + (10 - sum % 10) % 10).toChar

  // ISO 7064 MOD 11,10's check digit for a body of digits.
  def mod1110(body: String): Char =
    val c = body.foldLeft(5)((check, ch) => ((if check == 0 then 10 else check) * 2 % 11 + (ch - '0')) % 10)
    ('0' + Math.floorMod(1 - (if c == 0 then 10 else c) * 2 % 11, 10)).toChar

  // ISO 7064 MOD 97-10's check digits for a string whose last two characters are to hold them:
  // letters as their base-36 values, 98 less the remainder of the whole as a decimal number.
  def mod97(text: String): Int =
    98 - (BigInt(text.map(ch => if ch >= '0' && ch <= '9' then ch.toString else (ch - 'A' + 10).toString).mkString) % 97).toInt

  // GS1's check digit: weights 3 and 1 from the digit nearest the check, the complement mod 10.
  def gs1(body: String): Char =
    val sum = body.reverse.zipWithIndex.map((ch, i) => (ch - '0') * (if i % 2 == 0 then 3 else 1)).sum
    ('0' + (10 - sum % 10) % 10).toChar

  // The CBN's 3-7-3 cycle over a bank code and a serial, the complement mod 10.
  def nuban(code: String, serial: String): Char =
    val sum = (code + serial).zipWithIndex.map((ch, i) => (ch - '0') * Vector(3, 7, 3)(i % 3)).sum
    ('0' + (10 - sum % 10) % 10).toChar

  given pin: Arbitrary[Identifier[Tax, KRA.type]] = Arbitrary
    (
      for
        kind <- Gen.oneOf('A', 'P')
        serial <- digits(9)
        last <- Gen.alphaUpperChar
      yield right(KRA.PIN.parse(s"$kind$serial$last"))
    )

  given income: Arbitrary[Identifier[Tax.Income, SARS.type]] = Arbitrary
    (
      for
        lead <- Gen.oneOf('0', '1', '2', '3', '9')
        serial <- digits(8)
      yield right(SARS.IncomeTax.of(s"$lead$serial"))
    )

  given tin: Arbitrary[Identifier[Tax.Payer, TRA.type]] = Arbitrary(digits(9).map(d => right(TRA.TIN.parse(d))))

  given vrn: Arbitrary[Identifier[Tax.VAT, TRA.type]] = Arbitrary
    (
      for
        a <- digits(2)
        b <- digits(6)
        c <- Gen.alphaUpperChar
      yield right(TRA.VRN.parse(s"$a-$b-$c"))
    )

  given ztn: Arbitrary[Identifier[Tax.Payer, ZRA.type]] = Arbitrary
    (
      for
        serial <- digits(9)
        location <- digits(3)
      yield right(ZRA.ZTN.parse(s"Z$serial-$location"))
    )

  given gra: Arbitrary[Identifier[Tax, GRA.type]] = Arbitrary
    (
      for
        kind <- Gen.oneOf("PCGQV")
        serial <- digits(7)
      yield right(GRA.TIN.of(s"${kind}00$serial"))
    )

  given national: Arbitrary[Identifier[National, DHA.type]] = Arbitrary
    (
      for
        year <- digits(2)
        month <- Gen.choose(1, 12)
        day <- Gen.choose(1, 31)
        rest <- digits(6)
      yield right(DHA.ID.of(year + padded(month.toLong, 2) + padded(day.toLong, 2) + rest))
    )

  given vat: Arbitrary[Identifier[Tax.VAT, EU.type]] = Arbitrary
    (
      Gen.oneOf
        (
          digits(8).map(d => right(EU.VAT.of("DE" + d))),
          for
            state <- Gen.oneOf("EL", "XI")
            size <- Gen.choose(1, 30)
            body <- Gen.listOfN(size, Gen.oneOf(Gen.numChar, Gen.alphaUpperChar))
          yield right(EU.VAT.parse(state + body.mkString))
        )
    )

  given iban: Arbitrary[Identifier[Account, SWIFT.type]] = Arbitrary
    (
      Gen.oneOf
        (
          for bank <- letters(4); rest <- digits(14) yield right(SWIFT.IBAN.of(s"GB$bank$rest")),
          digits(18).map(d => right(SWIFT.IBAN.of("DE" + d))),
          digits(16).map(d => right(SWIFT.IBAN.of("XK" + d)))
        )
    )

  given isbn: Arbitrary[Identifier[Product.Item, ISBN.type]] = Arbitrary(digits(9).map(d => right(ISBN.Ten.of(d))))

  given gtin: Arbitrary[Identifier[Product.Item, GS1.type]] = Arbitrary(digits(12).map(d => right(GS1.GTIN.of(d))))

  given account: Arbitrary[Identifier[Account, GTBank.type]] = Arbitrary(digits(9).map(d => right(GTBank.NUBAN.of(d))))

  given ratio: Arbitrary[Ratio] = Arbitrary
    (
      for
        n <- Gen.choose(-1000000000000L, 1000000000000L)
        d <- Gen.choose(-1000000000000L, 1000000000000L).suchThat(_ != 0L)
      yield right(Ratio.of(n, d))
    )
end rulesGenerators
