# `world` - Real-World Concepts for Scala

---

<table>
  <tr>
    <td>
      <a href="https://opensource.org/licenses/Apache-2.0">
        <img src="https://img.shields.io/badge/Licence-Apache%202.0-blue.svg" alt="Licence">
      </a>
    </td>
    <td>
      <a href="https://github.com/shuwariafrica/world/actions/workflows/ci.yml">
        <img src="https://github.com/shuwariafrica/world/actions/workflows/ci.yml/badge.svg" alt="ci">
      </a>
    </td>
  </tr>
</table>

Civil time and zones, calendars and statutory deadlines, identifiers and the schemes that check them, places
and jurisdictions, statutory rules, personal-data classification, quantities, and network names - as Scala 3
types that compute exactly and refuse bad input with typed values. Published for the JVM, Scala.js and Scala
Native.

> **Status:** pre-release and under active development. The API is not yet stable.

```scala
libraryDependencies += "africa.shuwari" %%% "world-core" % "<version>"
```

---

## Modules

| Module | What it holds |
|---|---|
| `world-core` | civil time, the timeline and zones; calendars, recurrence, business days and statutory counting; exact ratios; identifiers and schemes; places and jurisdictions; statutory rule families; personal-data classification |
| `world-net` | IP addresses and zones, ports, socket addresses, networks, MAC addresses, domain names, hosts, origins, media types, and IANA's special-purpose address table |
| `world-ip4s` | lossless conversions between `world-net`'s values and ip4s's |
| `world-quantity` | kinds, measures, quantities, unit code lists, and durations on the time types |

`world-net` and `world-quantity` each depend on `world-core` alone.

---

## What it does

**Civil time that names its policy.** A literal is checked while compiling, and adding a month to the 31st
takes the overflow policy at the call site.

```scala
Date(2026, 1, 31).plus(Months(1), Overflow.Constrain) // 2026-02-28
Date(2008, 2, 29).years(Date(2026, 2, 28))           // 18
Stamp.parse("2026-07-23T11:30:05-00:00")              // UTC, the writer's offset unknown
```

**Deadlines counted as a statute counts them.** A business calendar is your holiday list; a counting
convention is the jurisdiction's rule for whether the event's day counts, whether a short period skips rest
days and where a last day falls. The [calendars guide](https://dev.shuwari.africa/world/docs/calendars.html)
counts Kenya's Cap. 2 s.57 periods to the day.

**One identifier type for every authority.** A tax number is an `Identifier[Tax, A]` whatever authority `A`
issued it, checked by the rows that authority publishes.

```scala
KRA.PIN.parse("a 123456789 z") // Right(A123456789Z), under the scheme you declare for the KRA PIN
```

**Jurisdictions, not country codes.** Within one ISO code, VAT is one authority's over Zanzibar and
another's over the mainland, and each answer is dated.

**Quantities that keep their measure.** Three dozen stays three dozen on the invoice line while comparing and
converting exactly, and a configured size becomes the whole bytes a buffer holds, or a typed refusal.

```scala
Measure.Kibibyte(4).whole(Measure.Byte, (0L, Int.MaxValue.toLong)) // Right(4096)
Measure.Kilogram(1) + Measure.Metre(1)                            // does not compile
```

**Network names read strictly.** `127.1` is not loopback, a zone on a global address is refused, and an SSRF
guard sees an IPv4-mapped address as the IPv4 address it reaches.

---

## Documentation

The [guides](https://dev.shuwari.africa/world/docs) and the [API reference](https://dev.shuwari.africa/world).

## Data and attribution

world ships concepts, not tables: statutory rows, holiday lists, zone sets and authorities' rules are your
program's own. The reference data it embeds - IANA's special-purpose address registries and Unicode character
properties - is credited in [NOTICE](NOTICE), which also travels inside every artefact at `META-INF/NOTICE`.

## Licence

Licensed under the Apache Licence, Version 2.0. See [LICENSE](LICENSE).
