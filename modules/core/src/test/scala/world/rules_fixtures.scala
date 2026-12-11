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

import boilerplate.ValueCodec

// A consumer's own rows, as a deployment declares them: the authorities, the schemes they publish,
// the matters it files rules under, and the hierarchies it keeps places in. The library ships none.
object rulesFixtures:

  // KRA publishes the PIN's structure and no check: one number serving every tax, typed at Tax.
  object KRA extends Authority("Kenya Revenue Authority"):
    object PIN extends Scheme(KRA, Tax, "KRA PIN"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Upper),
          Vector(Scheme.Segment.Run("AP", 1, 1), Scheme.Segment.Run("0-9", 9, 9), Scheme.Segment.Run("A-Z", 1, 1)),
          Scheme.Check.None
        )
      protected val active: Scheme.Rules = rules
    given pin: ValueCodec.Aux[Identifier[Tax, KRA.type], Scheme.Error.Invalid] = PIN.codec

  // SARS's three references, each for one matter, under the Luhn check of PAYE BRS Appendix B 8.1.
  object SARS extends Authority("South African Revenue Service"):
    object IncomeTax extends Scheme(SARS, Tax.Income, "Income Tax Reference"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Preserve),
          Vector(Scheme.Segment.Run("01239", 1, 1), Scheme.Segment.Run("0-9", 9, 9)),
          Scheme.Check.Luhn
        )
      protected val active: Scheme.Rules = rules
    object VAT extends Scheme(SARS, Tax.VAT, "VAT Registration"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Preserve),
          Vector(Scheme.Segment.Run("4", 1, 1), Scheme.Segment.Run("0-9", 9, 9)),
          Scheme.Check.Luhn
        )
      protected val active: Scheme.Rules = rules
    object PAYE extends Scheme(SARS, Tax.PAYE, "PAYE Reference"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Preserve),
          Vector(Scheme.Segment.Run("7", 1, 1), Scheme.Segment.Run("0-9", 9, 9)),
          Scheme.Check.Luhn
        )
      protected val active: Scheme.Rules = rules
    given income: ValueCodec.Aux[Identifier[Tax.Income, SARS.type], Scheme.Error.Invalid] = IncomeTax.codec
  end SARS

  // One territory, two revenue authorities: the TIN identifies the taxpayer and the VRN, printed
  // beside it, is the VAT registration. The forms are the printed ones.
  object TRA extends Authority("Tanzania Revenue Authority"):
    object TIN extends Scheme(TRA, Tax.Payer, "TIN"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (Scheme.Normalisation(" -", Scheme.Fold.Upper), Vector(Scheme.Segment.Run("0-9", 9, 9)), Scheme.Check.None)
      protected val active: Scheme.Rules = rules
    object VRN extends Scheme(TRA, Tax.VAT, "VRN"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Upper),
          Vector
            (
              Scheme.Segment.Run("0-9", 2, 2),
              Scheme.Segment.Text("-"),
              Scheme.Segment.Run("0-9", 6, 6),
              Scheme.Segment.Text("-"),
              Scheme.Segment.Run("A-Z", 1, 1)
            ),
          Scheme.Check.None
        )
      protected val active: Scheme.Rules = rules
    end VRN
    given tin: ValueCodec.Aux[Identifier[Tax.Payer, TRA.type], Scheme.Error.Invalid] = TIN.codec
    given vrn: ValueCodec.Aux[Identifier[Tax.VAT, TRA.type], Scheme.Error.Invalid] = VRN.codec
  end TRA

  // The ZTN in the public notice's format, ZXXXXXXXXX-XXX: the hyphen bounds the location part and
  // is kept.
  object ZRA extends Authority("Zanzibar Revenue Authority"):
    object ZTN extends Scheme(ZRA, Tax.Payer, "ZTN"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Upper),
          Vector(Scheme.Segment.Text("Z"), Scheme.Segment.Run("0-9", 9, 9), Scheme.Segment.Text("-"), Scheme.Segment.Run("0-9", 3, 3)),
          Scheme.Check.None
        )
      protected val active: Scheme.Rules = rules
    given ztn: ValueCodec.Aux[Identifier[Tax.Payer, ZRA.type], Scheme.Error.Invalid] = ZTN.codec

  // Zanzibar's revenue body before the ZRA Act.
  object ZRB extends Authority("Zanzibar Revenue Board")

  // The GRA TIN: a weighted mod-11 rendering X at ten.
  object GRA extends Authority("Ghana Revenue Authority"):
    object TIN extends Scheme(GRA, Tax, "GRA TIN"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Upper),
          Vector
            (
              Scheme.Segment.Run("PCGQV", 1, 1),
              Scheme.Segment.Text("00"),
              Scheme.Segment.Run("0-9", 7, 7),
              Scheme.Segment.Run("0-9X", 1, 1)
            ),
          Scheme.Check.Weighted(Vector(1, 2, 3, 4, 5, 6, 7, 8, 9), 11)
        )
      protected val active: Scheme.Rules = rules
    end TIN
    given tin: ValueCodec.Aux[Identifier[Tax, GRA.type], Scheme.Error.Invalid] = TIN.codec
  end GRA

  // South Africa's identity number (PAYE BRS Appendix B 8.3): a date stem bounds-checked without a
  // century, then Luhn.
  object DHA extends Authority("Department of Home Affairs"):
    object ID extends Scheme(DHA, National, "ZA ID"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Preserve),
          Vector
            (
              Scheme.Segment.Run("0-9", 2, 2),
              Scheme.Segment.Number(2, 1, 12),
              Scheme.Segment.Number(2, 1, 31),
              Scheme.Segment.Run("0-9", 7, 7)
            ),
          Scheme.Check.Luhn
        )
      protected val active: Scheme.Rules = rules
    end ID
    given id: ValueCodec.Aux[Identifier[National, DHA.type], Scheme.Error.Invalid] = ID.codec
  end DHA

  // The EU VAT number's state codes are the scheme's own (EL, XI); Germany's row carries ISO 7064
  // MOD 11,10.
  object EU extends Authority("European Union"):
    object VAT extends Scheme(EU, Tax.VAT, "VAT"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Upper),
          Vector
            (
              Scheme.Row("DE", Vector(Scheme.Segment.Text("DE"), Scheme.Segment.Run("0-9", 9, 9)), Scheme.Check.Mod1110),
              Scheme.Row("EL", Vector(Scheme.Segment.Text("EL"), Scheme.Segment.Run("0-9A-Z", 1, 30)), Scheme.Check.None),
              Scheme.Row("XI", Vector(Scheme.Segment.Text("XI"), Scheme.Segment.Run("0-9A-Z", 1, 30)), Scheme.Check.None)
            )
        )
      protected val active: Scheme.Rules = rules
    end VAT
    given vat: ValueCodec.Aux[Identifier[Tax.VAT, EU.type], Scheme.Error.Invalid] = VAT.codec
  end EU

  // ISO 13616's registry rows for three countries, each its BBAN behind ISO 7064 MOD 97-10.
  object SWIFT extends Authority("SWIFT"):
    object IBAN extends Scheme(SWIFT, Account, "IBAN"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" -", Scheme.Fold.Upper),
          Vector
            (
              Scheme.Row
                (
                  "GB",
                  Vector
                    (
                      Scheme.Segment.Text("GB"),
                      Scheme.Segment.Number(2, 2, 98),
                      Scheme.Segment.Run("A-Z", 4, 4),
                      Scheme.Segment.Run("0-9", 6, 6),
                      Scheme.Segment.Run("0-9", 8, 8)
                    ),
                  Scheme.Check.Mod97(Scheme.Anchor.Left)
                ),
              Scheme.Row
                (
                  "DE",
                  Vector
                    (
                      Scheme.Segment.Text("DE"),
                      Scheme.Segment.Number(2, 2, 98),
                      Scheme.Segment.Run("0-9", 8, 8),
                      Scheme.Segment.Run("0-9", 10, 10)
                    ),
                  Scheme.Check.Mod97(Scheme.Anchor.Left)
                ),
              Scheme.Row
                (
                  "XK",
                  Vector
                    (
                      Scheme.Segment.Text("XK"),
                      Scheme.Segment.Number(2, 2, 98),
                      Scheme.Segment.Run("0-9", 4, 4),
                      Scheme.Segment.Run("0-9", 10, 10),
                      Scheme.Segment.Run("0-9", 2, 2)
                    ),
                  Scheme.Check.Mod97(Scheme.Anchor.Left)
                )
            )
        )
      protected val active: Scheme.Rules = rules
    end IBAN
    given iban: ValueCodec.Aux[Identifier[Account, SWIFT.type], Scheme.Error.Invalid] = IBAN.codec
  end SWIFT

  // ISBN-10: the check is the sum of each digit times its position, mod 11, X at ten.
  object ISBN extends Authority("International ISBN Agency"):
    object Ten extends Scheme(ISBN, Product.Item, "ISBN-10"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" -", Scheme.Fold.Upper),
          Vector(Scheme.Segment.Run("0-9", 9, 9), Scheme.Segment.Run("0-9X", 1, 1)),
          Scheme.Check.Weighted(Vector(1, 2, 3, 4, 5, 6, 7, 8, 9), 11)
        )
      protected val active: Scheme.Rules = rules
    given ten: ValueCodec.Aux[Identifier[Product.Item, ISBN.type], Scheme.Error.Invalid] = Ten.codec

  // GS1's GTIN-13: the 3-1 cycle anchored at the right, the digit nearest the check weighing three.
  object GS1 extends Authority("GS1"):
    object GTIN extends Scheme(GS1, Product.Item, "GTIN-13"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Preserve),
          Vector(Scheme.Segment.Run("0-9", 13, 13)),
          Scheme.Check.Cyclic(Vector(3, 1), 10, Scheme.Anchor.Right, "")
        )
      protected val active: Scheme.Rules = rules
    given gtin: ValueCodec.Aux[Identifier[Product.Item, GS1.type], Scheme.Error.Invalid] = GTIN.codec

  // A NUBAN (CBN Revised Standards): the 3-7-3 cycle anchored at the left, over the bank's own code
  // and then the serial.
  object GTBank extends Authority("Guaranty Trust Bank"):
    object NUBAN extends Scheme(GTBank, Account, "NUBAN"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Preserve),
          Vector(Scheme.Segment.Run("0-9", 10, 10)),
          Scheme.Check.Cyclic(Vector(3, 7, 3), 10, Scheme.Anchor.Left, "058")
        )
      protected val active: Scheme.Rules = rules
    given nuban: ValueCodec.Aux[Identifier[Account, GTBank.type], Scheme.Error.Invalid] = NUBAN.codec

  // GB 11643's citizen identity number maps its weighted remainder through a table onto a digit or
  // X, which no shipped family computes, so the deployment declares the check as code.
  object MPS extends Authority("Ministry of Public Security"):
    object Resident extends Scheme(MPS, National, "citizen identity number"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation(" ", Scheme.Fold.Upper),
          Vector(Scheme.Segment.Run("0-9", 17, 17), Scheme.Segment.Run("0-9X", 1, 1)),
          Scheme.Check.Code(resident)
        )
      protected val active: Scheme.Rules = rules

  def resident(number: String): Boolean =
    val sum = number.take(17).zip(Vector(7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2)).map((ch, w) => (ch - '0') * w).sum
    number.length == 18 && "10X98765432" (sum % 11) == number.last

  // A registry's labels are canonical in lower case and carry no check.
  object KENIC extends Authority("Kenya Network Information Centre"):
    object Label extends Scheme(KENIC, DomainName, "co.ke label"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (Scheme.Normalisation(" ", Scheme.Fold.Lower), Vector(Scheme.Segment.Run("0-9a-z-", 1, 63)), Scheme.Check.None)
      protected val active: Scheme.Rules = rules

  // Rules declared in source never meet the screen `Scheme.of` applies to rows, so the engine must be
  // total for any values they hold: a width past the text, a run with a negative minimum and no
  // maximum ahead of a number, a weighted check with modulus zero.
  object Unscreened extends Authority("unscreened rules"):
    object Hostile extends Scheme(Unscreened, Tax, "hostile"):
      protected inline def rules: Scheme.Rules = Scheme.Rules
        (
          Scheme.Normalisation("", Scheme.Fold.Preserve),
          Vector
            (
              Scheme.Row("A", Vector(Scheme.Segment.Text("A"), Scheme.Segment.Number(Int.MaxValue, 0, 5)), Scheme.Check.None),
              Scheme.Row
                (
                  "B",
                  Vector(Scheme.Segment.Text("B"), Scheme.Segment.Run("0-9", -3, Int.MaxValue), Scheme.Segment.Number(1, 0, 9)),
                  Scheme.Check.None
                ),
              Scheme.Row("C", Vector(Scheme.Segment.Text("C"), Scheme.Segment.Run("0-9", 0, 4)), Scheme.Check.Weighted(Vector(1, 2), 0))
            )
        )
      protected val active: Scheme.Rules = rules
    end Hostile
  end Unscreened

  trait HotelLevy extends Tax:
    type Index <: HotelLevy
  object HotelLevy extends Matter.Node[HotelLevy]("hotel levy"), HotelLevy

  trait SocialSecurity extends Matter:
    type Index <: SocialSecurity
  object SocialSecurity extends Matter.Node[SocialSecurity]("social security"), SocialSecurity

  trait PropertyRate extends Matter:
    type Index <: PropertyRate
  object PropertyRate extends Matter.Node[PropertyRate]("property rate"), PropertyRate

  trait Companies extends Matter:
    type Index <: Companies
  object Companies extends Matter.Node[Companies]("company law"), Companies

  trait DomainName extends Matter:
    type Index <: DomainName
  object DomainName extends Matter.Node[DomainName]("domain name"), DomainName

  object NSSF extends Authority("National Social Security Fund")
  object ZSSF extends Authority("Zanzibar Social Security Fund")
  object Councils extends Authority("local government authorities (rating authorities)")
  object IEBC extends Authority("Independent Electoral and Boundaries Commission")
  object ZEC extends Authority("Zanzibar Electoral Commission")
  object URT extends Authority("United Republic of Tanzania")
  object Lands extends Authority("Cabinet Secretary (Lands)")
  object Trader extends Authority("a trader's own list of markets")
  object CompaniesHouse extends Authority("Registrar of Companies")
  object ODPC extends Authority("Office of the Data Protection Commissioner")
  object EDPB extends Authority("European Data Protection Board")
  object ICO extends Authority("Information Commissioner's Office")

  // A trader's own markets, one level, coded as the trader codes them.
  object Markets extends Hierarchy(Trader, "markets"):
    protected inline def levels: Vector[Hierarchy.Level] = Vector(Hierarchy.Level("market"))
    protected val active: Hierarchy.Levels = Hierarchy.Levels(levels)

  // The consumer's own reading of the Union: the union, its two parts, then regions under a part.
  object Union extends Hierarchy(URT, "constituent parts"):
    protected inline def levels: Vector[Hierarchy.Level] =
      Vector(Hierarchy.Level("union"), Hierarchy.Level("part"), Hierarchy.Level("region"))
    protected val active: Hierarchy.Levels = Hierarchy.Levels(levels)

  // The IEBC numbers each level as its own series - counties 001 to 047, constituencies 001 to 290,
  // wards 0001 to 1450 - so 001 is a county and a constituency.
  object Electoral extends Hierarchy(IEBC, "electoral"):
    protected inline def levels: Vector[Hierarchy.Level] = Vector
      (
        Hierarchy.Level
          ("county",
           Scheme.Rules(Scheme.Normalisation("", Scheme.Fold.Preserve), Vector(Scheme.Segment.Run("0-9", 3, 3)), Scheme.Check.None)),
        Hierarchy.Level
          (
            "constituency",
            Scheme.Rules(Scheme.Normalisation("", Scheme.Fold.Preserve), Vector(Scheme.Segment.Run("0-9", 3, 3)), Scheme.Check.None)
          ),
        Hierarchy.Level
          ("ward", Scheme.Rules(Scheme.Normalisation("", Scheme.Fold.Preserve), Vector(Scheme.Segment.Run("0-9", 4, 4)), Scheme.Check.None))
      )
    protected val active: Hierarchy.Levels = Hierarchy.Levels(levels)
  end Electoral

  // Zanzibar's electoral hierarchy: wilaya, jimbo, wadi, shehia.
  object ZanzibarElectoral extends Hierarchy(ZEC, "electoral"):
    protected inline def levels: Vector[Hierarchy.Level] =
      Vector(Hierarchy.Level("district"), Hierarchy.Level("constituency"), Hierarchy.Level("ward"), Hierarchy.Level("shehia"))
    protected val active: Hierarchy.Levels = Hierarchy.Levels(levels)

  // The land registration units, by the Cabinet Secretary's own codes.
  object LandUnits extends Hierarchy(Lands, "registration units"):
    protected inline def levels: Vector[Hierarchy.Level] = Vector(Hierarchy.Level("county"), Hierarchy.Level("unit"))
    protected val active: Hierarchy.Levels = Hierarchy.Levels(levels)

  // The slots a consumer writes over the matter index: "a VAT registration, or a number serving every
  // tax"; "any tax registration"; "a PAYE reference"; "a national identity"; "any identifier".
  def vatSlot[M >: Tax.VAT <: Tax, A <: Authority & Singleton](id: Identifier[M, A]): String = id.value
  def anyTax[M <: Tax, A <: Authority & Singleton](id: Identifier[M, A]): String = id.value
  def payeSlot[M >: Tax.PAYE <: Tax, A <: Authority & Singleton](id: Identifier[M, A]): String = id.value
  def nationalSlot[M <: National, A <: Authority & Singleton](id: Identifier[M, A]): String = id.value
  def anyIdentifier[M <: Matter, A <: Authority & Singleton](id: Identifier[M, A]): Int = id.value.length

  // A context-specific operation attaches to the family type at its context.
  extension (p: Identifier[Tax, KRA.type]) def individual: Boolean = p.value.head == 'A'

  // A deployment's rows read from data: an authority, a matter under a static parent and one under
  // that, and the schemes they issue.
  object read:
    val digits: Scheme.Rules =
      Scheme.Rules(Scheme.Normalisation(" ", Scheme.Fold.Preserve), Vector(Scheme.Segment.Run("0-9", 4, 4)), Scheme.Check.None)
    val board: Authority = Authority.of("Zanzibar Revenue Board").toOption.get
    val levy: Matter.Declared[Tax] = Matter.of(Tax, "hotel levy").toOption.get
    val stoneTown: Matter.Declared[levy.Index] = Matter.of(levy, "hotel levy, Stone Town").toOption.get
    val levyScheme: Scheme[levy.Index, board.type] = Scheme.of(board, levy, "hotel levy", digits).toOption.get
    val levyId: Identifier[levy.Index, board.type] = levyScheme.parse("1234").toOption.get
    val stoneId = Scheme.of(board, stoneTown, "Stone Town levy", digits).toOption.get.parse("5678").toOption.get
    // Held only as `Matter`, as a loader's map of rows holds it.
    val widened: Matter = levy
    val tourism: Matter.Declared[Tax] = Matter.of(Tax, "tourism levy").toOption.get
    val tourismId = Scheme.of(board, tourism, "tourism levy", digits).toOption.get.parse("4321").toOption.get
    def levySlot[M <: levy.Index, A <: Authority & Singleton](id: Identifier[M, A]): String = id.value
  end read

  // ISO 3166-2:TZ's entries as the consumer holds them, and the consumer's own reading of the Union:
  // two hierarchies over one territory sharing code strings that name a place only within their own.
  object tanzania:
    val d2020: Date = Date(2020, 1, 1)
    // The ZRA Act's assent.
    val zraDay: Date = Date(2022, 12, 29)
    val d2024: Date = Date(2024, 1, 1)
    val d2026: Date = Date(2026, 1, 1)
    val isoTZ: Place = ISO3166.Codes("territory", "TZ")
    val tz15: Place = ISO3166.Codes("subdivision", "TZ-15")
    val tz02: Place = ISO3166.Codes("subdivision", "TZ-02")
    val union: Place = Union("union", "TZ")
    val zanzibarPart: Place = Union("part", "TZ/ZNZ")
    val mainlandPart: Place = Union("part", "TZ/MAINLAND")
    val zanzibar: Place = Union("region", "TZ-15")
    val mainland: Place = Union("region", "TZ-02")
    val placements: Vector[Placement] = Vector
      (
        Placement(isoTZ, "Country", Set("Tanzania, United Republic of"), None, Effective(d2020)),
        Placement(tz15, "Region", Set("Zanzibar West", "Mjini Magharibi"), Some(isoTZ), Effective(d2020)),
        Placement(tz02, "Region", Set("Dar es Salaam"), Some(isoTZ), Effective(d2020)),
        Placement(union, "Union", Set("United Republic"), None, Effective(d2020)),
        Placement(zanzibarPart, "Part", Set("Zanzibar", "Tanzania Zanzibar"), Some(union), Effective(d2020)),
        Placement(mainlandPart, "Part", Set("Mainland Tanzania", "Tanzania Bara"), Some(union), Effective(d2020)),
        Placement(zanzibar, "Region", Set("Mjini Magharibi"), Some(zanzibarPart), Effective(d2020)),
        Placement(mainland, "Region", Set("Dar es Salaam"), Some(mainlandPart), Effective(d2020))
      )
    val places: Places = Places.of(placements, Vector.empty).toOption.get
    // Income tax is TRA's over the Union; VAT and social security split by part; Zanzibar's VAT was
    // the ZRB's until the ZRA Act; the mainland property rate passed to the councils on 2024-01-01.
    val competences: Vector[Competence] = Vector
      (
        Competence(union, Jurisdiction(TRA, Tax.Income), Effective(d2020)),
        Competence(mainlandPart, Jurisdiction(TRA, Tax.VAT), Effective(d2020)),
        Competence(zanzibarPart, Jurisdiction(ZRB, Tax.VAT), Effective(Date(2020, 1, 1), Date(2022, 12, 29))),
        Competence(zanzibarPart, Jurisdiction(ZRA, Tax.VAT), Effective(zraDay)),
        Competence(mainlandPart, Jurisdiction(NSSF, SocialSecurity), Effective(d2020)),
        Competence(zanzibarPart, Jurisdiction(ZSSF, SocialSecurity), Effective(d2020)),
        Competence(mainlandPart, Jurisdiction(TRA, PropertyRate), Effective(Date(2020, 1, 1), Date(2024, 1, 1))),
        Competence(mainlandPart, Jurisdiction(Councils, PropertyRate), Effective(d2024))
      )
    val jurisdictions: Jurisdictions = Jurisdictions(places, competences*)
  end tanzania

  // A deployment's record classes, the entity kinds its statutes distinguish, and the dated events
  // its records carry.
  enum RecordClass derives CanEqual:
    case Tax, Accounting, Audit

  enum EntityKind derives CanEqual:
    case Private, Public, Individual

  enum RecordEvent derives CanEqual:
    case ReportingPeriodEnd, ProceedingsComplete, YearOfIncomeEnd, Termination, LastEntry
end rulesFixtures
