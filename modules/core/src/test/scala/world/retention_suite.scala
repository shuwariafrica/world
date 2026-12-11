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

import world.Statutory.Breach
import world.Statutory.Residency
import world.Statutory.Response
import world.Statutory.Retention
import world.Statutory.Ruling
import world.Statutory.Sensitive
import world.Statutory.Statute
import world.rulesFixtures.*

import munit.FunSuite

// Every row here is the consumer's, cited to the instrument it states, with the day a deployment
// would give it.
class RetentionSuite extends FunSuite:

  private val companiesHouse = Jurisdiction(CompaniesHouse, Companies)
  private val kraTax = Jurisdiction(KRA, Tax)
  private val kenyaPrivacy = Jurisdiction(ODPC, Privacy)
  private val euPrivacy = Jurisdiction(EDPB, Privacy)
  private val ukPrivacy = Jurisdiction(ICO, Privacy)
  private val today = Date(2026, 8, 21)
  private val undated: RecordEvent => Option[Date] = _ => None

  // The UK's "from the date on which they are made" runs from the next day to the corresponding date
  // (Dodds v Walker).
  private def fromMade(months: Int) =
    Retention.Period(Months(months), Retention.Start.Made, Counting.Start.Exclusive, Counting.Reckoning.Corresponding)

  private def fixed(months: Int) = Retention.Term.Fixed(fromMade(months))

  // Kenya's Tax Procedures Act 2015 s.23(1)(c): five years from the end of the reporting period,
  // extended by s.23(3) until proceedings complete.
  private val taxTerm = Retention.Term.Later
    (
      Retention.Period
        (Months(60), Retention.Start.After(RecordEvent.ReportingPeriodEnd), Counting.Start.Exclusive, Counting.Reckoning.Corresponding),
      RecordEvent.ProceedingsComplete
    )

  private val register = Retention.Table[RecordClass, EntityKind, RecordEvent]
    (
      Vector
        (
          // Companies Act 2006 s.388(4): three years for a private company, six for a public one.
          Retention.Rule
            (companiesHouse,
             RecordClass.Accounting,
             Some(EntityKind.Private),
             fixed(36),
             Statute("Companies Act 2006", "s.388(4)(a)"),
             Effective(Date(2008, 4, 6))),
          Retention.Rule
            (companiesHouse,
             RecordClass.Accounting,
             Some(EntityKind.Public),
             fixed(72),
             Statute("Companies Act 2006", "s.388(4)(b)"),
             Effective(Date(2008, 4, 6))),
          Retention.Rule
            (kraTax,
             RecordClass.Tax,
             None,
             taxTerm,
             Statute("Tax Procedures Act 2015", "s.23(1)(c), s.23(3)"),
             Effective(Date(2016, 1, 19))),
          Retention.Rule(kraTax, RecordClass.Audit, None, fixed(12), Statute("exemplar", "first"), Effective(Date(2020, 1, 1))),
          Retention.Rule(kraTax, RecordClass.Audit, None, fixed(24), Statute("exemplar", "amended"), Effective(Date(2024, 1, 1)))
        )
    )

  private def term(r: Ruling[Retention.Rule[RecordClass, EntityKind, RecordEvent]]): Option[Retention.Term[RecordEvent]] = r match
    case Ruling.Stated(rule) => Some(rule.term)
    case _                   => None

  // What an erasure job does with each answer: keep until the term lapses, erase where the
  // instrument read keeps nothing, hold where nothing is known.
  private enum Erasure derives CanEqual:
    case Keep, Erase, Hold

  private def erasure
      (r: Ruling[Retention.Rule[RecordClass, EntityKind, RecordEvent]], made: Date, on: Date, dated: RecordEvent => Option[Date]): Erasure =
    r match
      case Ruling.Stated(rule) =>
        rule.term.lapses(made, dated) match
          case Right(Some(from)) if Ordering[Date].gteq(on, from) => Erasure.Erase
          case _                                                  => Erasure.Keep
      case Ruling.Silent(_) => Erasure.Erase
      case Ruling.Unread    => Erasure.Hold

  private val repeal = Statute("exemplar", "repealing act s.2")
  private val repealed = Retention.Table[RecordClass, EntityKind, RecordEvent]
    (
      Vector
        (
          Retention.Rule
            (kraTax, RecordClass.Tax, None, fixed(60), Statute("exemplar", "repealed"), Effective(Date(2020, 1, 1), Date(2024, 1, 1))),
          Retention.Silent(kraTax, RecordClass.Tax, None, repeal, Effective(Date(2024, 1, 1)))
        )
    )

  // Kenya's Data Protection (General) Regulations 2021 reg. 26(1): a serving copy in Kenya, all
  // records. Companies Act 2006 s.388(2): accounts kept abroad must be sent to and kept in the UK.
  private val residencies = Residency.Table[RecordClass]
    (
      Vector
        (
          Residency.Rule
            (kenyaPrivacy,
             None,
             Residency.Mode.ServingCopy,
             Statute("Data Protection (General) Regulations 2021", "reg. 26(1)"),
             Effective(Date(2022, 1, 14))),
          Residency.Rule
            (companiesHouse,
             Some(RecordClass.Accounting),
             Residency.Mode.ServingCopy,
             Statute("Companies Act 2006", "s.388(2)"),
             Effective(Date(2008, 4, 6)))
        )
    )

  private def mode(r: Ruling[Residency.Rule[RecordClass]]): Option[Residency.Mode] = r match
    case Ruling.Stated(rule) => Some(rule.mode)
    case _                   => None

  private val responses = Response.Table
    (
      Vector
        (
          // GDPR art. 12(3): one month, extendable by two further months; no condition moves the clock.
          Response.Rule
            (
              euPrivacy,
              Response.Request.Access,
              Counting.Limit.Months(Months(1)),
              Set.empty,
              waits = false,
              pausable = false,
              Some(Response.Extension.Fixed(Counting.Limit.Months(Months(2)))),
              None,
              Statute("Regulation (EU) 2016/679", "art. 12(3)"),
              Effective(Date(2018, 5, 25))
            ),
          // Kenya reg. 12(3): fourteen days for an erasure; reg. 11(6): a refusal notice within seven.
          Response.Rule
            (
              kenyaPrivacy,
              Response.Request.Erasure,
              Counting.Limit.Days(Days(14)),
              Set.empty,
              waits = false,
              pausable = false,
              None,
              Some(Counting.Limit.Days(Days(7))),
              Statute("Data Protection (General) Regulations 2021", "reg. 12(3), reg. 11(6)"),
              Effective(Date(2022, 1, 14))
            ),
          // UK GDPR art. 12A: the relevant time is the latest of receipt, identity information and fee.
          Response.Rule
            (
              ukPrivacy,
              Response.Request.Access,
              Counting.Limit.Months(Months(1)),
              Set(Response.Condition.Identity, Response.Condition.Fee),
              waits = true,
              pausable = true,
              Some(Response.Extension.Fixed(Counting.Limit.Months(Months(2)))),
              None,
              Statute("UK GDPR", "art. 12A"),
              Effective(Date(2025, 6, 19))
            )
        )
    )

  private def ruled[R](r: Ruling[R]): Option[R] = r match
    case Ruling.Stated(rule) => Some(rule)
    case _                   => None

  private def owed(hours: Int, late: Breach.Late) = Breach.Notice.Owed(Some(Breach.Ceiling(Counting.Limit.Hours(hours), late)))

  private val promptly = Breach.Notice.Owed(None)
  private val breaches = Breach.Table
    (
      Vector
        (
          // GDPR art. 33(1)-(2), 34(1): the authority "without undue delay and, where feasible, not
          // later than 72 hours", with "reasons for the delay" after them; the processor "without
          // undue delay"; the subjects at a high risk.
          Breach.Rule
            (
              euPrivacy,
              promptly,
              owed(72, Breach.Late.Reasons),
              Breach.Risk.Likely,
              promptly,
              Breach.Risk.High,
              Statute("Regulation (EU) 2016/679", "art. 33, art. 34"),
              Effective(Date(2018, 5, 25))
            ),
          // Kenya DPA s.43: the Commissioner within seventy-two hours, a later notice with reasons
          // (s.43(2)); the processor within forty-eight hours where reasonably practicable (s.43(3));
          // the subject within a reasonably practical period (s.43(1)(b)).
          Breach.Rule
            (
              kenyaPrivacy,
              owed(48, Breach.Late.Unstated),
              owed(72, Breach.Late.Reasons),
              Breach.Risk.Likely,
              promptly,
              Breach.Risk.Likely,
              Statute("Data Protection Act 2019", "s.43"),
              Effective(Date(2019, 11, 25))
            )
        )
    )

  // Which categories a statute protects further is the statute's: GDPR art. 9(1), Kenya's DPA s.2 and
  // POPIA s.26 list different ones.
  private val saPrivacy = Jurisdiction(Authority.of("Information Regulator (South Africa)").toOption.get, Privacy)
  private val sensitive = Sensitive.Table
    (
      Vector
        (
          Sensitive.Rule
            (
              euPrivacy,
              Set
                (
                  Classification.Category.Origin,
                  Classification.Category.Politics,
                  Classification.Category.Belief,
                  Classification.Category.Union,
                  Classification.Category.Genetic,
                  Classification.Category.Biometric,
                  Classification.Category.Health,
                  Classification.Category.SexLife,
                  Classification.Category.Orientation
                ),
              Statute("Regulation (EU) 2016/679", "art. 9(1)"),
              Effective(Date(2018, 5, 25))
            ),
          Sensitive.Rule
            (
              kenyaPrivacy,
              Set
                (
                  Classification.Category.Origin,
                  Classification.Category.Health,
                  Classification.Category.Belief,
                  Classification.Category.Genetic,
                  Classification.Category.Biometric,
                  Classification.Category.Property,
                  Classification.Category.Marital,
                  Classification.Category.Family,
                  Classification.Category.Sex,
                  Classification.Category.Orientation
                ),
              Statute("Data Protection Act 2019", "s.2"),
              Effective(Date(2019, 11, 25))
            ),
          Sensitive.Rule
            (
              saPrivacy,
              Set
                (
                  Classification.Category.Belief,
                  Classification.Category.Origin,
                  Classification.Category.Union,
                  Classification.Category.Politics,
                  Classification.Category.Health,
                  Classification.Category.SexLife,
                  Classification.Category.Biometric,
                  Classification.Category.Criminal
                ),
              Statute("Protection of Personal Information Act 4 of 2013", "s.26"),
              Effective(Date(2021, 7, 1))
            )
        )
    )

  private def protects(j: Jurisdiction, c: Classification): Option[Set[Classification.Category]] = sensitive.rule(j, today) match
    case Ruling.Stated(rule) => Some(rule.protects(c))
    case _                   => None

  test("the entity-kinded rule resolves where the statute distinguishes the kind"):
    assertEquals(term(register.rule(companiesHouse, RecordClass.Accounting, EntityKind.Private, today)), Some(fixed(36)))
    assertEquals(term(register.rule(companiesHouse, RecordClass.Accounting, EntityKind.Public, today)), Some(fixed(72)))

  test("a general rule serves every entity kind, with its later-of term"):
    assertEquals(term(register.rule(kraTax, RecordClass.Tax, EntityKind.Individual, today)), Some(taxTerm))

  test("the latest rule in force on the day governs, an amendment from its date"):
    assertEquals(term(register.rule(kraTax, RecordClass.Audit, EntityKind.Private, Date(2022, 6, 1))), Some(fixed(12)))
    assertEquals(term(register.rule(kraTax, RecordClass.Audit, EntityKind.Private, today)), Some(fixed(24)))
    assertEquals(register.rule(kraTax, RecordClass.Audit, EntityKind.Private, Date(2019, 1, 1)), Ruling.Unread)

  test("a key no row reaches answers unread, never a default"):
    assertEquals(register.rule(Jurisdiction(KRA, Tax.VAT), RecordClass.Tax, EntityKind.Public, today), Ruling.Unread)
    assertEquals(register.rule(companiesHouse, RecordClass.Tax, EntityKind.Public, today), Ruling.Unread)

  test("an entity-kinded rule outranks a later general one for its kind, which serves the others"):
    val layered = Retention.Table[RecordClass, EntityKind, RecordEvent]
      (
        register.rows :+ Retention.Rule
          (companiesHouse, RecordClass.Accounting, None, fixed(120), Statute("exemplar", "general-late"), Effective(Date(2020, 1, 1))))
    assertEquals(term(layered.rule(companiesHouse, RecordClass.Accounting, EntityKind.Private, today)), Some(fixed(36)))
    assertEquals(term(layered.rule(companiesHouse, RecordClass.Accounting, EntityKind.Individual, today)), Some(fixed(120)))

  test("a same-day tie between retention rules resolves to the later-declared row"):
    val tied = Retention.Table[RecordClass, EntityKind, RecordEvent]
      (
        Vector
          (
            Retention.Rule(kraTax, RecordClass.Tax, None, fixed(60), Statute("exemplar", "first"), Effective(Date(2024, 1, 1))),
            Retention.Rule
              (kraTax,
               RecordClass.Tax,
               None,
               Retention.Term.Until(RecordEvent.ProceedingsComplete),
               Statute("exemplar", "amending"),
               Effective(Date(2024, 1, 1)))
          )
      )
    assertEquals
      (term(tied.rule(kraTax, RecordClass.Tax, EntityKind.Individual, today)), Some(Retention.Term.Until(RecordEvent.ProceedingsComplete)))

  test("a repeal is a silence from its day: the instrument read keeps nothing, which is not that nothing is known"):
    assertEquals
      (erasure
         (repealed.rule(kraTax, RecordClass.Tax, EntityKind.Individual, Date(2023, 6, 1)), Date(2022, 1, 1), Date(2023, 6, 1), undated),
       Erasure.Keep)
    assertEquals(repealed.rule(kraTax, RecordClass.Tax, EntityKind.Individual, Date(2024, 1, 1)), Ruling.Silent(repeal))
    assertEquals
      (erasure
         (repealed.rule(kraTax, RecordClass.Tax, EntityKind.Individual, Date(2024, 1, 1)), Date(2022, 1, 1), Date(2024, 1, 1), undated),
       Erasure.Erase)
    assertEquals
      (erasure
         (repealed.rule(kraTax, RecordClass.Tax, EntityKind.Individual, Date(2019, 6, 1)), Date(2018, 1, 1), Date(2019, 6, 1), undated),
       Erasure.Hold)

  test("a silence and a rule share one timeline, a later rule superseding the silence"):
    val yearEnd = Retention.Term.Fixed
      (Retention.Period(Months(84), Retention.Start.YearEnd, Counting.Start.Exclusive, Counting.Reckoning.Corresponding))
    val reenacted = Retention.Table[RecordClass, EntityKind, RecordEvent]
      (
        repealed.rows :+ Retention.Rule
          (kraTax, RecordClass.Tax, None, yearEnd, Statute("exemplar", "re-enacting act"), Effective(Date(2026, 1, 1))))
    assertEquals(term(reenacted.rule(kraTax, RecordClass.Tax, EntityKind.Individual, today)), Some(yearEnd))
    assertEquals(reenacted.rule(kraTax, RecordClass.Tax, EntityKind.Individual, Date(2025, 6, 1)), Ruling.Silent(repeal))

  test("a period runs from the start its instrument states, and an unstated or undated start has not begun"):
    val made = Date(2020, 5, 14)
    val dated: RecordEvent => Option[Date] = Map
      (RecordEvent.YearOfIncomeEnd -> Date(2020, 12, 31), RecordEvent.Termination -> Date(2023, 3, 1)).get
    assertEquals(Retention.Start.Made.day(made, dated), Some(made))
    assertEquals(Retention.Start.YearEnd.day(made, dated), Some(Date(2020, 12, 31)))
    assertEquals(Retention.Start.YearEnd.day(Date(2020, 1, 1), dated), Some(Date(2020, 12, 31)))
    assertEquals(Retention.Start.After(RecordEvent.Termination).day(made, dated), Some(Date(2023, 3, 1)))
    assertEquals(Retention.Start.After(RecordEvent.LastEntry).day(made, dated), None)
    assertEquals(Retention.Start.Unstated.day(made, dated), None)

  // Records made on 14 May 2020. The UK's three years from the making end on 14 May 2023, so they may
  // go on the 15th; Kenya's seven years "from and including" the day they were created (Companies Act
  // 2015 s.630(2)) end on 13 May 2027, so they may go on the 14th; Kenya's Tourism Fund (Regulations
  // 2015 r.18(2)(b)) keeps them six years after the end of 2020; the tax records wait on both the
  // period and the proceedings, and an undated event keeps them.
  test("each term lapses on the day its instrument's counting gives, and waits on what is undated"):
    val made = Date(2020, 5, 14)
    val uk = fromMade(36)
    val kenya = Retention.Period(Months(84), Retention.Start.Made, Counting.Start.Inclusive, Counting.Reckoning.Whole)
    val tourism = Retention.Period(Months(72), Retention.Start.YearEnd, Counting.Start.Exclusive, Counting.Reckoning.Corresponding)
    val closed: RecordEvent => Option[Date] = Map
      (RecordEvent.ReportingPeriodEnd -> Date(2020, 6, 30), RecordEvent.ProceedingsComplete -> Date(2026, 3, 9)).get
    val open: RecordEvent => Option[Date] = Map(RecordEvent.ReportingPeriodEnd -> Date(2020, 6, 30)).get
    val early: RecordEvent => Option[Date] = Map
      (RecordEvent.ReportingPeriodEnd -> Date(2020, 6, 30), RecordEvent.ProceedingsComplete -> Date(2021, 3, 9)).get
    assertEquals(uk.lapses(made, undated), Right(Some(Date(2023, 5, 15))))
    assertEquals(kenya.lapses(made, undated), Right(Some(Date(2027, 5, 14))))
    assertEquals(kenya.copy(reckoning = Counting.Reckoning.Corresponding).lapses(made, undated), Right(Some(Date(2027, 5, 15))))
    assertEquals(tourism.lapses(made, undated), Right(Some(Date(2027, 1, 1))))
    assertEquals(taxTerm.lapses(made, closed), Right(Some(Date(2026, 3, 10))))
    assertEquals(taxTerm.lapses(made, early), Right(Some(Date(2025, 7, 1))))
    assertEquals(taxTerm.lapses(made, open), Right(None))
    assertEquals(Retention.Term.Until(RecordEvent.ProceedingsComplete).lapses(made, closed), Right(Some(Date(2026, 3, 10))))
    assertEquals(Retention.Term.Until(RecordEvent.ProceedingsComplete).lapses(made, open), Right(None))
    assertEquals
      (
        Retention.Term
          .Fixed(Retention.Period(Months(60), Retention.Start.Unstated, Counting.Start.Exclusive, Counting.Reckoning.Whole))
          .lapses(made, closed),
        Right(None)
      )
    val taxRule = Retention.Rule[RecordClass, EntityKind, RecordEvent]
      (kraTax, RecordClass.Tax, None, taxTerm, Statute("Tax Procedures Act 2015", "s.23(1)(c), s.23(3)"), Effective(Date(2016, 1, 19)))
    assertEquals(erasure(Ruling.Stated(taxRule), made, today, open), Erasure.Keep)
    val ukRule = Retention.Rule
      (
        companiesHouse,
        RecordClass.Accounting,
        Some(EntityKind.Private),
        Retention.Term.Fixed(uk),
        Statute("Companies Act 2006", "s.388(4)(a)"),
        Effective(Date(2008, 4, 6))
      )
    assertEquals(erasure(Ruling.Stated(ukRule), made, today, undated), Erasure.Erase)

  test("a term reaching past the calendar's last day is refused by the calendar"):
    assertEquals(fromMade(12).lapses(Date(9999, 1, 1), undated), Left(Date.Error.Year))
    assertEquals(Retention.Term.Until(RecordEvent.LastEntry).lapses(Date(2020, 1, 1), _ => Some(Date(9999, 12, 31))), Left(Date.Error.Year))

  // Mainland Tanzania: TAA Cap. 438 s.43(3), (6)(b), "five years from the relevant date", the end of
  // the tax period for VAT; Zanzibar: TAPA No. 7 of 2009 s.22(4), "a period of seven years ... and
  // shall in no case be moved out of Zanzibar", stating no start.
  test("a Zanzibar premises keeps tax records seven years, in Zanzibar alone, and a mainland premises five"):
    import world.rulesFixtures.tanzania.*
    val retention = Retention.Table[String, String, String]
      (
        Vector
          (
            Retention.Rule
              (
                Jurisdiction(TRA, Tax.VAT),
                "tax",
                None,
                Retention.Term.Fixed
                  (Retention.Period
                    (Months(60), Retention.Start.After("tax period end"), Counting.Start.Exclusive, Counting.Reckoning.Whole)),
                Statute("TAA Cap. 438", "s.43(3), (6)(b)"),
                Effective(d2020)
              ),
            Retention.Rule
              (
                Jurisdiction(ZRA, Tax.VAT),
                "tax",
                None,
                Retention.Term.Fixed
                  (Retention.Period(Months(84), Retention.Start.Unstated, Counting.Start.Exclusive, Counting.Reckoning.Whole)),
                Statute("TAPA No. 7 of 2009", "s.22(4)"),
                Effective(zraDay)
              )
          )
      )
    val residency = Residency.Table[String]
      (
        Vector
          (Residency.Rule
            (Jurisdiction(ZRA, Tax.VAT), None, Residency.Mode.Exclusive, Statute("TAPA No. 7 of 2009", "s.22(4)"), Effective(zraDay))))
    def holder(place: Place): Option[Jurisdiction] = jurisdictions.at(place, Tax.VAT, d2026) match
      case Ruling.Stated(js) => js.headOption
      case _                 => None
    def months(place: Place): Option[Int] = holder(place).map(retention.rule(_, "tax", "", d2026)).flatMap {
      case Ruling.Stated(rule) =>
        rule.term match
          case Retention.Term.Fixed(p) => Some(p.months.value)
          case _                       => None
      case _ => None
    }
    assertEquals(months(zanzibar), Some(84))
    assertEquals(months(mainland), Some(60))
    assertEquals
      (holder(zanzibar).map(residency.rule(_, "tax", d2026)).map {
         case Ruling.Stated(r) => Some(r.mode)
         case _                => None
       },
       Some(Some(Residency.Mode.Exclusive)))
    assertEquals(holder(mainland).map(residency.rule(_, "tax", d2026)), Some(Ruling.Unread))

  test("an exclusive residency binds as declared, and an amendment supersedes it under the one law"):
    val amended = Residency.Table[RecordClass]
      (
        Vector
          (
            Residency.Rule(kenyaPrivacy, None, Residency.Mode.Exclusive, Statute("exemplar", "residency"), Effective(Date(2020, 1, 1))),
            Residency.Rule
              (kenyaPrivacy,
               None,
               Residency.Mode.ServingCopy,
               Statute("exemplar", "amended"),
               Effective(Date(2025, 1, 1), Date(2027, 1, 1)))
          )
      )
    assertEquals(mode(amended.rule(kenyaPrivacy, RecordClass.Tax, Date(2024, 6, 1))), Some(Residency.Mode.Exclusive))
    assertEquals(mode(amended.rule(kenyaPrivacy, RecordClass.Tax, today)), Some(Residency.Mode.ServingCopy))
    assertEquals(mode(amended.rule(kenyaPrivacy, RecordClass.Tax, Date(2027, 6, 1))), Some(Residency.Mode.Exclusive))

  test("a residency binds every record, or the classes its statute names"):
    assertEquals(mode(residencies.rule(kenyaPrivacy, RecordClass.Audit, today)), Some(Residency.Mode.ServingCopy))
    assertEquals(mode(residencies.rule(companiesHouse, RecordClass.Accounting, today)), Some(Residency.Mode.ServingCopy))
    assertEquals(residencies.rule(companiesHouse, RecordClass.Tax, today), Ruling.Unread)

  test("an instrument read that binds records to no place is a silence, apart from unread"):
    val free = Statute("exemplar", "no localisation provision")
    val rows = Residency.Table[RecordClass](residencies.rows :+ Residency.Silent(companiesHouse, None, free, Effective(Date(2008, 4, 6))))
    assertEquals(rows.rule(companiesHouse, RecordClass.Tax, today), Ruling.Silent(free))
    assertEquals(mode(rows.rule(companiesHouse, RecordClass.Accounting, today)), Some(Residency.Mode.ServingCopy))
    assertEquals(rows.rule(kraTax, RecordClass.Tax, today), Ruling.Unread)

  test("a class-bound residency out of force yields to the general rule in force"):
    val rows = Residency.Table[RecordClass]
      (
        Vector
          (
            Residency.Rule(kenyaPrivacy, None, Residency.Mode.ServingCopy, Statute("exemplar", "general"), Effective(Date(2019, 1, 1))),
            Residency.Rule
              (kenyaPrivacy,
               Some(RecordClass.Tax),
               Residency.Mode.Exclusive,
               Statute("exemplar", "class"),
               Effective(Date(2020, 1, 1), Date(2024, 1, 1))),
            Residency.Rule
              (kenyaPrivacy, Some(RecordClass.Tax), Residency.Mode.Exclusive, Statute("exemplar", "future"), Effective(Date(2027, 1, 1)))
          )
      )
    assertEquals(mode(rows.rule(kenyaPrivacy, RecordClass.Tax, today)), Some(Residency.Mode.ServingCopy))
    assertEquals(mode(rows.rule(kenyaPrivacy, RecordClass.Tax, Date(2022, 6, 1))), Some(Residency.Mode.Exclusive))
    val later = Residency.Table[RecordClass]
      (
        rows.rows :+ Residency.Rule
          (kenyaPrivacy, None, Residency.Mode.ServingCopy, Statute("exemplar", "later general"), Effective(Date(2021, 1, 1))))
    assertEquals(mode(later.rule(kenyaPrivacy, RecordClass.Tax, Date(2022, 6, 1))), Some(Residency.Mode.Exclusive))

  test("the response rule in force keys on jurisdiction and request kind, with its conditions"):
    assert(ruled(responses.rule(ukPrivacy, Response.Request.Access, today)).exists(r => r.waits && r.pausable && r.conditions.size == 2))
    assertEquals(ruled(responses.rule(euPrivacy, Response.Request.Access, today)).map(_.conditions), Some(Set.empty[Response.Condition]))
    assertEquals
      (ruled(responses.rule(kenyaPrivacy, Response.Request.Erasure, today)).flatMap(_.refusal), Some(Counting.Limit.Days(Days(7))))
    assertEquals(ruled(responses.rule(euPrivacy, Response.Request.Access, today)).map(_.initial), Some(Counting.Limit.Months(Months(1))))

  test("every request kind the statutes name keys its own rule"):
    def r(k: Response.Request) = Response.Rule
      (
        kenyaPrivacy,
        k,
        Counting.Limit.Days(Days(30)),
        Set.empty,
        waits = false,
        pausable = false,
        Some(Response.Extension.Determined),
        None,
        Statute("Data Protection Act 2019", "s.38"),
        Effective(Date(2019, 11, 25))
      )
    val kinds = Vector
      (Response.Request.Portability, Response.Request.Rectification, Response.Request.Restriction, Response.Request.Objection)
    val all = Response.Table(kinds.map(r))
    kinds.foreach(k => assertEquals(ruled(all.rule(kenyaPrivacy, k, today)).map(_.request), Some(k)))
    kinds.foreach(k => assertEquals(ruled(all.rule(kenyaPrivacy, k, today)).flatMap(_.extension), Some(Response.Extension.Determined)))
    assertEquals(all.rule(kenyaPrivacy, Response.Request.Access, today), Ruling.Unread)

  test("a response amendment governs from its date, the tie to the later row"):
    def dated(effective: Date, days: Int) = Response.Rule
      (
        kenyaPrivacy,
        Response.Request.Erasure,
        Counting.Limit.Days(Days(days)),
        Set.empty,
        waits = false,
        pausable = false,
        None,
        None,
        Statute("exemplar", "amendment"),
        Effective(effective)
      )
    val amended = Response.Table(Vector(dated(Date(2022, 1, 14), 14), dated(Date(2024, 1, 1), 21), dated(Date(2024, 1, 1), 28)))
    assertEquals
      (ruled(amended.rule(kenyaPrivacy, Response.Request.Erasure, Date(2023, 6, 1))).map(_.initial), Some(Counting.Limit.Days(Days(14))))
    assertEquals(ruled(amended.rule(kenyaPrivacy, Response.Request.Erasure, today)).map(_.initial), Some(Counting.Limit.Days(Days(28))))

  test("a request kind with no row is unread, and a rule not yet in force is excluded"):
    assertEquals(responses.rule(kenyaPrivacy, Response.Request.Access, today), Ruling.Unread)
    assertEquals(responses.rule(ukPrivacy, Response.Request.Access, Date(2018, 5, 25)), Ruling.Unread)

  test("a request kind or a notice the instrument sets none for is a silence, apart from unread"):
    val none = Statute("exemplar", "no portability right")
    val withSilence = Response.Table
      (responses.rows :+ Response.Silent(kenyaPrivacy, Response.Request.Portability, none, Effective(Date(2022, 1, 14))))
    val noDuty = Statute("exemplar", "no breach notice duty")
    val quiet = Breach.Table(Vector(Breach.Silent(ukPrivacy, noDuty, Effective(Date(2018, 5, 25)))))
    assertEquals(withSilence.rule(kenyaPrivacy, Response.Request.Portability, today), Ruling.Silent(none))
    assertEquals(withSilence.rule(kenyaPrivacy, Response.Request.Rectification, today), Ruling.Unread)
    assertEquals(quiet.rule(ukPrivacy, today), Ruling.Silent(noDuty))
    assertEquals(quiet.rule(euPrivacy, today), Ruling.Unread)

  test("a breach rule's unlikely threshold holds until an amendment, which governs from its date"):
    val staged = Breach.Table
      (
        Vector
          (
            Breach.Rule
              (
                ukPrivacy,
                Breach.Notice.NotRequired,
                owed(72, Breach.Late.Reasons),
                Breach.Risk.Unlikely,
                promptly,
                Breach.Risk.High,
                Statute("exemplar", "first"),
                Effective(Date(2018, 5, 25))
              ),
            Breach.Rule
              (
                ukPrivacy,
                owed(48, Breach.Late.Unstated),
                owed(72, Breach.Late.Reasons),
                Breach.Risk.Likely,
                promptly,
                Breach.Risk.High,
                Statute("exemplar", "amending"),
                Effective(Date(2025, 6, 19))
              )
          )
      )
    assertEquals(ruled(staged.rule(ukPrivacy, Date(2020, 1, 1))).map(_.authorityAt), Some(Breach.Risk.Unlikely))
    assertEquals(ruled(staged.rule(ukPrivacy, today)).map(_.processor), Some(owed(48, Breach.Late.Unstated)))
    assertEquals(ruled(staged.rule(ukPrivacy, Date(2020, 1, 1))).map(_.processor), Some(Breach.Notice.NotRequired))
    val tied = Breach.Table(staged.rows.collect { case r: Breach.Rule => r.copy(effective = Effective(Date(2020, 1, 1))) })
    assertEquals(ruled(tied.rule(ukPrivacy, today)).map(_.processor), Some(owed(48, Breach.Late.Unstated)))

  test("breach clocks and thresholds resolve per jurisdiction, \"without undue delay\" apart from no duty"):
    assert
      (
        ruled(breaches.rule(euPrivacy, today)).exists
          (r => r.processor == promptly && r.authority == owed(72, Breach.Late.Reasons) && r.subject == promptly))
    assert
      (
        ruled(breaches.rule(kenyaPrivacy, today)).exists
          (r => r.processor == owed(48, Breach.Late.Unstated) && r.authority == owed(72, Breach.Late.Reasons)))
    assertEquals(ruled(breaches.rule(euPrivacy, today)).map(_.subjectAt), Some(Breach.Risk.High))
    assertNotEquals(promptly, owed(72, Breach.Late.Reasons))
    assertEquals(breaches.rule(Jurisdiction(ODPC, Tax), today), Ruling.Unread)

  test("a spouse's name is protected under Kenya's list and not GDPR's, and political opinions the reverse"):
    import Classification.Category.*
    assertEquals(protects(kenyaPrivacy, Classification.personal(Family)), Some(Set(Family)))
    assertEquals(protects(euPrivacy, Classification.personal(Family)), Some(Set.empty[Classification.Category]))
    assertEquals(protects(euPrivacy, Classification.personal(Politics, Family)), Some(Set(Politics)))
    assertEquals(protects(kenyaPrivacy, Classification.personal(Politics)), Some(Set.empty[Classification.Category]))
    assertEquals(protects(saPrivacy, Classification.personal(Criminal)), Some(Set(Criminal)))
    assertEquals(protects(euPrivacy, Classification.personal(Health)), Some(Set(Health)))
    assertEquals(protects(kenyaPrivacy, Classification.personal(Health)), Some(Set(Health)))

  test("plain personal data and a value about no one are protected under no list, and a silence and nothing known answer apart"):
    val none = Statute("exemplar", "no further protection")
    val quiet = Sensitive.Table(Vector(Sensitive.Silent(ukPrivacy, none, Effective(Date(2018, 5, 25)))))
    assertEquals(protects(kenyaPrivacy, Classification.personal()), Some(Set.empty[Classification.Category]))
    assertEquals(protects(euPrivacy, Classification.None), Some(Set.empty[Classification.Category]))
    assertEquals(quiet.rule(ukPrivacy, today), Ruling.Silent(none))
    assertEquals(quiet.rule(euPrivacy, today), Ruling.Unread)

  test("a sensitive-data rule naming no category answers as the silence that states it"):
    val gdpr = Statute("Regulation (EU) 2016/679", "art. 9(1)")
    assertEquals
      (Sensitive.Table(Vector(Sensitive.Rule(euPrivacy, Set.empty, gdpr, Effective(Date(2018, 5, 25))))).rule(euPrivacy, today),
       Ruling.Silent(gdpr))
end RetentionSuite
