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
import world.rulesFixtures.tanzania.*

import munit.FunSuite

class JurisdictionSuite extends FunSuite:

  private def refused(errors: List[Error], expected: String): Unit =
    assert(errors.exists(_.message.contains(expected)), errors.map(_.message).mkString("\n"))

  private def held(r: Statutory.Ruling[Vector[Jurisdiction]]): Vector[Jurisdiction] = r match
    case Statutory.Ruling.Stated(js) => js
    case _                           => Vector.empty

  // The schemes a capture form shows: each once, whichever held jurisdictions register it.
  private def labels(r: Statutory.Ruling[Vector[Schemes.Registered]]): Option[Vector[String]] = r match
    case Statutory.Ruling.Stated(found) => Some(found.flatMap(_.schemes).distinct.map(_.label))
    case _                              => None

  private def dayBefore(d: Date): Date = (d - Days(1)).fold(e => fail(e.getMessage), identity)

  private val js = jurisdictions

  // Hong Kong levies no sales tax or VAT: the HKSAR Government's Brand Hong Kong, its tax section
  // revised 2026-05-04, read at ISO's HK and, as the page's other sentence, at a trader's own market
  // coextensive with it. The Union is no such place: each part holds its own VAT.
  private val isoHK = ISO3166.Codes("territory", "HK")
  private val market = Markets("market", "HONG-KONG")
  private val revised = Date(2026, 5, 4)
  private val after = Date(2026, 6, 1)
  private val brandHK = "Brand Hong Kong (HKSAR Government), Simple Tax System, revised 2026-05-04"
  private val noVAT = Statutory.Statute(brandHK, "no sales tax or VAT")
  private val threeTaxes = Statutory.Statute(brandHK, "only three types of taxes")
  private val withHK = Places
    .of
      (
        placements,
        Vector
          (
            Containment(tz15, zanzibarPart, Effective(d2020)),
            Containment(market, isoHK, Effective(d2020)),
            Containment(isoHK, market, Effective(d2020))
          )
      )
    .toOption
    .get

  private val silenced = Jurisdictions
    (
      withHK,
      Competence(mainlandPart, Jurisdiction(TRA, Tax.VAT), Effective(d2020)),
      Competence(zanzibarPart, Jurisdiction(ZRA, Tax.VAT), Effective(zraDay)),
      Jurisdictions.Silent(isoHK, Tax.VAT, noVAT, Effective(revised)),
      Jurisdictions.Silent(market, Tax.VAT, threeTaxes, Effective(revised))
    )

  private val schemes = Schemes
    (Jurisdiction(TRA, Tax.Income) -> TRA.TIN, Jurisdiction(TRA, Tax.VAT) -> TRA.VRN, Jurisdiction(ZRA, Tax.VAT) -> ZRA.ZTN)

  final private case class Row(label: String, effective: Effective)

  private val dated = Vector
    (Row("a", Effective(Date(2020, 1, 1), Date(2024, 1, 1))), Row("b", Effective(d2024)), Row("c", Effective(d2024)))

  test("VAT at a Zanzibar region is ZRA's alone and at a mainland region TRA's alone"):
    assertEquals(held(js.at(zanzibar, Tax.VAT, d2026)), Vector(Jurisdiction(ZRA, Tax.VAT)))
    assertEquals(held(js.at(mainland, Tax.VAT, d2026)), Vector(Jurisdiction(TRA, Tax.VAT)))

  test("income tax at a Zanzibar region is the Union authority's"):
    assertEquals(held(js.at(zanzibar, Tax.Income, d2026)), Vector(Jurisdiction(TRA, Tax.Income)))

  test("one premises answers to a different authority for each matter"):
    assertEquals(held(js.at(zanzibar, SocialSecurity, d2026)).map(_.authority.name), Vector("Zanzibar Social Security Fund"))
    assertEquals(held(js.at(mainland, SocialSecurity, d2026)).map(_.authority.name), Vector("National Social Security Fund"))

  test("asked at the tax family, every tax competence over the place answers, nearest first"):
    assertEquals(held(js.at(zanzibar, Tax, d2026)), Vector(Jurisdiction(ZRA, Tax.VAT), Jurisdiction(TRA, Tax.Income)))

  test("a competence filed under a parent matter answers a question about its child"):
    val umbrella = Jurisdictions(places, Competence(union, Jurisdiction(TRA, Tax), Effective(d2020)))
    assertEquals(held(umbrella.at(zanzibar, Tax.VAT, d2026)), Vector(Jurisdiction(TRA, Tax)))
    assertEquals(umbrella.at(zanzibar, National, d2026), Statutory.Ruling.Unread)

  test("competence is dated: before the ZRA Act, Zanzibar's VAT authority was the ZRB"):
    assertEquals(held(js.at(zanzibar, Tax.VAT, dayBefore(zraDay))), Vector(Jurisdiction(ZRB, Tax.VAT)))
    assertEquals(held(js.at(zanzibar, Tax.VAT, zraDay)), Vector(Jurisdiction(ZRA, Tax.VAT)))

  test("the mainland property rate is TRA's in 2023 and the councils' from 2024"):
    assertEquals(held(js.at(mainland, PropertyRate, dayBefore(d2024))), Vector(Jurisdiction(TRA, PropertyRate)))
    assertEquals(held(js.at(mainland, PropertyRate, d2024)), Vector(Jurisdiction(Councils, PropertyRate)))

  test("with no containment the walk stays in the asked hierarchy, though another reuses its code string"):
    assertEquals(js.at(tz15, Tax.VAT, d2026), Statutory.Ruling.Unread)
    assert(held(js.at(zanzibar, Tax.VAT, d2026)).nonEmpty)

  test("a re-stated competence, and one filed at a place and at its ancestor, each answer once"):
    val restated = js + Competence(zanzibarPart, Jurisdiction(ZRA, Tax.VAT), Effective(d2024))
      + Competence(union, Jurisdiction(ZRA, Tax.VAT), Effective(d2020))
    assertEquals(held(restated.at(zanzibar, Tax.VAT, d2026)), Vector(Jurisdiction(ZRA, Tax.VAT)))

  test("an ISO-coded region within the consumer's Zanzibar reaches ZRA's VAT and the Union's income tax"):
    val joined = Places
      .of
        (
          placements,
          Vector
            (
              Containment(tz15, zanzibarPart, Effective(d2020)),
              Containment(isoTZ, union, Effective(d2020)),
              Containment(union, isoTZ, Effective(d2020))
            )
        )
      .fold(e => fail(e.getMessage), identity)
    val reached = Jurisdictions(joined, js.rows*)
    assertEquals(held(reached.at(tz15, Tax, d2026)), Vector(Jurisdiction(ZRA, Tax.VAT), Jurisdiction(TRA, Tax.Income)))

  test("an ISO 3166-2 code with no row reaches the competence filed at the territory its code begins with"):
    val kenya = Jurisdictions(Places.empty, Competence(ISO3166.Codes("territory", "KE"), Jurisdiction(KRA, Tax.VAT), Effective(d2020)))
    assertEquals
      (kenya.at(ISO3166.Codes("subdivision", "KE-28"), Tax.VAT, d2026), Statutory.Ruling.Stated(Vector(Jurisdiction(KRA, Tax.VAT))))

  test("a competence states who holds a matter, a silence that no one does, and no row that nothing is known"):
    assertEquals(silenced.at(mainland, Tax.VAT, after), Statutory.Ruling.Stated(Vector(Jurisdiction(TRA, Tax.VAT))))
    assertEquals(silenced.at(zanzibar, Tax.VAT, after), Statutory.Ruling.Stated(Vector(Jurisdiction(ZRA, Tax.VAT))))
    assertEquals(silenced.at(isoHK, Tax.VAT, after), Statutory.Ruling.Silent(noVAT))
    assertEquals(silenced.at(union, Tax.VAT, after), Statutory.Ruling.Unread)
    assertEquals(silenced.at(mainland, Tax.Income, after), Statutory.Ruling.Unread)

  test("the nearest silence answers: of two coextensive places, each its own reading"):
    assertEquals(silenced.at(market, Tax.VAT, after), Statutory.Ruling.Silent(threeTaxes))
    assertEquals(silenced.at(isoHK, Tax.VAT, after), Statutory.Ruling.Silent(noVAT))

  test("a silence over one tax does not answer for tax at large, and one before its day answers nothing"):
    assertEquals(silenced.at(isoHK, Tax, after), Statutory.Ruling.Unread)
    assertEquals(silenced.at(isoHK, Tax.VAT, dayBefore(revised)), Statutory.Ruling.Unread)

  test("rows that contradict, a competence where a silence reaches, answer by the competence"):
    val contradicted = Jurisdictions
      (
        withHK,
        Jurisdictions.Silent(isoHK, Tax.VAT, noVAT, Effective(revised)),
        Competence(market, Jurisdiction(Trader, Tax.VAT), Effective(revised))
      )
    assertEquals(contradicted.at(market, Tax.VAT, after), Statutory.Ruling.Stated(Vector(Jurisdiction(Trader, Tax.VAT))))

  test("a Zanzibar premises resolves the Union's and Zanzibar's schemes, a mainland one the Union's alone"):
    assertEquals(labels(schemes.at(js, zanzibar, Tax, d2026)), Some(Vector("ZTN", "TIN")))
    assertEquals(labels(schemes.at(js, mainland, Tax, d2026)), Some(Vector("VRN", "TIN")))

  test("the schemes registered under one jurisdiction come in row order"):
    val two = schemes + (Jurisdiction(TRA, Tax.VAT) -> TRA.TIN)
    assertEquals(two.at(Jurisdiction(TRA, Tax.VAT)).map(_.label), Vector("VRN", "TIN"))
    assertEquals(two.at(Jurisdiction(KRA, Tax.VAT)), Vector.empty)

  test("a scheme registered under two concerned jurisdictions is under each, and one field on a form"):
    val ke = ISO3166.Codes("territory", "KE")
    val kenya = Jurisdictions
      (Places.empty,
       Competence(ke, Jurisdiction(KRA, Tax.VAT), Effective(d2020)),
       Competence(ke, Jurisdiction(KRA, Tax.Income), Effective(d2020)))
    val register = Schemes((Jurisdiction(KRA, Tax.VAT), KRA.PIN), (Jurisdiction(KRA, Tax.Income), KRA.PIN))
    val found = register.at(kenya, ke, Tax, d2026)
    assertEquals
      (
        found,
        Statutory.Ruling.Stated
          (
            Vector
              (Schemes.Registered(Jurisdiction(KRA, Tax.VAT), Vector(KRA.PIN)),
               Schemes.Registered(Jurisdiction(KRA, Tax.Income), Vector(KRA.PIN))))
      )
    assertEquals(labels(found), Some(Vector("KRA PIN")))

  test("a scheme chosen from the register parses into its own authority's identifier, and re-enters by identity"):
    val selected: Scheme[?, ?] = schemes.at(js, zanzibar, Tax.VAT, d2026) match
      case Statutory.Ruling.Stated(found) => found.head.schemes.head
      case _                              => TRA.TIN
    val runtime: Either[Scheme.Error.Invalid, Identifier[selected.Matter, selected.Issuer]] = selected.parse("Z123456789-001")
    assertEquals(runtime.map(_.value), Right("Z123456789-001"))
    val reentered: Option[Identifier[Tax.Payer, ZRA.type]] =
      if selected eq ZRA.ZTN then runtime.toOption.flatMap(id => ZRA.ZTN.parse(id.value).toOption) else None
    assertEquals(reentered.map(_.value), Some("Z123456789-001"))

  test("each held jurisdiction answers with its schemes, none where none is registered, and a silence passes through"):
    assertEquals(schemes.at(silenced, isoHK, Tax.VAT, after), Statutory.Ruling.Silent(noVAT))
    assertEquals
      (Schemes().at(silenced, mainland, Tax.VAT, after),
       Statutory.Ruling.Stated(Vector(Schemes.Registered(Jurisdiction(TRA, Tax.VAT), Vector.empty))))
    assertEquals(labels(schemes.at(silenced, mainland, Tax.VAT, after)), Some(Vector("VRN")))
    assertEquals(schemes.at(silenced, union, Tax.Income, after), Statutory.Ruling.Unread)

  test("a row is in force from its first day up to the day before its end"):
    assert(dated(0).effective.covers(d2020))
    assert(dated(0).effective.covers(dayBefore(d2024)))
    assert(!dated(0).effective.covers(d2024))
    assert(!dated(0).effective.covers(dayBefore(d2020)))
    assert(Effective(d2024).covers(Date(9999, 12, 31)))

  test("the companion's covers answers for a period as its own does"):
    assertEquals
      (Vector(dayBefore(d2020), d2020, dayBefore(d2024), d2024).map(Effective.covers(dated(0).effective, _)),
       Vector(false, true, true, false))
    assert(Effective.covers(Effective(d2024), Date(9999, 12, 31)))

  test("the latest first day among the rows in force governs, a same-day tie going to the later-declared row"):
    assertEquals(Effective.latest(dated, _.effective, d2020).map(_.label), Some("a"))
    assertEquals(Effective.latest(dated, _.effective, d2026).map(_.label), Some("c"))
    assertEquals(Effective.latest(dated, _.effective, Date(2019, 1, 1)), None)
    assertEquals(Effective.latest(dated.take(2) :+ Row("d", Effective(d2020)), _.effective, d2026).map(_.label), Some("b"))

  test("a span ending on or before the day it begins is refused"):
    assertEquals(Effective.of(d2024, d2020), Left(Effective.Error.Empty))
    assertEquals(Effective.of(d2024, d2024), Left(Effective.Error.Empty))
    assertEquals(Effective.of(d2024, Date(2024, 1, 2)).map(_.until), Right(Some(Date(2024, 1, 2))))

  test("a span between two date literals is the span read from them"):
    assertEquals(Effective(Date(2020, 1, 1), Date(2024, 1, 1)), Effective.of(Date(2020, 1, 1), Date(2024, 1, 1)).toOption.get)
    assertEquals(Effective(Date("2020-01-01"), Date("2024-01-01")).until, Some(Date(2024, 1, 1)))
    assertEquals(Effective(d2020).until, None)

  test("a span literal ending on or before it begins, or between dates known only at run time, does not compile"):
    refused
      (typeCheckErrors("world.Effective(world.Date(2024, 1, 1), world.Date(2020, 1, 1))"),
       "a span that ends on or before the day it begins")
    refused
      (typeCheckErrors("world.Effective(world.Date(2024, 1, 1), world.Date(2024, 1, 1))"),
       "a span that ends on or before the day it begins")
    refused(typeCheckErrors("{ val d = world.Date(2020, 1, 1); world.Effective(d, world.Date(2024, 1, 1)) }"), "use Effective.of")
    assertEquals(typeCheckErrors("world.Effective(world.Date(2020, 1, 1), world.Date(2020, 1, 2))").map(_.message), Nil)
end JurisdictionSuite
