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
import world.rulesGenerators.given

import munit.ScalaCheckSuite

import boilerplate.ValueCodec
import boilerplate.testkit.ValueCodecLaws
import org.scalacheck.Arbitrary
import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class RulesCodecLawsSuite extends ScalaCheckSuite, ValueCodecLaws:

  private def writesValue[M <: Matter, A <: Authority & Singleton](name: String)
      (using codec: ValueCodec[Identifier[M, A]], arb: Arbitrary[Identifier[M, A]]): Unit =
    property(s"$name: encode writes the identifier's canonical value"):
      forAll((id: Identifier[M, A]) => codec.encode(id) == id.value)

  valueCodecLaws[Identifier[Tax, KRA.type]]("KRA PIN")
  valueCodecLaws[Identifier[Tax.Income, SARS.type]]("SARS income tax reference")
  valueCodecLaws[Identifier[Tax.Payer, TRA.type]]("TRA TIN")
  valueCodecLaws[Identifier[Tax.VAT, TRA.type]]("TRA VRN")
  valueCodecLaws[Identifier[Tax.Payer, ZRA.type]]("ZRA ZTN")
  valueCodecLaws[Identifier[Tax, GRA.type]]("GRA TIN")
  valueCodecLaws[Identifier[National, DHA.type]]("ZA identity number")
  valueCodecLaws[Identifier[Tax.VAT, EU.type]]("EU VAT number")
  valueCodecLaws[Identifier[Account, SWIFT.type]]("IBAN")
  valueCodecLaws[Identifier[Product.Item, ISBN.type]]("ISBN-10")
  valueCodecLaws[Identifier[Product.Item, GS1.type]]("GTIN-13")
  valueCodecLaws[Identifier[Account, GTBank.type]]("NUBAN")

  writesValue[Tax, KRA.type]("KRA PIN")
  writesValue[Tax.VAT, TRA.type]("TRA VRN")
  writesValue[Tax.Payer, ZRA.type]("ZRA ZTN")
  writesValue[Tax, GRA.type]("GRA TIN")
  writesValue[Tax.VAT, EU.type]("EU VAT number")
  writesValue[Account, SWIFT.type]("IBAN")
  writesValue[Product.Item, ISBN.type]("ISBN-10")

  // The neighbours of each form a lax reader would admit: a wrong class letter, a short or long body,
  // a changed check, a missing location part, an unknown selector, a non-ASCII digit.
  valueCodecRefuses[Identifier[Tax, KRA.type]]
    ("KRA PIN", Gen.oneOf("A12345678Z", "B123456789Z", "A1234567890Z", "A123456789", "A12345678\u0669Z", ""))
  valueCodecRefuses[Identifier[Tax.Income, SARS.type]]
    ("SARS income tax reference", Gen.oneOf("0001339051", "4001339052", "000133905", "00013390500"))
  valueCodecRefuses[Identifier[Tax.Payer, TRA.type]]("TRA TIN", Gen.oneOf("12345678", "1234567890", "123.456.789", "12345678A"))
  valueCodecRefuses[Identifier[Tax.VAT, TRA.type]]("TRA VRN", Gen.oneOf("40123456A", "40-123456-1", "4-123456-A", "40-1234567-A"))
  valueCodecRefuses[Identifier[Tax.Payer, ZRA.type]]("ZRA ZTN", Gen.oneOf("Z123456789", "Z123456789001", "123456789-001", "Z12345678-001"))
  valueCodecRefuses[Identifier[Tax, GRA.type]]("GRA TIN", Gen.oneOf("C0000803562", "C1000803561", "A0000803561", "C000080356"))
  valueCodecRefuses[Identifier[National, DHA.type]]
    ("ZA identity number", Gen.oneOf("8001015009086", "8013015009082", "8000015009088", "800101500908"))
  valueCodecRefuses[Identifier[Tax.VAT, EU.type]]
    ("EU VAT number", Gen.oneOf("DE136695977", "DE13669597", "ZZ12345", "EL", "DE13669597\u0666"))
  valueCodecRefuses[Identifier[Account, SWIFT.type]]
    ("IBAN", Gen.oneOf("GB28NWBK60161331926819", "GB29NWBK6016133192681", "ZZ00", "GB29NWBK60161331926819X", "GB29.NWBK.6016.1331.9268.19"))
  valueCodecRefuses[Identifier[Product.Item, ISBN.type]]("ISBN-10", Gen.oneOf("0306406153", "030640615", "0306406152X", "X306406152"))
  valueCodecRefuses[Identifier[Product.Item, GS1.type]]
    ("GTIN-13", Gen.oneOf("4006381333937", "400638133393", "40063813339310", "4006381333931 1"))
  valueCodecRefuses[Identifier[Account, GTBank.type]]("NUBAN", Gen.oneOf("0000014571", "000001457", "00000145700"))

  // The spellings each form accepts beside its canonical one: case, spacing and the printed separators.
  valueCodecNormalisation[Identifier[Tax, KRA.type]]("KRA PIN", Gen.oneOf("a 123 456 789 z", " A123456789B ", "p051234567x"))
  valueCodecNormalisation[Identifier[Tax.Payer, TRA.type]]("TRA TIN", Gen.oneOf("123-456-789", "123 456 789"))
  valueCodecNormalisation[Identifier[Account, SWIFT.type]]
    ("IBAN", Gen.oneOf("gb29 nwbk 6016 1331 9268 19", "GB29-NWBK-6016-1331-9268-19", "de89 3704 0044 0532 0130 00"))
  valueCodecNormalisation[Identifier[Product.Item, ISBN.type]]("ISBN-10", Gen.oneOf("0-306-40615-2", "0-8044-2957-x"))

  test("a scheme's codec reads its identifiers from their printed forms and writes the canonical text"):
    val codec = summon[ValueCodec[Identifier[Tax, KRA.type]]]
    assertEquals(codec.decode("a123456789z").map(_.value), Right("A123456789Z"))
    assertEquals(KRA.PIN.parse("A123456789Z").map(codec.encode), Right("A123456789Z"))
    assertEquals(SWIFT.IBAN.parse("gb29 nwbk 6016 1331 9268 19").map(SWIFT.IBAN.codec.encode), Right("GB29NWBK60161331926819"))
    assertEquals(SWIFT.IBAN.codec.decode("GB28NWBK60161331926819"), Left(Scheme.Error.Checksum))
    assertEquals(KENIC.Label.codec.encode(KENIC.Label("Safaricom")), "safaricom")
end RulesCodecLawsSuite
