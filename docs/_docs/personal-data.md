---
title: Personal data
---

Redaction, retention, transfer and logging decisions all start from one question: what does this value
say about a person? `world-core` answers it per type, under the convergent statutory definition of
personal data (information relating to an identified or identifiable natural person, in the GDPR's
article 4(1) and Kenya's Data Protection Act 2019 section 2). Which of a value's categories a statute
protects further is that [statute's answer](statutory.md#sensitive-personal-data), never
the value's.

```scala mdoc:silent
import world.*
```

## Classifications

A `Classification` is `None`, for a value about no person, or `Personal` with the categories it
reveals. world names the categories the statutes list - origin, politics, belief, union membership,
genetic and biometric data, health, sex life and orientation, sex, criminal records, property, marital
status and family details - and a category of your own is a literal or `Category.of`. Two values held
together reveal what either reveals:

```scala mdoc
import Classification.Category

val diagnosis = Classification.personal(Category.Health)
val contact = Classification.personal()
diagnosis.and(contact)
Classification.None.and(contact)
Category.of(" ")
```

## Classified types

`Classified[A]` is the type class that redaction, retention and transfer code reads. world ships
instances in the companions of `Date`, `Moment`, `Stamp`, the identifier families and every world-net
type: a tax, national or account identifier, an IP address, a host or a MAC address is personal, while a
date, an institution's identifier, a domain name or a media type is not. Other world types, a quantity
among them, carry none.

```scala mdoc
summon[Classified[Date]].classification
summon[Classified[world.net.IP]].classification
```

Your own types join with one line, or with a class per field where a record mixes them; the record
reveals what any field reveals:

```scala mdoc:silent
final case class Diagnosis(code: String)
given Classified[Diagnosis] = Classified(Classification.personal(Category.Health))

final case class Invoice(number: String, customer: String, total: BigDecimal)
given Classified[Invoice] = Classified(
  "number" -> Classification.None,
  "customer" -> Classification.personal(),
  "total" -> Classification.None
)
```

```scala mdoc
summon[Classified[Invoice]].classification
summon[Classified[Invoice]].fields.filter(_._2 != Classification.None).map(_._1)
```

The instances carry the natural-person reading. South Africa's POPIA also reaches identifiable
juristic persons; a program under it raises an organisation-bearing type with a local instance.
