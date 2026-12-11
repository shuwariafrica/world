---
title: Where each concept lives
---

| You want | Package and module | Guide |
|---|---|---|
| `Date`, `Time`, `DateTime`, `YearMonth`, `Month`, `Weekday`, `Week`, `Days`, `Weeks`, `Months`, `Years`, `Overflow` | `world`, `world-core` | [Civil time](../time.md) |
| `Instant`, `Moment`, `Offset`, `Stamp`, `Interval`, `Window`, `Zone`, `Trading` | `world`, `world-core` | [Civil time](../time.md) |
| `Calendar`, `Recurrence`, `BusinessCalendar`, `Counting`, `OpeningHours`, `Fiscal`, `Basis` | `world`, `world-core` | [Calendars and deadlines](../calendars.md) |
| `Matter` and its tree (`Tax`, `National`, `Account`, `Institution`, `Reference`, `Product`, `Monetary`, `Post`, `Privacy`), `Authority`, `Identifier`, `Scheme`, `Schemes` | `world`, `world-core` | [Identifiers](../identifiers.md) |
| `Effective`, `Jurisdiction`, `Hierarchy`, `ISO3166`, `Place`, `Placement`, `Containment`, `Places`, `Competence`, `Jurisdictions` | `world`, `world-core` | [Places and jurisdictions](../jurisdictions.md) |
| `Statutory` (`Ruling`, `Statute`, `Retention`, `Residency`, `Response`, `Breach`, `Sensitive`) | `world`, `world-core` | [Statutory rules](../statutory.md) |
| `Classification`, `Classified` | `world`, `world-core` | [Personal data](../personal-data.md) |
| `Ratio`, `Rounding`, `Undefined` | `world`, `world-core` | [Quantities](../quantities.md#exact-amounts) |
| `Vintage` | `world`, `world-core` | [Introduction](../index.md#the-data-world-ships) |
| `Kind`, `Measure`, `Measure.Codes`, `Quantity`, `Conversion` | `world.quantity`, `world-quantity` | [Quantities](../quantities.md) |
| `IP`, `Scope`, `Scoped`, `Port`, `SocketAddress`, `Network`, `Assignment`, `MAC`, `Domain`, `Host`, `Origin`, `MediaType`, `Special` | `world.net`, `world-net` | [Network names](../network.md) |
| `toIp4s`, `toWorld` | `world.ip4s`, `world-ip4s` | [Network names](../network.md#converting-to-and-from-ip4s) |
