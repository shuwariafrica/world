---
title: Introduction
---

`world` holds the real-world vocabulary programs reason in - civil time and zones, calendars and
deadlines, identifiers, places and jurisdictions, statutory rules, personal-data classification,
quantities, and network names - as Scala 3 types that compute exactly and refuse bad input with typed
values. It is published for the JVM, Scala.js and Scala Native, and serves each to its full capability.

## Adding it to a build

| Module | What it holds | Depends on |
|---|---|---|
| `world-core` | civil time, the timeline and zones; calendars, recurrence, business days and statutory counting; exact ratios and rounding; identifiers and schemes; places and jurisdictions; statutory rule families; personal-data classification | - |
| `world-net` | IP addresses, zones, ports, socket addresses, networks, MAC addresses, domain names, hosts, origins, media types, IANA's special-purpose address table | `world-core` |
| `world-ip4s` | lossless conversions between `world-net`'s values and ip4s's | `world-net`, ip4s |
| `world-quantity` | kinds, measures, quantities and their arithmetic, unit code lists, durations on the time types | `world-core` |

```scala
libraryDependencies += "africa.shuwari" %%% "world-core" % "@VERSION@"
```

Depend on the module whose concepts you use; its dependencies arrive with it. Every module depends on
`africa.shuwari::boilerplate`, which supplies the typed-error base and the text codec contract. The
artefacts are built with Scala @SCALA3_VERSION@, Scala.js 1.23 and Scala Native 0.5.13, and need those
releases or later.

## How values are built

Every concept is built through the same doors:

- `apply` is total, or a literal checked while compiling: `Date(2026, 7, 23)`, `Offset("+03:00")`.
  A constant that is not a valid value is a compile error.
- `of` validates typed components: `Date.of(year, month, day)`.
- `parse` reads a wire form: `Date.parse("2026-07-23")`, `IP.parse("192.0.2.1")`.
- `from` resolves a code against what world ships: `Month.from(7)`.

`value` writes the wire form `parse` reads back, and each concept's `codec` is the
`boilerplate.ValueCodec` for configuration, headers and arguments.

```scala mdoc
import world.*

Date.parse("2026-02-30")
Date.parse("2026-02-30") match
  case Left(Date.Error.Day) => "no such day in February"
  case Left(other)          => other.getMessage
  case Right(day)           => day.value
```

A refusal is a value of the concept's sealed `Error` family, on `boilerplate.TypedError`, whose arms
name the constraint the input broke; it carries no stack trace and never repeats the input, so it is safe
to log. Nothing in world throws for bad input. Where a door can refuse in several ways its type lists
them, and a composition of doors lifts onto a typed effect channel unchanged.

## The data world ships

world ships concepts, not tables. Statutory rows, holiday lists, zone sets, authorities' identifier
rules and unit code lists are your program's own, supplied as values: they change by legislation and
assignment on their own schedules. The data world does carry is small and standard: IANA's IPv4 and IPv6
special-purpose address registries, behind `world.net.Special`, whose releases `Special.vintages` names;
and Unicode's white-space, control and format properties, which bound what a name or an open place code
may hold.

## The guides

- [Civil time and the timeline](time.md): dates, times, periods, instants, RFC 3339 stamps and zones.
- [Calendars, business days and deadlines](calendars.md): other calendars, recurrence, business
  calendars, statutory counting, opening hours, fiscal periods and day counts.
- [Identifiers and schemes](identifiers.md): one identifier type for every authority, and the rules
  that check them.
- [Places and jurisdictions](jurisdictions.md): hierarchies of places, and which authority holds a
  matter where.
- [Statutory rules](statutory.md): retention, residency, data-subject requests, breach notices and
  sensitive personal data.
- [Personal data](personal-data.md): what a value says about a person.
- [Quantities and measures](quantities.md): exact amounts, measures, conversions, whole counts and
  durations.
- [Network names and addresses](network.md): addresses, endpoints, networks, domain names, origins and
  media types, and the ip4s conversions.

The API reference is generated from the sources and published beside these guides.
