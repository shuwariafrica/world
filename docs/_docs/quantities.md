---
title: Quantities and measures
---

`world-quantity` holds amounts of things: stock and invoice lines in a measure, conversions between
measures, data sizes, billable durations. Amounts are exact rationals, so converting and comparing
never lose precision, and every rounding is a call the code makes. It depends on `world-core` alone.

```scala mdoc:silent
import world.*
import world.quantity.*

// How the examples below show a quantity: its amount to three places and its measure's symbol.
def show(q: Quantity[?]): String = s"${q.amount.decimal(3, Rounding.HalfEven)} ${q.measure.symbol}"
```

## Exact amounts

A `Ratio` is an exact rational number: the type amounts, factors and day-count fractions compute in.
A decimal expands only at an explicit scale and rounding mode, and a binary floating-point value is
refused at compile time, since `0.1d` is not the decimal 0.1:

```scala mdoc
val third = Ratio(1, 3)
(third * 3).exact
third.decimal(4, Rounding.HalfUp)
Ratio(BigDecimal("2.50")).exact
```

## Kinds and measures

A `Kind` is what amounts are comparable along - mass, volume, length, area, count, duration, energy and
data ship - and a `Measure` is a unit within a kind, with an exact factor to the kind's base. world
ships SI and IEC units, the exactly defined non-metric ones, and the counts pair, dozen and gross. A
packaging measure of your own is a literal, its symbol and factor checked while compiling; one read
from data goes through `Measure.of`.

```scala mdoc:silent
val crate = Measure(Kind.Count, "crate24", 24)
val sacks = Kind("sacks")
```

```scala mdoc
show(crate(3).in(Measure.Each))
Measure.of(Kind.Mass, "", Ratio.One)
Kind.of("mass")
```

A kind read from data is a value, and two kinds with one name are one kind; a shipped kind's name is
refused by `Kind.of` and found by `Kind.from`.

## Quantities

A quantity keeps the measure it was given, so three dozen stays three dozen on the invoice line, and
compares and converts exactly. Where the kind is known while compiling, as `Quantity[Kind.Mass]`, two
quantities add and compare directly, and a mass plus a length does not compile:

```scala mdoc:silent
val bag = Measure.Kilogram(BigDecimal("2.5"))
```

```scala mdoc
show(bag + Measure.Gram(750))
show(Measure.Pound(1).in(Measure.Gram))
Measure.Dozen(1) =~ Measure.Each(12)
show(Measure.GallonUS(1).in(Measure.Litre))
show(Measure.GallonImperial(1).in(Measure.Litre))
```

Where the kind is known only at run time, as on a document line whose unit came from a row, the
quantity is a `Quantity[Kind]`, and a pair of different kinds is a typed refusal. `in[K]` re-enters the
static arm:

```scala mdoc:silent
val line: Quantity[Kind] = Measure.Litre(2).dynamic
```

```scala mdoc
(line + Measure.Kilogram(1).dynamic).isLeft
line.in[Kind.Volume].map(show)
```

## Whole counts

A buffer holds whole bytes, and a configured size is a quantity. `whole` gives the quantity as a whole
count of a measure within a span, refusing a fractional count and one outside the span:

```scala mdoc
Measure.Kibibyte(4).whole(Measure.Byte, (0L, Int.MaxValue.toLong))
Measure.Kibibyte(Ratio(3, 2)).whole(Measure.Kibibyte)
Measure.Gibibyte(4).whole(Measure.Byte, (0L, Int.MaxValue.toLong))
Measure.Megabyte(1).in(Measure.Byte) =~ Measure.Mebibyte(1).in(Measure.Byte)
```

IEC 80000-13 fixes 1 MB at 10^6 bytes and 1 MiB at 2^20, so the decimal and binary measures are
different measures.

## Conversions a product declares

Converting between kinds needs a fact the product states - a supplier sells by the kilogram, the shelf
by the piece - captured once as a `Conversion` and applied explicitly:

```scala mdoc:silent
val intake = Conversion.of(Measure.Kilogram(5), Measure.Each(3))
```

```scala mdoc
intake.map(c => show(Measure.Kilogram(20).via(c)))
```

## Durations

Durations are quantities of the duration kind, and the time types take them: a civil date-time and an
instant at whole seconds, a moment to the nanosecond. A sub-second remainder on a type that does not
carry one is refused, so the rounding is the caller's:

```scala mdoc
(DateTime("2026-07-23T22:00") + Measure.Hour(10)).map(_.value)
show((DateTime("2026-07-24T06:30") - DateTime("2026-07-23T22:00")).in(Measure.Hour))
(Instant.seconds(0) + Measure.Millisecond(1500)).isLeft
show(Moment("1700000000.25") - Moment("1700000000"))
```

`length` on a `Window` of date-times, instants or moments is its duration.

## An authority's unit codes

An invoice line or a fiscal document names its unit by an authority's code. `Measure.Codes` holds a
code list you supply: each code names a measure, a measure listed under several codes reads from each
and is written as the first, and `Codes.of` refuses the rows with every issue at once, by row index.
world ships no list:

```scala mdoc:silent
val box = Measure(Kind.Count, "box12", 12)
val units = Measure.Codes.of(
  "KG" -> Measure.Kilogram.dynamic,
  "U" -> Measure.Each.dynamic,
  "PCE" -> Measure.Each.dynamic,
  "BX" -> box.dynamic
)
```

```scala mdoc
units.map(_.at("PCE").map(_.symbol))
units.map(_.code(Measure.Each))
Measure.Codes.of("U" -> Measure.Each.dynamic, " L" -> Measure.Litre.dynamic, "U" -> Measure.Gram.dynamic)
```
