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

import world.rulesFixtures.*

import munit.FunSuite

import boilerplate.ValueCodec

class IdentifierSuite extends FunSuite:

  private def refused(errors: List[Error], expected: String): Unit =
    assert(errors.exists(_.message.contains(expected)), errors.map(_.message).mkString("\n"))

  private def compiles(errors: List[Error]): Unit = assertEquals(errors.map(_.message), Nil)

  private val pin: Identifier[Tax, KRA.type] = KRA.PIN("A123456789B")

  test("a KRA PIN reads in its canonical form whatever its spacing and case, and its literal is that form"):
    assertEquals(KRA.PIN.parse(" a123456789b ").map(_.value), Right("A123456789B"))
    assertEquals(pin.value, "A123456789B")
    assertEquals(KRA.PIN("a123456789z"), KRA.PIN.parse("A123456789Z").toOption.get)

  test("one number serving every tax fills a VAT slot, a PAYE slot and an any-tax slot"):
    assertEquals(vatSlot(pin), "A123456789B")
    assertEquals(payeSlot(pin), "A123456789B")
    assertEquals(anyTax(pin), "A123456789B")
    assertEquals(anyIdentifier(pin), 11)
    assertEquals(anyIdentifier(DHA.ID("8001015009087")), 13)

  test("a VAT registration fills the VAT and any-tax slots and no other"):
    val sarsVat: Identifier[Tax.VAT, SARS.type] = SARS.VAT("4123456784")
    assertEquals(vatSlot(sarsVat), "4123456784")
    assertEquals(anyTax(sarsVat), "4123456784")
    refused(typeCheckErrors("payeSlot(SARS.VAT(\"4123456784\"))"), "Required: world.Identifier[")
    compiles(typeCheckErrors("payeSlot(SARS.PAYE(\"7123456787\"))"))
    refused
      (typeCheckErrors("val x: world.Identifier[world.Tax.Income, SARS.type] = SARS.VAT(\"4123456784\")"), "Required: world.Identifier[")
    compiles(typeCheckErrors("val x: world.Identifier[world.Tax.VAT, SARS.type] = SARS.VAT(\"4123456784\")"))

  test("a national identity number cannot enter a tax slot"):
    refused(typeCheckErrors("anyTax(DHA.ID(\"8001015009087\"))"), "Required: world.Identifier[")
    compiles(typeCheckErrors("anyTax(GRA.TIN(\"C0000803561\"))"))
    compiles(typeCheckErrors("nationalSlot(DHA.ID(\"8001015009087\"))"))

  test("a Tanzanian TIN identifies the taxpayer and fills no VAT slot; the VRN printed beside it does"):
    val tin: Identifier[Tax.Payer, TRA.type] = TRA.TIN("123-456-789")
    assertEquals(tin.value, "123456789")
    refused(typeCheckErrors("vatSlot(TRA.TIN(\"123456789\"))"), "Required: world.Identifier[")
    compiles(typeCheckErrors("vatSlot(TRA.VRN(\"40-123456-A\"))"))
    assertEquals(vatSlot(TRA.VRN("40-123456-A")), "40-123456-A")
    assertEquals(anyTax(tin), "123456789")
    assertEquals(anyTax(TRA.VRN("40-123456-A")), "40-123456-A")

  test("two authorities' identifiers in one matter are two types"):
    refused(typeCheckErrors("val x: world.Identifier[world.Tax.Payer, ZRA.type] = TRA.TIN(\"123456789\")"), "Required: world.Identifier[")
    compiles(typeCheckErrors("val x: world.Identifier[world.Tax.Payer, ZRA.type] = ZRA.ZTN(\"Z123456789-001\")"))
    refused(typeCheckErrors("val x: world.Identifier[world.Tax, TRA.type] = KRA.PIN(\"A123456789B\")"), "Required: world.Identifier[")
    compiles(typeCheckErrors("val x: world.Identifier[world.Tax, KRA.type] = KRA.PIN(\"A123456789B\")"))

  test("a Zanzibar ZTN keeps its location part, and refuses a number without it"):
    assertEquals(ZRA.ZTN.parse("z123456789-001").map(_.value), Right("Z123456789-001"))
    assertEquals(ZRA.ZTN.parse("Z123456789"), Left(Scheme.Error.Length))

  test("an identifier literal that its scheme refuses fails the build, naming the tier and the constant"):
    refused(typeCheckErrors("KRA.PIN(\"12\")"), "a length the scheme does not admit: 12")
    refused(typeCheckErrors("KRA.PIN(\"Z123456789B\")"), "the structure the scheme does not admit: Z123456789B")
    refused(typeCheckErrors("SARS.IncomeTax(\"0001339051\")"), "the check fails: 0001339051")
    compiles(typeCheckErrors("KRA.PIN(\"A123456789B\")"))

  test("an identifier literal from a value known only at run time is sent to parse"):
    refused(typeCheckErrors("{ val s = \"A123456789B\"; KRA.PIN(s) }"), "scheme literals must be constant; use parse for runtime input")
    compiles(typeCheckErrors("{ val s = \"A123456789B\"; KRA.PIN.parse(s) }"))

  test("a scheme whose check is code has no literal and is read by parse"):
    refused(typeCheckErrors("MPS.Resident(\"11010519491231002X\")"), "this scheme's rules are not compile-time evaluable; use parse")
    assertEquals(MPS.Resident.parse("11010519491231002x").map(_.value), Right("11010519491231002X"))

  test("an authority and a scheme read from rows type their identifiers by the authority value"):
    val ura: Authority = Authority.of("Uganda Revenue Authority").toOption.get
    val tinRules =
      Scheme.Rules(Scheme.Normalisation(" ", Scheme.Fold.Preserve), Vector(Scheme.Segment.Run("0-9", 10, 10)), Scheme.Check.None)
    val uraTin: Scheme[Tax.Payer, ura.type] = Scheme.of(ura, Tax.Payer, "URA TIN", tinRules).toOption.get
    val read: Either[Scheme.Error.Invalid, Identifier[Tax.Payer, ura.type]] = uraTin.parse("1000123456")
    assertEquals(read.map(_.value), Right("1000123456"))
    assertEquals(anyTax(read.toOption.get), "1000123456")
    assertEquals(uraTin.label, "URA TIN")
    assert(uraTin.authority eq ura)
    refused(typeCheckErrors("uraTin(\"1000123456\")"), "Deferred inline method rules")
    compiles(typeCheckErrors("uraTin.parse(\"1000123456\")"))

  test("a scheme is over one authority, never a union of them"):
    val digits = Scheme.Rules(Scheme.Normalisation(" ", Scheme.Fold.Preserve), Vector(Scheme.Segment.Run("0-9", 3, 3)), Scheme.Check.None)
    assertEquals(digits.rows.length, 1)
    compiles(typeCheckErrors("new world.Scheme.Declared[world.Tax, KRA.type](KRA, world.Tax, \"one\", digits)"))
    refused(typeCheckErrors("new world.Scheme.Declared[world.Tax, KRA.type | TRA.type](KRA, world.Tax, \"either\", digits)"), "ValueOf")
    refused
      (
        typeCheckErrors("val x: world.Identifier[world.Tax, KRA.type | TRA.type] = ???; val y: world.Identifier[world.Tax, KRA.type] = x"),
        "Required: world.Identifier["
      )
    compiles(typeCheckErrors("val x: world.Identifier[world.Tax, KRA.type] = ???; val y: world.Identifier[world.Tax, KRA.type] = x"))

  test("identifiers compare and order within one type, by their canonical text"):
    assertEquals(pin, KRA.PIN("A123456789B"))
    assert(Ordering[Identifier[Tax, KRA.type]].lt(KRA.PIN("A123456789B"), KRA.PIN("P051234567X")))
    refused(typeCheckErrors("KRA.PIN(\"A123456789B\") == TRA.TIN(\"123456789\")"), "cannot be compared")
    compiles(typeCheckErrors("KRA.PIN(\"A123456789B\") == KRA.PIN(\"A123456789B\")"))

  test("a registration in a tax, identity, account, postal or data-protection matter is personal data"):
    assertEquals(summon[Classified[Identifier[Tax, KRA.type]]].classification, Classification.personal())
    assertEquals(summon[Classified[Identifier[Tax.VAT, SARS.type]]].classification, Classification.personal())
    assertEquals(summon[Classified[Identifier[National, DHA.type]]].classification, Classification.personal())
    assertEquals(summon[Classified[Identifier[Account, SWIFT.type]]].classification, Classification.personal())
    assertEquals(summon[Classified[Identifier[Post, KRA.type]]].classification, Classification.personal())
    assertEquals(summon[Classified[Identifier[Privacy, KRA.type]]].classification, Classification.personal())

  test("an institution, a payment reference, a trade item and a monetary identifier are about no one"):
    assertEquals(summon[Classified[Identifier[Institution, SWIFT.type]]].classification, Classification.None)
    assertEquals(summon[Classified[Identifier[Reference, SWIFT.type]]].classification, Classification.None)
    assertEquals(summon[Classified[Identifier[Product.Item, GS1.type]]].classification, Classification.None)
    assertEquals(summon[Classified[Identifier[Monetary, KRA.type]]].classification, Classification.None)

  test("a deployment's own matter under Tax takes the tax classification"):
    assertEquals(summon[Classified[Identifier[HotelLevy, ZRA.type]]].classification, Classification.personal())

  test("a codec hosted in the authority object is found for its identifiers with no import"):
    assertEquals(summon[ValueCodec[Identifier[Tax, KRA.type]]].decode("A123456789B").map(_.value), Right("A123456789B"))
    refused(typeCheckErrors("summon[boilerplate.ValueCodec[world.Identifier[world.Tax.VAT, KRA.type]]]"), "No given instance")
    compiles(typeCheckErrors("summon[boilerplate.ValueCodec[world.Identifier[world.Tax, KRA.type]]]"))

  test("a parent matter covers its children, and a child concerns its parent but not its sibling"):
    assert(Tax.covers(Tax.VAT))
    assert(!Tax.VAT.covers(Tax))
    assert(Tax.VAT.concerns(Tax))
    assert(Tax.concerns(Tax.VAT))
    assert(!Tax.VAT.concerns(Tax.PAYE))
    assert(HotelLevy.concerns(Tax))
    assert(!HotelLevy.concerns(National))
    assert(!Product.Item.covers(Product))
    assert(Product.covers(Product.Consignment))

  test("an identifier in a matter read from data enters a tax slot, two levels down too"):
    assertEquals(anyTax(read.levyId), "1234")
    assertEquals(anyTax(read.stoneId), "5678")

  test("a scheme declared in source takes its matter index from the matter value it names"):
    compiles(typeCheckErrors("KRA.PIN: world.Scheme[world.Tax, KRA.type]"))
    assert(KRA.PIN.matter eq Tax)
    assert(KRA.PIN.authority eq KRA)

  test("an identifier in a matter read from data is typed at that matter, never a VAT registration or a national identity"):
    refused(typeCheckErrors("vatSlot(read.levyId)"), "Required: world.Identifier[")
    compiles(typeCheckErrors("vatSlot(KRA.PIN.parse(\"A123456789Z\").toOption.get)"))
    refused(typeCheckErrors("(read.stoneId: world.Identifier[read.levy.Index, read.board.type])"), "Required: world.Identifier[")
    compiles(typeCheckErrors("(read.levyId: world.Identifier[read.levy.Index, read.board.type])"))
    refused(typeCheckErrors("nationalSlot(read.levyId)"), "Required: world.Identifier[")
    compiles(typeCheckErrors("anyTax(read.levyId)"))

  test("a child read from data enters a slot bounded by its read parent, and a read sibling does not"):
    assertEquals(read.levySlot(read.stoneId), "5678")
    assertEquals(read.levySlot(read.levyId), "1234")
    refused(typeCheckErrors("read.levySlot(read.tourismId)"), "Required: world.Identifier[")

  test("a matter node stands on one line of the hierarchy: no second line, and no trait without its bound"):
    refused
      (
        typeCheckErrors("object Rogue extends world.Matter.Node[world.Tax.VAT](\"dual\"), world.Tax.VAT, world.National"),
        "Index"
      )
    compiles(typeCheckErrors("object Fine extends world.Matter.Node[world.Tax.VAT](\"vat again\"), world.Tax.VAT"))
    refused(typeCheckErrors("trait Loose extends world.Tax; object L extends world.Matter.Node[Loose](\"l\"), Loose"), "upper bound")
    compiles
      (typeCheckErrors("trait Tight extends world.Tax { type Index <: Tight }; object T extends world.Matter.Node[Tight](\"t\"), Tight"))
    refused(typeCheckErrors("object W extends world.Matter.Node[world.Tax.VAT](\"w\"), world.Tax"), "self type")

  test("a static parent covers matters read from data beneath it, and nothing covers upward or sideways"):
    assert(Tax.covers(read.levy))
    assert(Tax.covers(read.stoneTown))
    assert(read.levy.covers(read.stoneTown))
    assert(read.levy.covers(read.levy))
    assert(!Tax.VAT.covers(read.levy))
    assert(!read.levy.covers(Tax))
    assert(!read.stoneTown.covers(read.levy))
    assert(!read.levy.covers(read.tourism))
    assert(read.levy.concerns(Tax))
    assert(!read.levy.concerns(Tax.VAT))

  test("a matter read twice from the same row is two matters, as an authority read twice is two authorities"):
    val again = Matter.of(Tax, "hotel levy").toOption.get
    assert(!(again eq read.levy))
    assert(!read.levy.covers(again))
    assertNotEquals(Authority.of("Zanzibar Revenue Board").toOption.get, read.board)
    assertEquals(read.levy.name, "hotel levy")
    assert(read.stoneTown.parent eq read.levy)

  test("a jurisdiction keyed by a matter read from data answers for that matter and the matters read beneath it"):
    val zanzibar = ISO3166.Codes("subdivision", "TZ-15")
    val levied = Jurisdictions(Places.empty, Competence(zanzibar, Jurisdiction(read.board, read.levy), Effective(Date(2020, 1, 1))))
    val held = Statutory.Ruling.Stated(Vector(Jurisdiction(read.board, read.levy)))
    assertEquals(levied.at(zanzibar, read.levy, Date(2026, 7, 1)), held)
    assertEquals(levied.at(zanzibar, read.stoneTown, Date(2026, 7, 1)), held)
    assertEquals(levied.at(zanzibar, read.tourism, Date(2026, 7, 1)), Statutory.Ruling.Unread)

  test("a matter held only as Matter re-enters under a covering parent and no other"):
    val slotted = read.widened.in(Tax) match
      case Some(m) => Scheme.of(read.board, m, "re-entered", read.digits).toOption.flatMap(_.parse("9012").toOption).map(anyTax(_))
      case None    => None
    assertEquals(slotted, Some("9012"))
    assertEquals(read.widened.in(Tax.VAT), None)
    assertEquals(read.widened.in(National), None)
    assert(Tax.VAT.in(Tax).isDefined)
    assertEquals((Tax: Matter).in(Tax.VAT), None)

  test("without re-entry, a widened matter's identifiers do not enter a tax slot"):
    refused
      (
        typeCheckErrors("anyTax(world.Scheme.of(read.board, read.widened, \"w\", read.digits).toOption.get.parse(\"1\").toOption.get)"),
        "Required: world.Identifier["
      )
    compiles(typeCheckErrors("anyTax(world.Scheme.of(read.board, read.levy, \"w\", read.digits).toOption.get.parse(\"1\").toOption.get)"))

  test("a matter's or an authority's name read from data is refused when empty or padded"):
    assertEquals(Matter.of(Tax, ""), Left(Matter.Error.Name))
    assertEquals(Matter.of(read.levy, " x"), Left(Matter.Error.Name))
    assertEquals(Matter.of(Tax, "levy\u00A0"), Left(Matter.Error.Name))
    assertEquals(Authority.of(""), Left(Authority.Error.Name))
    assertEquals(Authority.of("Board "), Left(Authority.Error.Name))
    assertEquals(Authority.of("\u3000Kenya Revenue Authority"), Left(Authority.Error.Name))
    assertEquals(Authority.of("Kenya Revenue Authority").map(_.name), Right("Kenya Revenue Authority"))
end IdentifierSuite
