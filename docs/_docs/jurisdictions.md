---
title: Places and jurisdictions
---

Which authority holds a matter at a place is a fact about the place and the matter together, never
about a country code: within ISO `TZ`, value added tax is the Zanzibar Revenue Authority's over
Zanzibar and the Tanzania Revenue Authority's over the mainland, while income tax is the TRA's over
both. `world-core` models the places your program cares about, the hierarchies they sit in, and the
competences filed over them. The rows are yours; world ships the shapes and ISO 3166's code form.

```scala mdoc:silent
import world.*
```

## Hierarchies and places

A `Hierarchy` is one authority's set of places for one purpose, with its own levels and codes: an
electoral commission's counties and constituencies, a land registry's units, ISO 3166's territories and
subdivisions, or your own reading of a territory. A territory keeps several at once, and a code names a
place only at its level of its hierarchy. `ISO3166.Codes("subdivision", "TZ-15")` is a literal checked
while compiling; a code read at run time goes through `Place.parse`, normalised by the level's form:

```scala mdoc
Place.parse(ISO3166.Codes, "subdivision", "tz-15").map(_.code)
Place.parse(ISO3166.Codes, "subdivision", "TZ-1234")
```

A hierarchy you declare in source is an object whose levels the compiler reads, so its place literals
are checked while compiling; one read from rows is `Hierarchy.of`, and its places are read with
`Place.parse`. A level can carry a code form in the same rule vocabulary as an [identifier
scheme](identifiers.md).

## Placements and containment

`Places` holds your placements - a place's kind, the names its authority spells it by, its parent and
the days the row is in force - and your containments, which say a place of one hierarchy lies within a
place of another. `Places.of` validates the rows whole and reports every issue at once, each by its
row's index: a parent in another hierarchy, a cycle on some day, a parent with no placement in force.

Here is a consumer's reading of the United Republic, its two parts and a region, with the competences
over it, the Zanzibar Revenue Board's VAT competence ending the day the ZRA Act was assented to:

```scala mdoc:silent
object URT extends Authority("United Republic of Tanzania")
object TRA extends Authority("Tanzania Revenue Authority")
object ZRB extends Authority("Zanzibar Revenue Board")
object ZRA extends Authority("Zanzibar Revenue Authority")

val since2020 = Effective(Date(2020, 1, 1))

val union = for
  parts    <- Hierarchy.of(URT, "constituent parts", Hierarchy.Level("union"), Hierarchy.Level("part"), Hierarchy.Level("region"))
  tz       <- Place.parse(parts, "union", "TZ")
  zanzibar <- Place.parse(parts, "part", "TZ/ZNZ")
  mainland <- Place.parse(parts, "part", "TZ/MAINLAND")
  west     <- Place.parse(parts, "region", "TZ-15")
  places <- Places.of(
    Placement(tz, "Union", Set("United Republic"), None, since2020),
    Placement(zanzibar, "Part", Set("Zanzibar", "Tanzania Zanzibar"), Some(tz), since2020),
    Placement(mainland, "Part", Set("Mainland Tanzania", "Tanzania Bara"), Some(tz), since2020),
    Placement(west, "Region", Set("Mjini Magharibi"), Some(zanzibar), since2020)
  )
yield (
  west,
  places,
  Jurisdictions(
    places,
    Competence(tz, Jurisdiction(TRA, Tax.Income), since2020),
    Competence(mainland, Jurisdiction(TRA, Tax.VAT), since2020),
    Competence(zanzibar, Jurisdiction(ZRB, Tax.VAT), Effective(Date(2020, 1, 1), Date(2022, 12, 29))),
    Competence(zanzibar, Jurisdiction(ZRA, Tax.VAT), Effective(Date(2022, 12, 29)))
  )
)
```

The walks over the rows answer for a day: the ancestors, every place containing a place across
hierarchies, the names in force, and the places a spelling names. Matching is by code within a
hierarchy; a spelling only finds places.

```scala mdoc
union.map((west, places, _) => places.ancestors(west, Date(2026, 1, 1)).map(_.code))
union.map((_, places, _) => places.named("Tanzania Bara", Date(2026, 1, 1)).map(_.code))
```

## Who holds a matter

`Jurisdictions.at` answers with every jurisdiction in force at the place, or at a place containing it,
whose matter concerns the one asked, nearest place first. Asked at `Tax`, every tax competence answers;
asked at `Tax.VAT`, a competence filed under `Tax` answers too:

```scala mdoc:silent
def holders(ruling: Statutory.Ruling[Vector[Jurisdiction]]): String = ruling match
  case Statutory.Ruling.Stated(found)   => found.map(j => s"${j.authority.name} (${j.matter.name})").mkString(", ")
  case Statutory.Ruling.Silent(statute) => s"no authority, per ${statute.instrument} ${statute.provision}"
  case Statutory.Ruling.Unread          => "nothing known"
```

```scala mdoc
union.map((west, _, js) => holders(js.at(west, Tax.VAT, Date(2026, 1, 1))))
union.map((west, _, js) => holders(js.at(west, Tax.VAT, Date(2022, 12, 28))))
union.map((west, _, js) => holders(js.at(west, Tax, Date(2026, 1, 1))))
```

The answer is a `Statutory.Ruling`, which keeps three answers apart: a row states who holds the
matter; the instruments you read give it to no authority there (a `Jurisdictions.Silent` row, citing
what was read - a territory that levies no VAT); or nothing is known, which is neither. A
[statutory rule](statutory.md) or an [identifier scheme](identifiers.md) is filed under the
jurisdiction this resolution returns.
