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

class PlaceSuite extends FunSuite:

  private def refused(errors: List[Error], expected: String): Unit =
    assert(errors.exists(_.message.contains(expected)), errors.map(_.message).mkString("\n"))

  private def compiles(errors: List[Error]): Unit = assertEquals(errors.map(_.message), Nil)

  private def rows(placements: Placement*): Places = Places.of(placements*).fold(e => fail(e.getMessage), identity)

  private def dayBefore(d: Date): Date = (d - Days(1)).fold(e => fail(e.getMessage), identity)

  private val isoKE = ISO3166.Codes("territory", "KE")
  private val ke28 = ISO3166.Codes("subdivision", "KE-28")
  private val ke01 = ISO3166.Codes("subdivision", "KE-01")
  private val ke39 = ISO3166.Codes("subdivision", "KE-39")

  // Kenya: the IEBC's county 001 is Mombasa and its constituency 001 Changamwe; ISO numbers
  // alphabetically, so KE-01 is Baringo and KE-28 Mombasa.
  private val kenya = rows
    (
      Placement(Electoral("county", "001"), "County", Set("MOMBASA", "Mombasa"), None, Effective(d2020)),
      Placement(ke28, "County", Set("Mombasa"), Some(isoKE), Effective(d2020)),
      Placement(ke01, "County", Set("Baringo"), Some(isoKE), Effective(d2020)),
      Placement(isoKE, "Country", Set("Kenya"), None, Effective(d2020))
    )

  // GN 71/2025 moves Shehia Limbani from Jimbo la Mtambwe to Jimbo la Wete.
  private val gn71 = Date(2025, 7, 9)
  private val limbani = ZanzibarElectoral("shehia", "LIMBANI")
  private val shehia = rows
    (
      Placement(ZanzibarElectoral("district", "WETE-DISTRICT"), "Wilaya", Set("Wilaya ya Wete"), None, Effective(d2020)),
      Placement
        (ZanzibarElectoral("constituency", "MTAMBWE"),
         "Jimbo",
         Set("Jimbo la Mtambwe"),
         Some(ZanzibarElectoral("district", "WETE-DISTRICT")),
         Effective(d2020)),
      Placement
        (ZanzibarElectoral("constituency", "WETE"),
         "Jimbo",
         Set("Jimbo la Wete"),
         Some(ZanzibarElectoral("district", "WETE-DISTRICT")),
         Effective(d2020)),
      Placement
        (ZanzibarElectoral("ward", "WADI-MTAMBWE-1"),
         "Wadi",
         Set("Wadi ya Mtambwe"),
         Some(ZanzibarElectoral("constituency", "MTAMBWE")),
         Effective(d2020)),
      Placement
        (ZanzibarElectoral("ward", "WADI-WETE-1"),
         "Wadi",
         Set("Wadi ya Wete Mjini"),
         Some(ZanzibarElectoral("constituency", "WETE")),
         Effective(d2020)),
      Placement(limbani, "Shehia", Set("Shehia ya Limbani"), Some(ZanzibarElectoral("ward", "WADI-MTAMBWE-1")), Effective(d2020)),
      Placement(limbani, "Shehia", Set("Shehia ya Limbani"), Some(ZanzibarElectoral("ward", "WADI-WETE-1")), Effective(gn71))
    )

  // Names are plural and per authority; matching is by code within a hierarchy, never by spelling.
  private val taita = rows
    (
      Placement(Electoral("county", "006"), "County", Set("TAITA/TAVETA", "TAITA TAVETA"), None, Effective(d2020)),
      Placement(ke39, "County", Set("Taita/Taveta"), Some(isoKE), Effective(d2020)),
      Placement(isoKE, "Country", Set("Kenya"), None, Effective(d2020)),
      Placement(LandUnits("county", "TAITA-TAVETA"), "County", Set("Taita-Taveta", "Taita Taveta"), None, Effective(d2020))
    )

  test("a code names a place only within its hierarchy: KE-28 is Mombasa under ISO and nothing under the IEBC"):
    assertEquals(kenya.names(ke28, d2026), Set("Mombasa"))
    assertEquals(Place.parse(Electoral, "county", "KE-28"), Left(Scheme.Error.Characters))
    assertEquals(kenya.names(Electoral("ward", "0001"), d2026), Set.empty[String])

  test("the IEBC's 001 is a county and a constituency, two places at two levels"):
    val mombasa = rows
      (
        Placement(Electoral("county", "001"), "County", Set("MOMBASA", "Mombasa"), None, Effective(d2020)),
        Placement
          (Electoral("constituency", "001"),
           "Constituency",
           Set("CHANGAMWE", "Changamwe"),
           Some(Electoral("county", "001")),
           Effective(d2020))
      )
    assert(mombasa.names(Electoral("county", "001"), d2026).contains("Mombasa"))
    assert(mombasa.names(Electoral("constituency", "001"), d2026).contains("Changamwe"))
    assertNotEquals(Electoral("county", "001"), Electoral("constituency", "001"))
    assertEquals(mombasa.ancestors(Electoral("constituency", "001"), d2026), Vector(Electoral("county", "001")))

  test("the IEBC codes its county at its top level, and ISO places KE-28 under the territory"):
    assertEquals(kenya.ancestors(Electoral("county", "001"), d2026), Vector.empty)
    assertEquals(kenya.ancestors(ke28, d2026), Vector(isoKE))
    assertEquals(kenya.names(ke01, d2026), Set("Baringo"))
    assert(!kenya.names(Electoral("county", "001"), d2026).contains("Baringo"))

  test("a code reads to its level's canonical form, and the form's refusal surfaces unchanged"):
    assertEquals(Place.parse(ISO3166.Codes, "subdivision", "tz-15").map(_.code), Right("TZ-15"))
    assertEquals(Place.parse(ISO3166.Codes, "subdivision", "TZ15"), Left(Scheme.Error.Mask))
    assertEquals(Place.parse(ISO3166.Codes, "subdivision", "TZ-1234"), Left(Scheme.Error.Length))
    // ISO 3166 prints no space, so a space at either end is outside the level's alphabet.
    assertEquals(Place.parse(ISO3166.Codes, "subdivision", " KE-28"), Left(Scheme.Error.Characters))
    assertEquals(Place.parse(ISO3166.Codes, "subdivision", "KE-28 "), Left(Scheme.Error.Characters))
    assertEquals(Place.parse(ISO3166.Codes, "subdivision", "GB-ENG").map(_.code), Right("GB-ENG"))
    assertEquals(Place.parse(ISO3166.Codes, "territory", "TZ-15"), Left(Scheme.Error.Characters))
    assertEquals(Place.parse(ISO3166.Codes, "region", "TZ-15"), Left(Place.Error.Level))
    assertEquals(Place.parse(Electoral, "county", "1"), Left(Scheme.Error.Length))
    assertEquals(Place.parse(Union, "part", "TZ/ZNZ").map(_.code), Right("TZ/ZNZ"))
    assertEquals(Place.parse(Union, "part", "TZ ZNZ"), Left(Scheme.Error.Characters))
    assertEquals(Place.parse(Union, "part", "TZ/ZNZ").map(_.level), Right("part"))

  // Unicode 18.0.0 in the Basic Multilingual Plane: White_Space (PropList), Cc and Cf
  // (DerivedGeneralCategory), the surrogates and the noncharacters - what an open level refuses.
  test("an open level refuses white space, controls, format characters, surrogates and noncharacters, and reads every other character"):
    val whiteSpace = Vector
      (0x09 -> 0x0d,
       0x20 -> 0x20,
       0x85 -> 0x85,
       0xa0 -> 0xa0,
       0x1680 -> 0x1680,
       0x2000 -> 0x200a,
       0x2028 -> 0x2029,
       0x202f -> 0x202f,
       0x205f -> 0x205f,
       0x3000 -> 0x3000)
    val controls = Vector(0x00 -> 0x1f, 0x7f -> 0x9f)
    val formats = Vector
      (
        0xad -> 0xad,
        0x600 -> 0x605,
        0x61c -> 0x61c,
        0x6dd -> 0x6dd,
        0x70f -> 0x70f,
        0x890 -> 0x891,
        0x8e2 -> 0x8e2,
        0x180e -> 0x180e,
        0x200b -> 0x200f,
        0x202a -> 0x202e,
        0x2060 -> 0x2064,
        0x2066 -> 0x206f,
        0xfeff -> 0xfeff,
        0xfff9 -> 0xfffb
      )
    val unprintable = whiteSpace ++ controls ++ formats ++ Vector(0xd800 -> 0xdfff, 0xfdd0 -> 0xfdef, 0xfffe -> 0xffff)
    val wrong = Iterator.range(0, 0x10000).filter { c =>
      Place.parse(Union, "part", "A" + c.toChar + "A").isRight == unprintable.exists((a, b) => c >= a && c <= b)
    }
    assertEquals(wrong.take(5).toVector, Vector.empty)
    assertEquals(Place.parse(Union, "part", "TZ\u00A0ZNZ"), Left(Scheme.Error.Characters))

  test("an open level refuses a character outside the Basic Multilingual Plane, which takes a declared form"):
    assertEquals(Place.parse(Union, "part", "TZ\uD83D\uDE00"), Left(Scheme.Error.Characters))
    assertEquals(Place.parse(Union, "part", "\uD800\uDC00"), Left(Scheme.Error.Characters))
    assertEquals(Place.parse(Union, "part", "TZ\u00E9").map(_.code), Right("TZ\u00E9"))

  test("an open level reads a long code whole, and refuses one with white space inside"):
    val long = "Z" * 20000
    assertEquals(Place.parse(Union, "part", long).map(_.code.length), Right(20000))
    assertEquals(Place.parse(Union, "part", long.updated(10000, ' ')), Left(Scheme.Error.Characters))

  test("a hierarchy read from rows refuses no level, a padded or repeated level name, a form accepting nothing, and a padded purpose"):
    assertEquals(Hierarchy.of(IEBC, "electoral"), Left(Hierarchy.Error.Empty))
    assertEquals
      (
        Hierarchy.of(IEBC, "electoral", Hierarchy.Level("county"), Hierarchy.Level("ward"), Hierarchy.Level("ward")),
        Left(Hierarchy.Error.Repeated(2))
      )
    assertEquals(Hierarchy.of(IEBC, "electoral", Hierarchy.Level("county"), Hierarchy.Level(" ward")), Left(Hierarchy.Error.Name(1)))
    assertEquals(Hierarchy.of(LandUnits.authority, "registration units", Hierarchy.Level("county\u00A0")), Left(Hierarchy.Error.Name(0)))
    assertEquals(Hierarchy.of(Lands, "registration units", Hierarchy.Level("county\u0007")), Left(Hierarchy.Error.Name(0)))
    assertEquals
      (
        Hierarchy.of
          (IEBC,
           "electoral",
           Hierarchy.Level("ward", Scheme.Rules(Scheme.Normalisation("", Scheme.Fold.Preserve), Vector.empty[Scheme.Row]))),
        Left(Hierarchy.Error.Form(0, Scheme.Error.Rows))
      )
    assertEquals(Hierarchy.of(IEBC, " electoral", Hierarchy.Level("county")), Left(Hierarchy.Error.Purpose))
    assertEquals(Hierarchy.of(Lands, "\u2007registration units", Hierarchy.Level("county")), Left(Hierarchy.Error.Purpose))
    val read = Hierarchy.of(IEBC, "electoral", Hierarchy.Level("county"), Hierarchy.Level("ward")).fold(e => fail(e.getMessage), identity)
    assertEquals(Place.parse(read, "ward", "W1").map(_.code), Right("W1"))
    assertNotEquals(Place.parse(read, "ward", "W1"), Place.parse(read, "county", "W1"))
    assertEquals(read.purpose, "electoral")

  test("two hierarchies read from the same rows are two hierarchies, as two authorities are"):
    val a = Hierarchy.of(IEBC, "electoral", Hierarchy.Level("county")).fold(e => fail(e.getMessage), identity)
    val b = Hierarchy.of(IEBC, "electoral", Hierarchy.Level("county")).fold(e => fail(e.getMessage), identity)
    assertNotEquals(a, b)
    assertEquals(a, a)
    assertNotEquals(Place.parse(a, "county", "001"), Place.parse(b, "county", "001"))

  test("a place literal reads its code at its level, canonical, the same place parse reads"):
    assertEquals(ISO3166.Codes("subdivision", "tz-15"), tz15)
    assertEquals(tz15.code, "TZ-15")
    assertEquals(Place.parse(ISO3166.Codes, "subdivision", "tz-15"), Right(tz15))
    assertEquals(Union("part", "TZ/ZNZ"), Place.parse(Union, "part", "TZ/ZNZ").toOption.get)

  test("a place literal at a level the hierarchy lacks, with a code its form refuses, or from a run-time value does not compile"):
    refused(typeCheckErrors("Union(\"county\", \"X\")"), "a level the hierarchy does not have: county")
    refused(typeCheckErrors("world.ISO3166.Codes(\"subdivision\", \"TZ15\")"), "the structure the scheme does not admit: TZ15")
    refused(typeCheckErrors("{ val c = \"TZ-15\"; world.ISO3166.Codes(\"subdivision\", c) }"), "use Place.parse")
    compiles(typeCheckErrors("Union(\"part\", \"X\")"))
    compiles(typeCheckErrors("world.ISO3166.Codes(\"subdivision\", \"TZ-15\")"))

  test("a hierarchy read from rows has no literal, its levels being data"):
    refused(typeCheckErrors("world.Hierarchy.of(URT, \"x\", world.Hierarchy.Level(\"a\")).map(h => h(\"a\", \"b\"))"), "cannot be invoked")

  test("a declared hierarchy's active levels are its own levels, never a second list"):
    refused
      (
        typeCheckErrors
          (
            "object Skewed extends Hierarchy(URT, \"skewed\") { " +
              "protected inline def levels: Vector[Hierarchy.Level] = Vector(Hierarchy.Level(\"a\"), Hierarchy.Level(\"b\")); " +
              "protected val active: Hierarchy.Levels = Hierarchy.Levels(Vector(Hierarchy.Level(\"a\"))) }"),
        "its own `levels`"
      )

  test("a declared hierarchy whose levels repeat a name, are padded, or are none does not compile, naming the level"):
    refused
      (
        typeCheckErrors
          (
            "object Twice extends Hierarchy(URT, \"twice\") { " +
              "protected inline def levels: Vector[Hierarchy.Level] = Vector(Hierarchy.Level(\"a\"), Hierarchy.Level(\"a\")); " +
              "protected val active: Hierarchy.Levels = Hierarchy.Levels(levels) }"),
        "level 1: a name an earlier level uses"
      )
    refused
      (
        typeCheckErrors
          (
            "object Padded extends Hierarchy(URT, \"padded\") { " +
              "protected inline def levels: Vector[Hierarchy.Level] = Vector(Hierarchy.Level(\" a\")); " +
              "protected val active: Hierarchy.Levels = Hierarchy.Levels(levels) }"),
        "level 0: a name empty or padded with white space, a control or a character that shows as nothing"
      )
    refused
      (
        typeCheckErrors
          (
            "object Bare extends Hierarchy(URT, \"bare\") { " +
              "protected inline def levels: Vector[Hierarchy.Level] = Vector(); " +
              "protected val active: Hierarchy.Levels = Hierarchy.Levels(levels) }"),
        "a hierarchy with no levels"
      )
    compiles
      (
        typeCheckErrors
          (
            "object Once extends Hierarchy(URT, \"once\") { " +
              "protected inline def levels: Vector[Hierarchy.Level] = Vector(Hierarchy.Level(\"a\"), Hierarchy.Level(\"b\")); " +
              "protected val active: Hierarchy.Levels = Hierarchy.Levels(levels) }")
      )

  test("before the gazette the shehia sits under Mtambwe, and from it under Wete"):
    assertEquals(shehia.ancestors(limbani, dayBefore(gn71)).map(_.code), Vector("WADI-MTAMBWE-1", "MTAMBWE", "WETE-DISTRICT"))
    assertEquals(shehia.ancestors(limbani, gn71).map(_.code), Vector("WADI-WETE-1", "WETE", "WETE-DISTRICT"))
    assertEquals(shehia.parent(limbani, gn71), Some(ZanzibarElectoral("ward", "WADI-WETE-1")))

  test("each step of the walk is the level above the last, and each placement carries its kind"):
    assertEquals(shehia.ancestors(limbani, d2026).map(_.level), Vector("ward", "constituency", "district"))
    assertEquals(shehia.ancestors(limbani, d2026).flatMap(shehia.at(_, d2026)).map(_.category), Vector("Wadi", "Jimbo", "Wilaya"))

  test("one spelling shared by two authorities names two coded places, listed in row order - a name is not an identity"):
    assertEquals(taita.named("Taita Taveta", d2026).toVector.map(_.code), Vector("006", "TAITA-TAVETA"))
    assertEquals(taita.named("Taita/Taveta", d2026).toVector.map(_.code), Vector("006", "KE-39"))
    assertEquals(taita.names(ke39, d2026), Set("Taita/Taveta"))
    assertEquals(taita.named("Voi", d2026), Set.empty[Place])

  test("a spelling a superseded placement carried names nothing"):
    val renamed = Places
      .of(placements :+ Placement(mainland, "Region", Set("Dar es Salaam City"), Some(mainlandPart), Effective(gn71)), Vector.empty)
      .fold(e => fail(e.getMessage), identity)
    assertEquals(renamed.named("Dar es Salaam City", d2026), Set(mainland))
    assertEquals(renamed.named("Dar es Salaam", d2026), Set(tz02))
    assertEquals(renamed.named("Dar es Salaam", dayBefore(gn71)).toVector, Vector(tz02, mainland))

  test("a spelling matches across case in a cased script outside the plane"):
    // ADLAM CAPITAL ALIF, CAPITAL DAALI; then SMALL ALIF, SMALL DAALI.
    val upper = "\uD83A\uDD00\uD83A\uDD01"
    val lower = "\uD83A\uDD22\uD83A\uDD23"
    assertEquals
      (rows(Placement(Markets("market", "FULA-1"), "Market", Set(upper), None, Effective(d2020))).named(lower, d2026),
       Set(Markets("market", "FULA-1")))
    assertEquals
      (rows(Placement(Markets("market", "M1"), "Market", Set("Kariakoo"), None, Effective(d2020))).named("KARIAKOO", d2026),
       Set(Markets("market", "M1")))

  test("a spelling matches across case by world's own fold, alike on every runtime"):
    def found(spelling: String, asked: String): Set[Place] =
      rows(Placement(Markets("market", "X"), "Market", Set(spelling), None, Effective(d2020))).named(asked, d2026)
    assertEquals(found("\u00DCr\u00FCmqi", "\u00DCR\u00DCMQI"), Set(Markets("market", "X")))
    // VITHKUQI CAPITAL LETTER A (U+10570) and SMALL LETTER A (U+10597).
    assertEquals(found("\uD801\uDD70", "\uD801\uDD97"), Set(Markets("market", "X")))
    // BERIA ERFE CAPITAL LETTER ARKAB (U+16EA0) and SMALL LETTER ARKAB (U+16EBB), from Unicode 17.0.
    assertEquals(found("\uD81B\uDEA0", "\uD81B\uDEBB"), Set(Markets("market", "X")))
    // Turkish spellings: the dotted capital I (U+0130) and the dotless small i (U+0131) fold to i.
    assertEquals(found("Diyarbak\u0131r", "D\u0130YARBAKIR"), Set(Markets("market", "X")))
    assertEquals(found("\u0130stanbul", "ISTANBUL"), Set(Markets("market", "X")))

  test("a parent placed under its own descendant is a cycle, reported with its members and its first day"):
    val result = Places.of
      (
        Placement(Union("part", "A"), "Part", Set("A"), Some(Union("part", "B")), Effective(d2020)),
        Placement(Union("part", "B"), "Part", Set("B"), None, Effective(d2020)),
        Placement(Union("part", "B"), "Part", Set("B"), Some(Union("part", "A")), Effective(d2024)),
        Placement(Union("part", "C"), "Part", Set("C"), None, Effective(Date(2025, 7, 9)))
      )
    assertEquals(result, Left(Places.Error.Rows(Vector(Places.Error.Cycle(Set(0, 2), d2024)))))

  test("a parent whose placement ends before its child's is dangling from the day it ends"):
    assertEquals
      (
        Places.of
          (
            Placement(Union("union", "U"), "Union", Set("U"), None, Effective(Date(2020, 1, 1), Date(2024, 1, 1))),
            Placement(Union("part", "P"), "Part", Set("P"), Some(Union("union", "U")), Effective(d2020))
          ),
        Left(Places.Error.Rows(Vector(Places.Error.Dangling(1, d2024))))
      )

  test("an issue still standing on a later change day is reported once, on its first day"):
    assertEquals
      (
        Places.of
          (
            Placement(Union("union", "U"), "Union", Set("U"), None, Effective(Date(2020, 1, 1), Date(2024, 1, 1))),
            Placement(Union("union", "W"), "Union", Set("W"), None, Effective(Date(2019, 1, 1))),
            Placement(Union("part", "P"), "Part", Set("P"), Some(Union("union", "W")), Effective(Date(2019, 1, 1), Date(2025, 1, 1))),
            Placement(Union("part", "P"), "Part", Set("P"), Some(Union("union", "U")), Effective(Date(2020, 1, 1)))
          ),
        Left(Places.Error.Rows(Vector(Places.Error.Dangling(3, d2024))))
      )

  test("a placement that resumes when a later one ends is checked on that day"):
    assertEquals
      (
        Places.of
          (
            Placement(Union("union", "U"), "Union", Set("U"), None, Effective(Date(2020, 1, 1), Date(2023, 1, 1))),
            Placement(Union("union", "W"), "Union", Set("W"), None, Effective(d2020)),
            Placement(Union("part", "P"), "Part", Set("P"), Some(Union("union", "U")), Effective(d2020)),
            Placement(Union("part", "P"), "Part", Set("P"), Some(Union("union", "W")), Effective(Date(2022, 1, 1), Date(2024, 1, 1)))
          ),
        Left(Places.Error.Rows(Vector(Places.Error.Dangling(2, d2024))))
      )

  test("a foreign or inverted parent, a blank category and a containment inside one hierarchy are reported together"):
    val inside = Containment(Union("part", "P"), Union("union", "U"), Effective(d2020))
    assertEquals
      (
        Places.of
          (
            Vector
              (
                Placement(Union("union", "U"), "Union", Set("U"), None, Effective(d2020)),
                Placement(Union("part", "P"), " ", Set("P"), Some(Union("union", "U")), Effective(d2020)),
                Placement(Union("union", "V"), "Union", Set("V"), Some(Union("part", "P")), Effective(d2020)),
                Placement(Union("region", "R"), "Region", Set("R"), Some(isoTZ), Effective(d2020)),
                Placement(isoTZ, "Country", Set("TZ"), None, Effective(d2020))
              ),
            Vector(inside)
          ),
        Left(Places.Error.Rows(Vector(Places.Error.Category(1), Places.Error.Inverted(2), Places.Error.Foreign(3), Places.Error.Within(0))))
      )
    assertEquals
      (
        Places.of(Placement(Markets("market", "M1"), "Market\u00A0", Set("M1"), None, Effective(d2020))),
        Left(Places.Error.Rows(Vector(Places.Error.Category(0))))
      )

  test("an ISO 3166-2 subdivision under a territory, or another territory's subdivision, its code does not begin with is refused"):
    assertEquals
      (
        Places.of
          (
            Placement(isoKE, "Country", Set("Kenya"), None, Effective(d2020)),
            Placement(isoTZ, "Country", Set("Tanzania"), None, Effective(d2020)),
            Placement(ke28, "County", Set("Mombasa"), Some(isoTZ), Effective(d2020)),
            Placement(tz02, "Region", Set("Dar es Salaam"), Some(isoTZ), Effective(d2020)),
            Placement(ke01, "County", Set("Baringo"), Some(tz02), Effective(d2020))
          ),
        Left(Places.Error.Rows(Vector(Places.Error.Prefix(2), Places.Error.Prefix(4))))
      )

  test("an ISO 3166-2 subdivision placed under its own territory needs no row for the territory; under another subdivision it dangles"):
    assertEquals
      (Places.of(Placement(ke28, "County", Set("Mombasa"), Some(isoKE), Effective(d2020))).map(_.containing(ke28, d2026)),
       Right(Vector(isoKE)))
    assertEquals
      (
        Places.of(Placement(ke28, "County", Set("Mombasa"), Some(ke01), Effective(d2020))),
        Left(Places.Error.Rows(Vector(Places.Error.Dangling(0, d2020))))
      )

  test("an ISO 3166-2 code with no row lies within the territory it begins with"):
    assertEquals(Places.empty.containing(ke28, d2026), Vector(isoKE))
    assertEquals(Places.empty.parent(ke28, d2026), Some(isoKE))
    assertEquals(rows(Placement(ke28, "County", Set("Mombasa"), None, Effective(d2020))).ancestors(ke28, d2026), Vector(isoKE))
    assertEquals(Places.empty.parent(isoKE, d2026), None)

  test("a place comes before every place containing it, coextensive places once each, and a containment ends by its own until"):
    val joined = Places
      .of
        (
          placements,
          Vector
            (
              Containment(tz15, zanzibarPart, Effective(d2020)),
              Containment(tz02, mainlandPart, Effective(Date(2020, 1, 1), Date(2024, 1, 1))),
              Containment(isoTZ, union, Effective(d2020)),
              Containment(union, isoTZ, Effective(d2020))
            )
        )
      .fold(e => fail(e.getMessage), identity)
    assertEquals(joined.containing(tz15, d2026), Vector(zanzibarPart, isoTZ, union))
    assertEquals(joined.containing(tz02, d2026), Vector(isoTZ, union))
    assertEquals(joined.containing(tz02, d2020), Vector(mainlandPart, isoTZ, union))

  test("the placement in force on a day is the one the walk reads"):
    assertEquals(places.at(zanzibar, d2026).map(_.category), Some("Region"))
    assertEquals(places.at(zanzibar, Date(2019, 1, 1)), None)
    assertEquals(places.names(zanzibarPart, d2026), Set("Zanzibar", "Tanzania Zanzibar"))
end PlaceSuite
