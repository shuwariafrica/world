---
title: Identifiers and schemes
---

A tax number, a national identity number, an account number and a trade item's key are one concept
in `world-core`: an `Identifier[M, A]`, a string authority `A` issued in matter `M`. A KRA PIN and a
TRA TIN are both tax identifiers, told apart by their authority in the type, so a slot says which
matters it accepts and a value carries who issued it. The rules an authority publishes for its
identifiers are a `Scheme`, which one engine reads. world ships the vocabulary and no authority's
rows: your program declares the schemes it accepts.

```scala mdoc:silent
import world.*
```

## Declaring a scheme

A scheme is an object in its authority's body: a normalisation (separators to strip, a case fold), one
or more rows of a mask over the normalised string, and a check. The Kenya Revenue Authority publishes
its PIN's structure and no check, and one PIN serves every tax, so the scheme is typed at `Tax`:

```scala mdoc:silent
object KRA extends Authority("Kenya Revenue Authority"):
  object PIN extends Scheme(KRA, Tax, "KRA PIN"):
    protected inline def rules: Scheme.Rules = Scheme.Rules(
      Scheme.Normalisation(" ", Scheme.Fold.Upper),
      Vector(Scheme.Segment.Run("AP", 1, 1), Scheme.Segment.Run("0-9", 9, 9), Scheme.Segment.Run("A-Z", 1, 1)),
      Scheme.Check.None
    )
    protected val active: Scheme.Rules = rules
```

`parse` normalises, then checks characters, length, structure and the check in that order, and refuses
with the first that fails. A refusal never repeats the input, so it is safe to log:

```scala mdoc
KRA.PIN.parse("a 123456789 z").map(_.value)
KRA.PIN.parse("B123456789Z")
KRA.PIN.parse("A12345678Z")
```

In code that uses a declared scheme, a literal is checked while compiling and emitted already
canonical, so `KRA.PIN("p123456789m")` is the identifier `P123456789M` and `KRA.PIN("P12345")` is a
compile error naming the rule it breaks.

## Slots that say which matters they take

The matters form a hierarchy - `Tax`, with `Tax.VAT`, `Tax.Income`, `Tax.PAYE` and `Tax.Payer` under
it, beside `National`, `Account`, `Institution`, `Reference` and `Product` - and a slot bounds its
matter parameter:

```scala mdoc:silent
// Any tax registration, from any authority.
def taxpayer[M <: Tax, A <: Authority & Singleton](id: Identifier[M, A]): String = id.value
// A VAT registration, or a number that serves every tax.
def vatInvoice[M >: Tax.VAT <: Tax, A <: Authority & Singleton](id: Identifier[M, A]): String = id.value
```

```scala mdoc
KRA.PIN.parse("A123456789Z").map(vatInvoice)
```

A PIN typed at `Tax` enters both slots; an income-tax-only registration would enter the first and not
the second, and a national identity number neither. A matter of your own, such as a local levy, is a
trait and object pair under its parent, or `Matter.of(parent, name)` when it comes from data.

## Check digits

The check families are named apart because they are routinely confused: `Luhn`, ISO 7064 `Mod97` and
`Mod1110`, a `Weighted` sum, and a `Cyclic` weighting such as GS1's mod-10. Each reads only the
alphabet it defines, so a character outside it fails the check rather than being given a value.

A scheme can also be built at run time from rows read from data, with `Scheme.of`, which refuses rules
that could accept nothing or check nothing. `of(body)` completes a body with its check, for a serial
your system allocates or an account a bank assigns:

```scala mdoc:silent
object GS1 extends Authority("GS1")

val gtin13 = Scheme.of(
  GS1,
  Product.Item,
  "GTIN-13",
  Scheme.Rules(
    Scheme.Normalisation("", Scheme.Fold.Preserve),
    Vector(Scheme.Segment.Run("0-9", 13, 13)),
    Scheme.Check.Cyclic(Vector(3, 1), 10, Scheme.Anchor.Right, "")
  )
)
```

```scala mdoc
gtin13.flatMap(_.parse("4006381333931")).map(_.value)
gtin13.flatMap(_.parse("4006381333937"))
gtin13.flatMap(_.of("400638133393")).map(_.value)
```

## Several forms under one scheme

Rows can be keyed by a prefix, so one scheme holds each form an authority publishes: an IBAN's country,
a VAT number's member state. The first row whose key prefixes the input and whose mask fits decides.
Two IBAN formats from the ISO 13616 registry:

```scala mdoc:silent
object SWIFT extends Authority("SWIFT")

val iban = Scheme.of(
  SWIFT,
  Account,
  "IBAN",
  Scheme.Rules(
    Scheme.Normalisation(" ", Scheme.Fold.Upper),
    Vector(
      Scheme.Row(
        "GB",
        Vector(
          Scheme.Segment.Text("GB"),
          Scheme.Segment.Run("0-9", 2, 2),
          Scheme.Segment.Run("A-Z", 4, 4),
          Scheme.Segment.Run("0-9", 14, 14)
        ),
        Scheme.Check.Mod97(Scheme.Anchor.Left)
      ),
      Scheme.Row(
        "DE",
        Vector(Scheme.Segment.Text("DE"), Scheme.Segment.Run("0-9", 20, 20)),
        Scheme.Check.Mod97(Scheme.Anchor.Left)
      )
    )
  )
)
```

```scala mdoc
iban.flatMap(_.parse("GB82 WEST 1234 5698 7654 32")).map(_.value)
iban.flatMap(_.parse("DE89 3704 0044 0532 0130 00")).map(_.value)
iban.flatMap(_.parse("GB83 WEST 1234 5698 7654 32"))
iban.flatMap(_.parse("FR14 2004 1010 0505 0001 3M02 606"))
```

## Which schemes apply where

`Schemes` files your schemes under the [jurisdictions](jurisdictions.md) that use them, so a capture
form can ask which identifiers a customer at a place may give for a matter on a day. One number can
serve several jurisdictions - a KRA PIN under KRA's VAT and income-tax competences alike - and a scheme
chosen at run time still parses into its own typed identifier.

Every identifier is classified by its matter for [personal-data](personal-data.md) handling: a tax,
identity or account number identifies a person who may be a natural person, and a trade item's key or
an institution's code identifies no one.
