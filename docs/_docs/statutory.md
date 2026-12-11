---
title: Statutory rules
---

How long a record must be kept, where it must sit, how long a data subject's request may take and
what a breach notice owes are each a statute's answer, and statutes change by legislation on no
schedule. `world-core` holds the vocabulary for these rule families and the resolution over them;
the tables are your rows, each filed under the [jurisdiction](jurisdictions.md) whose law it states.

```scala mdoc:silent
import world.*
```

## Three answers, not two

Every family answers with a `Statutory.Ruling`: a row in force states the rule; the instrument was read
and provides none (a verified negative, citing what was read); or no row covers the question, so
nothing is known. An erasure job may erase where the law keeps nothing, and must keep where nothing is
known, so the two absences are never merged. Rows are dated with `Effective`, and the row in force on a
day is the latest to start on or before it, a later row superseding what it amends.

## Retention

A retention rule keys on a jurisdiction and a record class, optionally an entity kind, and states a
term: a period from a start its instrument names, until a dated event of the record, or the later of
both. A period counts as its instrument's words count it, under the jurisdiction's month reckoning.

Tanzania's mainland keeps tax records "five years from the relevant date", the end of the tax period
for VAT, counted under its interpretation act; Zanzibar keeps them "a period of seven years" and states
no start, so the period cannot be shown to have run and the record is kept:

```scala mdoc:silent
import Statutory.Retention.{Period, Rule, Start, Term}

object TRA extends Authority("Tanzania Revenue Authority")
object ZRA extends Authority("Zanzibar Revenue Authority")

val mainlandVAT = Jurisdiction(TRA, Tax.VAT)
val zanzibarVAT = Jurisdiction(ZRA, Tax.VAT)

val retention = Statutory.Retention.Table[String, String, String](
  Vector(
    Rule(
      mainlandVAT,
      "tax records",
      None,
      Term.Fixed(Period(Months(60), Start.After("tax period end"), Counting.Start.Exclusive, Counting.Reckoning.Whole)),
      Statutory.Statute("Tax Administration Act, Cap. 438", "s.43(3), (6)(b)"),
      Effective(Date(2020, 1, 1))
    ),
    Rule(
      zanzibarVAT,
      "tax records",
      None,
      Term.Fixed(Period(Months(84), Start.Unstated, Counting.Start.Exclusive, Counting.Reckoning.Whole)),
      Statutory.Statute("Tax Administration and Procedures Act, No. 7 of 2009", "s.22(4)"),
      Effective(Date(2022, 12, 29))
    )
  )
)

// The dated events this program's records carry.
val events = Map("tax period end" -> Date(2026, 3, 31))
```

```scala mdoc
retention.rule(mainlandVAT, "tax records", "company", Date(2026, 7, 23)) match
  case Statutory.Ruling.Stated(rule) => rule.term.lapses(Date(2026, 3, 15), events.get).map(_.map(_.value))
  case other                         => Left(other)
retention.rule(zanzibarVAT, "tax records", "company", Date(2026, 7, 23)) match
  case Statutory.Ruling.Stated(rule) => rule.term.lapses(Date(2026, 3, 15), events.get).map(_.map(_.value))
  case other                         => Left(other)
retention.rule(zanzibarVAT, "tax records", "company", Date(2022, 1, 1))
```

`lapses` is the first day the record may go; `None` means the term has not begun to run.

## Residency

A residency rule says where a statute requires records to sit: within the jurisdiction's own scope
alone (`Exclusive`), or anywhere provided a copy that serves a demand is kept there (`ServingCopy`).
Zanzibar's provision continues that tax records "shall in no case be moved out of Zanzibar":

```scala mdoc:silent
val residency = Statutory.Residency.Table[String](
  Vector(
    Statutory.Residency.Rule(
      zanzibarVAT,
      None,
      Statutory.Residency.Mode.Exclusive,
      Statutory.Statute("Tax Administration and Procedures Act, No. 7 of 2009", "s.22(4)"),
      Effective(Date(2022, 12, 29))
    )
  )
)
```

```scala mdoc
residency.rule(zanzibarVAT, "tax records", Date(2026, 7, 23)) match
  case Statutory.Ruling.Stated(rule) => rule.mode
  case other                         => other
```

A row with no record class binds every record; a statute naming several classes is a row for each.

## Data-subject requests and breach notices

A response rule gives the time a controller has to answer a request kind - access, portability,
erasure, rectification, restriction, objection - as a `Counting.Limit`: whether the clock waits for
identity or a fee, whether a request for more information pauses it, how it may be extended, and the
separate limit for a refusal notice where a statute sets one. Kenya's regulations give fourteen days
for an erasure and seven for a refusal notice:

```scala mdoc:silent
object ODPC extends Authority("Office of the Data Protection Commissioner")

val kenyaPrivacy = Jurisdiction(ODPC, Privacy)
val responses = Statutory.Response.Table(
  Vector(
    Statutory.Response.Rule(
      kenyaPrivacy,
      Statutory.Response.Request.Erasure,
      Counting.Limit.Days(Days(14)),
      Set.empty,
      waits = false,
      pausable = false,
      None,
      Some(Counting.Limit.Days(Days(7))),
      Statutory.Statute("Data Protection (General) Regulations 2021", "reg. 12(3), reg. 11(6)"),
      Effective(Date(2022, 1, 14))
    )
  )
)
```

```scala mdoc
responses.rule(kenyaPrivacy, Statutory.Response.Request.Erasure, Date(2026, 7, 23)) match
  case Statutory.Ruling.Stated(rule) => (rule.initial, rule.refusal)
  case other                         => other
responses.rule(kenyaPrivacy, Statutory.Response.Request.Portability, Date(2026, 7, 23))
```

The limit is counted under the jurisdiction's [counting convention](calendars.md#statutory-periods).
A breach rule states what each party owes - the processor to the controller, the controller to the
authority and to the data subjects - as a notice against the statute's standard of time, within a
ceiling where the statute sets one, and the risk at which the authority and the subjects are owed one.

## Sensitive personal data

The categories of personal data a statute protects further - the GDPR's special categories, the
sensitive personal data of Kenya's Data Protection Act - are that statute's own list, and the lists
differ: Kenya's names property details, marital status and family details, which the GDPR's does not. A
`Statutory.Sensitive.Table` holds the lists per jurisdiction, and a rule's `protects` gives the
categories of a value's [classification](personal-data.md) it protects further.
