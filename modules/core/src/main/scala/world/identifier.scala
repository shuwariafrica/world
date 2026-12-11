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

import scala.annotation.publicInBinary
import scala.annotation.targetName
import scala.annotation.unused
import scala.reflect.TypeTest

import boilerplate.TypedError
import boilerplate.ValueCodec

/** What an authority's competence concerns, and what an identifier enrols its holder in:
  * value added tax, income tax, national identity, a payment account, a trade item. One
  * open hierarchy serves both readings - `Identifier[Tax.VAT, ZRA.type]` is ZRA's identifier
  * in the VAT matter and `Jurisdiction(ZRA, Tax.VAT)` is ZRA's competence over it - so the
  * bound a slot puts on an identifier and the key a rule is filed under are one vocabulary.
  *
  * A matter is a trait, so it bounds a type parameter and stands in a hierarchy, and an
  * object of the same name, so it is a value in a row; the object extends
  * [[Matter.Node]] with its own trait, which is what lets a row-level query ask whether one
  * matter concerns another without a second statement of the hierarchy:
  *
  * {{{
  * trait HotelLevy extends Tax:
  *   type Index <: HotelLevy
  * object HotelLevy extends Matter.Node[HotelLevy]("hotel levy"), HotelLevy
  * }}}
  *
  * The trait bounds its index to itself and the node is an instance of its trait, so a node
  * cannot also be a matter off its own line: the hierarchy the types state is the one
  * `covers` reads, and a re-entry ([[Matter.in]]) claims nothing the types do not.
  *
  * A parent matter names every matter under it: a number serving every tax role is
  * `Identifier[Tax, _]`; a slot taking a VAT registration or such a number is
  * `[M >: Tax.VAT <: Tax]`; a slot taking any tax registration is `[M <: Tax]`.
  *
  * A matter read from data - a deployment's own levy, declared in its rows - is
  * [[Matter.of]] under the parent it names: its [[Index]] lies under the parent's and is its
  * own, so its identifiers enter `[M <: Tax]` and are refused by `[M >: Tax.VAT <: Tax]`
  * exactly as a declared trait's would, and a matter held only as `Matter` re-enters a
  * bounded slot through `in`.
  */
trait Matter derives CanEqual:
  /** The type this matter indexes identifiers, schemes and slots by: its own trait for a
    * matter declared in source, and a type of its own under its parent's for one read from
    * data.
    */
  type Index <: Matter

  /** Whether `other` lies at or under this matter in the hierarchy. */
  def covers(other: Matter): Boolean

  /** Whether the two matters lie on one line of the hierarchy - either covers the other -
    * which is what makes a rule filed under `Tax` bear on a VAT question and a VAT rule
    * bear on a question about tax at large.
    */
  final def concerns(other: Matter): Boolean = covers(other) || other.covers(this)

  /** The matter's name: what diagnostics show, and the key a display door finds the reader's
    * words for the matter by - world carries no words of its own for a matter.
    */
  def name: String
end Matter

object Matter:
  /** A matter whose index lies under `P`'s - what a slot bounded by `P` admits. */
  type Under[P <: Matter] = Matter { type Index <: P }

  /** Why a matter could not be read from data. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The name is empty, or begins or ends with white space, a control or a character that shows as nothing. */
    case object Name extends Error("a matter's name is empty or padded with white space, a control or a character that shows as nothing")
    type Name = Name.type

  /** The value half of a matter declared in source: the object extending it answers
    * `covers` from its own trait, so the type hierarchy is the one statement of the
    * hierarchy; a matter read from data under it answers through its parent.
    */
  abstract class Node[T <: Matter { type Index <: T }](val name: String)(using tt: TypeTest[Matter, T]) extends Matter:
    this: T =>
    final type Index = T
    final def covers(other: Matter): Boolean = other match
      case d: Declared[?] => covers(d.parent)
      case _              => tt.unapply(other).isDefined

  /** A matter read from data: a name under the parent the row names. Its index is its own
    * and lies under the parent's, so two read matters never index alike; it is the same
    * matter only as the same value, as an [[Authority]] read from a row is.
    */
  final class Declared[P <: Matter] private[Matter] (val name: String, val parent: Matter) extends Matter:
    type Index = this.type & P
    def covers(other: Matter): Boolean = (other eq this) || (other match
      case d: Declared[?] => covers(d.parent)
      case _              => false)

  /** A matter read from data, under `parent` - a matter declared in source or one read
    * before it.
    */
  def of(parent: Matter, name: String): Either[Error.Name, Declared[parent.Index]] =
    if spaces.padded(name) then Left(Error.Name)
    else Right(Declared[parent.Index](name, parent))

  extension (m: Matter)
    /** The same matter seen under `parent`, where `parent` covers it: the re-entry from a
      * matter held only as `Matter` - a loader's map of rows - into a slot bounded by a
      * static matter.
      */
    def in(parent: Matter): Option[Under[parent.Index]] =
      // Sound: `parent.covers(m)` is the run-time statement of `m.Index <: parent.Index`,
      // which is what the refinement claims; the index is phantom, so no value changes.
      Option.when(parent.covers(m))(m.asInstanceOf[Under[parent.Index]]) // scalafix:ok DisableSyntax.asInstanceOf
end Matter

/** Tax: the matter a revenue authority's registrations and rules concern, at large or per
  * tax. A taxpayer number serving every tax is typed at `Tax`; a registration for one tax
  * at that child.
  */
trait Tax extends Matter:
  type Index <: Tax
object Tax extends Matter.Node[Tax]("tax"), Tax:
  /** The taxpayer identification itself, where an authority issues it apart from the
    * per-tax registrations (a TRA TIN beside its VRN).
    */
  trait Payer extends Tax:
    type Index <: Payer
  object Payer extends Matter.Node[Payer]("taxpayer registration"), Payer
  trait Income extends Tax:
    type Index <: Income
  object Income extends Matter.Node[Income]("income tax"), Income
  trait VAT extends Tax:
    type Index <: VAT
  object VAT extends Matter.Node[VAT]("value added tax"), VAT
  trait PAYE extends Tax:
    type Index <: PAYE
  object PAYE extends Matter.Node[PAYE]("pay as you earn"), PAYE
end Tax

/** National identity: a national identity number, a passport number. */
trait National extends Matter:
  type Index <: National
object National extends Matter.Node[National]("national identity"), National

/** A payment account: an IBAN, a national account number. */
trait Account extends Matter:
  type Index <: Account
object Account extends Matter.Node[Account]("payment account"), Account

/** A financial institution: a BIC. */
trait Institution extends Matter:
  type Index <: Institution
object Institution extends Matter.Node[Institution]("financial institution"), Institution

/** A machine-checkable document reference: an ISO 11649 creditor reference. */
trait Reference extends Matter:
  type Index <: Reference
object Reference extends Matter.Node[Reference]("payment reference"), Reference

/** Goods in trade: the keys GS1 issues for a trade item and for a logistic unit. */
trait Product extends Matter:
  type Index <: Product
object Product extends Matter.Node[Product]("trade"), Product:
  trait Item extends Product:
    type Index <: Item
  object Item extends Matter.Node[Item]("trade item"), Item
  trait Consignment extends Product:
    type Index <: Consignment
  object Consignment extends Matter.Node[Consignment]("logistic unit"), Consignment

/** Currency: which currencies are legal tender and how cash settles - a central bank's or a
  * legislature's matter, and in a union state the union's (the Constitution of the United
  * Republic of Tanzania, First Schedule: "Currency, coinage and legal tender").
  */
trait Monetary extends Matter:
  type Index <: Monetary
object Monetary extends Matter.Node[Monetary]("monetary"), Monetary

/** Postal addressing: how a postal operator has addresses written. */
trait Post extends Matter:
  type Index <: Post
object Post extends Matter.Node[Post]("postal addressing"), Post

/** Personal-data protection: response and breach clocks, residency of personal records. */
trait Privacy extends Matter:
  type Index <: Privacy
object Privacy extends Matter.Node[Privacy]("data protection"), Privacy

/** The body that issues identifiers and holds competences: a revenue authority, a central
  * bank, a standards body, a postal operator. Declared as an object so its singleton type
  * indexes every identifier it issues and its schemes sit in its body; an authority read
  * from a row is a value whose singleton type indexes the same way ([[Authority.of]]),
  * with `parse` and no compile-time literal. An authority is an entity, not a name: two
  * values are the same authority only when they are the same value, so rows read from data
  * share one value per authority (a "Ministry of Finance" in two states is two authorities).
  */
abstract class Authority(val name: String) derives CanEqual

/** The data door for [[Authority]]. */
object Authority:
  /** Why an authority could not be read from data. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The name is empty, or begins or ends with white space, a control or a character that shows as nothing. */
    case object Name
        extends Error("an authority's name is empty or padded with white space, a control or a character that shows as nothing")
    type Name = Name.type

  /** An authority read from a row: a value whose singleton type indexes as a declared
    * object's does.
    */
  def of(name: String): Either[Error.Name, Authority] =
    if spaces.padded(name) then Left(Error.Name)
    else Right(new Authority(name) {})

  // For an authority a world module declares in its own source.
  private[world] def make(name: String): Authority = new Authority(name) {}
end Authority

/** A string an authority issued under a scheme, typed by the matter it enrols its holder in
  * and the authority that issued it - one type for every identifier, the context in its
  * parameters: `Identifier[Tax, KRA.type]`, `Identifier[Tax.VAT, SARS.type]`,
  * `Identifier[Account, SWIFT.type]`. Both indices are invariant; what a slot accepts is
  * its bounded matter parameter (see [[Matter]]). Instances come from a [[Scheme]], by
  * `parse` or as a literal.
  */
opaque type Identifier[M <: Matter, A <: Authority & Singleton] = String

/** The canonical accessor, the cross-authority guarantees, and the classification by
  * matter for [[Identifier]].
  */
object Identifier:
  // The engine and the literal expansion construct; consumers never do (binary-public for the
  // macro's emitted call).
  @publicInBinary
  private[world] def make[M <: Matter, A <: Authority & Singleton](value: String): Identifier[M, A] = value

  // Inside this transparent scope the alias applied to wildcards is unreducible, so the
  // accessor stays parameterised and a slot binds the matter with a type parameter.
  extension [M <: Matter, A <: Authority & Singleton](id: Identifier[M, A])
    /** The canonical wire form - the string the issuing scheme's `parse` reconstructs the
      * value from.
      */
    def value: String = id

  given equality: [M <: Matter, A <: Authority & Singleton] => CanEqual[Identifier[M, A], Identifier[M, A]] =
    CanEqual.derived
  given ordering: [M <: Matter, A <: Authority & Singleton] => Ordering[Identifier[M, A]] =
    Ordering.String.on(id => id: String)

  // Classification follows the matter: a registration in a tax, identity or account matter
  // identifies its holder, who may be a natural person; a key over goods or an institution
  // identifies no one. A consumer's own top-level matter supplies its own instance.
  given taxPersonal: [M <: Tax, A <: Authority & Singleton] => Classified[Identifier[M, A]] =
    Classified(Classification.personal())
  given nationalPersonal: [M <: National, A <: Authority & Singleton] => Classified[Identifier[M, A]] =
    Classified(Classification.personal())
  given accountPersonal: [M <: Account, A <: Authority & Singleton] => Classified[Identifier[M, A]] =
    Classified(Classification.personal())
  given institutionNone: [M <: Institution, A <: Authority & Singleton] => Classified[Identifier[M, A]] =
    Classified(Classification.None)
  given referenceNone: [M <: Reference, A <: Authority & Singleton] => Classified[Identifier[M, A]] =
    Classified(Classification.None)
  given productNone: [M <: Product, A <: Authority & Singleton] => Classified[Identifier[M, A]] =
    Classified(Classification.None)
  // A postal identifier locates a dwelling, and a data-protection registration names a
  // controller who may be a natural person; a monetary identifier (a note or coin series)
  // names no one.
  given postPersonal: [M <: Post, A <: Authority & Singleton] => Classified[Identifier[M, A]] =
    Classified(Classification.personal())
  given privacyPersonal: [M <: Privacy, A <: Authority & Singleton] => Classified[Identifier[M, A]] =
    Classified(Classification.personal())
  given monetaryNone: [M <: Monetary, A <: Authority & Singleton] => Classified[Identifier[M, A]] =
    Classified(Classification.None)
end Identifier

/** The rules under which authority `A` issues identifiers in matter `M`: a normalisation,
  * the admissible forms, and the check arithmetic, which one shared engine interprets.
  * Declaring a scheme is authoring a row of rules, nested in its authority's object so the
  * literal path can read the rules while compiling:
  *
  * {{{
  * object KRA extends Authority("Kenya Revenue Authority"):
  *   object PIN extends Scheme(KRA, Tax, "KRA PIN"):
  *     protected inline def rules: Scheme.Rules = ...
  *     protected val active: Scheme.Rules = rules
  * }}}
  *
  * A scheme is a value, so a capture form selects one at run time and still parses into the
  * scheme-typed identifier; a scheme whose rules are read from data is [[Scheme.of]]. The
  * `ValueOf` evidence on the constructor admits a singleton authority alone: a union of
  * authorities conforms to `Singleton` and has no such evidence.
  */
abstract class Scheme[M <: Matter, A <: Authority & Singleton]
    (val authority: A, val matter: world.Matter { type Index = M }, val label: String)(using @unused guard: ValueOf[A]):
  type Matter = M
  type Issuer = A

  /** The scheme's rules, inline so the literal path reads them while compiling. */
  protected inline def rules: Scheme.Rules
  protected def active: Scheme.Rules

  /** Parses and canonicalises input under this scheme's rules - normalisation, row
    * selection, structure, then check arithmetic - failing with the first violated tier's
    * reason. Typed to this scheme's matter and issuer whether the scheme was named
    * statically or selected at run time.
    */
  final def parse(raw: String): Either[Scheme.Error.Invalid, Identifier[M, A]] =
    engine.run(active, raw).map(Identifier.make[M, A])

  /** The identifier for a body that lacks only its check - a serial an allocator issues, a
    * creditor's own reference, an account a bank assigns: the check each row's arithmetic gives,
    * put where that row's check sits (after the first two characters for MOD 97-10 anchored at
    * the left, at the end otherwise), the first result `parse` reads under that same row deciding.
    * A row with no check takes the body whole; a row whose check is code computes none.
    */
  final def of(body: String): Either[Scheme.Error.Completion, Identifier[M, A]] =
    engine.complete(active, body).map(Identifier.make[M, A])

  /** The scheme's wire codec - `parse` and the canonical text - for the authority object to host
    * as a given, so a slot's identifier type summons it unimported.
    */
  final def codec: ValueCodec.Aux[Identifier[M, A], Scheme.Error.Invalid] = ValueCodec(parse, Identifier.value(_))

  /** A literal validated while compiling, emitted already canonical. Non-constant input goes
    * to [[parse]], as do schemes whose rules carry code, which cannot run at compile time.
    */
  inline def apply(inline value: String): Identifier[M, A] =
    ${ engine.literal[M, A]('value, 'rules) }
end Scheme

/** The rule vocabulary, the failure family, the row-built scheme, and the register for
  * [[Scheme]].
  */
object Scheme:
  /** Why input was refused under a scheme, uniform across schemes because one engine
    * interprets them all, or why rows read from data make no scheme.
    */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals, by the tier that refused. */
  object Error:
    /** What parsing under a scheme can refuse - the first violated tier. */
    sealed trait Invalid extends Error

    /** What building a scheme from rows ([[Scheme.of]]) can refuse: rules that could
      * accept nothing or check nothing.
      */
    sealed trait Rules extends Error

    /** What completing a body with its check (a scheme's own `of(body)`) can refuse: the body's
      * own tier, a check the form cannot write, or a check carried as code.
      */
    sealed trait Completion extends Error

    /** A character no admissible row's mask allows. */
    case object Characters extends Error("a character the scheme does not allow"), Invalid, Completion
    type Characters = Characters.type

    /** A length no admissible row's mask spans. */
    case object Length extends Error("a length the scheme does not admit"), Invalid, Completion
    type Length = Length.type

    /** Characters and length fit, the structure does not. */
    case object Mask extends Error("the structure the scheme does not admit"), Invalid, Completion
    type Mask = Mask.type

    /** The check arithmetic fails. */
    case object Checksum extends Error("the check fails"), Invalid
    type Checksum = Checksum.type

    /** A keyed scheme has no row whose key prefixes the input. */
    case object Key extends Error("no row of the scheme has this key"), Invalid, Completion
    type Key = Key.type

    /** The scheme's own code refused it. */
    case object Code extends Error("refused by the scheme's own code"), Invalid
    type Code = Code.type

    /** No check the form can write completes the body: a mod-11 check of ten where the mask has
      * no `X`, a serial its authority never issues, or a body holding a character its check family
      * does not read.
      */
    case object Unwritable extends Error("no check the form can write completes the body"), Completion
    type Unwritable = Unwritable.type

    /** The check is the scheme's own code, which tests a whole identifier and computes nothing. */
    case object Uncomputable extends Error("a check carried as code, which nothing computes"), Completion
    type Uncomputable = Uncomputable.type

    /** The rules have no rows. */
    case object Rows extends Error("a scheme with no rows"), Rules
    type Rows = Rows.type

    /** The row at `row` has a segment that admits nothing: a run whose bounds are negative
      * or reversed, or whose set is empty; a number whose width is not positive or whose
      * bounds are reversed.
      */
    final case class Segment(row: Int) extends Error("a segment that admits nothing"), Rules

    /** The row at `row` has a check that cannot be computed: no weights, a modulus below
      * two, or a seed that is not digits.
      */
    final case class Check(row: Int) extends Error("a check that cannot be computed"), Rules
  end Error

  /** Case folding applied before validation. */
  enum Fold derives CanEqual:
    case Upper, Lower, Preserve

  /** The separator characters to strip and the case fold to apply; the canonical form is
    * the normalised form, so a literal and a parse of one spelling agree.
    */
  final case class Normalisation(strip: String, fold: Fold) derives CanEqual

  /** One structural segment of a scheme's mask. */
  enum Segment derives CanEqual:
    /** A run of `min` to `max` characters drawn from `set` (compact class notation:
      * `"0-9"`, `"A-Z"`, `"PCGQV"`).
      */
    case Run(set: String, min: Int, max: Int)

    /** Exact literal text. */
    case Text(value: String)

    /** A fixed-width decimal number within inclusive bounds - date stems, bounded
      * check-digit positions.
      */
    case Number(width: Int, min: Int, max: Int)
  end Segment

  /** Which end a check is anchored at: for a cyclic weighting, whether the first body character
    * takes the first weight or the last does; for MOD 97-10, whether the two check characters sit
    * after the first two (`Left`) or at the end (`Right`).
    */
  enum Anchor derives CanEqual:
    case Left, Right

  /** The check-arithmetic families, named apart because they are routinely conflated:
    * GS1's mod-10 is not Luhn, and the two disagree on most inputs.
    */
  enum Check derives CanEqual:
    /** No published check: structure is the whole offline tier. */
    case None

    /** Luhn over the entire string, the final digit being the check: digits alone, so a string
      * holding any other character fails it.
      */
    case Luhn

    /** ISO 7064 MOD 97-10, letters expanded to numbers and the remainder one, its two check
      * characters at `at`: after the first two, the first four rotated to the end, as ISO 13616
      * and ISO 11649 apply it (`Left`), or the last two over the whole string, as ISO 17442's LEI
      * does (`Right`). It reads 0-9 and A-Z alone, so a string holding any other character fails
      * it.
      */
    case Mod97(at: Anchor)

    /** ISO 7064 MOD 11,10 (the hybrid system) over the value's digit content - all but the
      * last digit, checking the last; letters, such as a selector prefix, are not operands.
      */
    case Mod1110

    /** A weighted sum over the characters before the final check character, one weight
      * each in order, reduced by `modulus`; a remainder of ten renders `X`, by the mod-11
      * convention. The weighted characters are digits alone, so a body holding any other character
      * among them fails it.
      */
    case Weighted(weights: Vector[Int], modulus: Int)

    /** Weights repeating in a cycle over `seed` followed by the body, anchored at one end,
      * the check being the modulus complement of the sum: GS1's mod-10 is
      * `Cyclic(Vector(3, 1), 10, Anchor.Right, "")`; a check that runs over the issuing
      * institution's code as well as the account seeds the cycle with that code.
      */
    case Cyclic(weights: Vector[Int], modulus: Int, anchor: Anchor, seed: String)

    /** Arbitrary arithmetic no family covers, at the cost of the literal form: rules
      * carrying code cannot run while compiling. The function is the declaring source's own
      * and must be total: rows read from data cannot carry one, and a throw from it is that
      * source's defect, which `parse` does not turn into a refusal.
      */
    case Code(test: String => Boolean)
  end Check

  /** One admissible form: an optional selector prefix such as an IBAN country or a VAT
    * member state, the mask over the whole normalised string, and the check. Rows are tried
    * in declaration order, and the first whose mask fits decides.
    */
  final case class Row(key: String, mask: Vector[Segment], check: Check) derives CanEqual

  /** A scheme's complete rules: the normalisation and the admissible rows. */
  final case class Rules(norm: Normalisation, rows: Vector[Row]) derives CanEqual
  object Rules:
    /** The single-form scheme: one keyless row. */
    def apply(norm: Normalisation, mask: Vector[Segment], check: Check): Rules =
      Rules(norm, Vector(Row("", mask, check)))

  /** A scheme built from a row at run time - an authority, a matter and rules read from
    * data: its identifiers are `Identifier[m.Index, a.type]`, the matter's own index, and its
    * literal form is refused by the compiler before the macro runs (`rules` is a deferred
    * inline method on a receiver typed `Scheme[m.Index, a.type]`). Rules that could accept
    * nothing or check nothing are refused here, so no parse under the scheme can fail any
    * other way than by its input.
    */
  def of(a: Authority, m: world.Matter, label: String, rules: Rules): Either[Error.Rules, Scheme[m.Index, a.type]] =
    screen(rules).toLeft(new Declared[m.Index, a.type](a, m, label, rules))

  // What `of` and a hierarchy's levels refuse: rules that could accept nothing or check nothing.
  private[world] def screen(rules: Rules): Option[Error.Rules] =
    def segment(seg: Segment): Boolean = seg match
      case Segment.Run(set, min, max)      => set.nonEmpty && min >= 0 && min <= max
      case Segment.Text(_)                 => true
      case Segment.Number(width, min, max) => width > 0 && min >= 0 && min <= max
    def check(c: Check): Boolean = c match
      case Check.Weighted(weights, modulus)        => weights.nonEmpty && modulus > 1
      case Check.Cyclic(weights, modulus, _, seed) => weights.nonEmpty && modulus > 1 && seed.forall(ascii.digit)
      case _                                       => true
    if rules.rows.isEmpty then Some(Error.Rows)
    else
      Iterator.range(0, rules.rows.length).collectFirst {
        case i if !rules.rows(i).mask.forall(segment) => Error.Segment(i)
        case i if !check(rules.rows(i).check)         => Error.Check(i)
      }
  end screen

  /** The row-built scheme: `data` is public so the inline `rules` needs no accessor. */
  final class Declared[M <: world.Matter, A <: Authority & Singleton]
      (issuer: A, subject: world.Matter { type Index = M }, title: String, val data: Rules)(using ValueOf[A])
      extends Scheme[M, A](issuer, subject, title):
    protected inline def rules: Rules = data
    protected val active: Rules = data
end Scheme

/** Which schemes a jurisdiction registers under - the consumer's rows, several per
  * jurisdiction where an authority issues several identifiers, and the same scheme under
  * several jurisdictions where one number serves several matters (a KRA PIN under KRA's
  * VAT and income-tax jurisdictions alike). Resolution at a place composes with
  * [[Jurisdictions]]: every jurisdiction in force there whose matter concerns the one
  * asked, then that jurisdiction's schemes. A scheme resolved at run time still parses into
  * its own typed identifier. Instances via [[Schemes$ Schemes]].
  */
final case class Schemes private (rows: Vector[(Jurisdiction, Scheme[?, ?])]):
  @targetName("extended")
  def +(row: (Jurisdiction, Scheme[?, ?])): Schemes = Schemes(rows :+ row)

  /** The schemes registered under one jurisdiction, in row order. */
  def at(j: Jurisdiction): Vector[Scheme[?, ?]] = rows.collect { case (jj, s) if jj == j => s }

  /** The schemes applying at a place for a matter on a day, by jurisdiction: every jurisdiction in
    * force there whose matter concerns the one asked, nearest place first, each with the schemes
    * registered under it - none where the consumer registers none, which is not known to mean the
    * authority issues none, so a capture form still learns that the jurisdiction holds the matter.
    * A scheme registered under two concerned jurisdictions (a KRA PIN under KRA's VAT and
    * income-tax jurisdictions, asked at `Tax`) is under each. Where the matter is given to no
    * authority there, the silence answers; where nothing is known of the jurisdictions, nothing is.
    */
  def at(jurisdictions: Jurisdictions, place: Place, matter: Matter, day: Date): Statutory.Ruling[Vector[Schemes.Registered]] =
    jurisdictions.at(place, matter, day) match
      case Statutory.Ruling.Stated(js)      => Statutory.Ruling.Stated(js.map(j => Schemes.Registered(j, at(j))))
      case Statutory.Ruling.Silent(statute) => Statutory.Ruling.Silent(statute)
      case Statutory.Ruling.Unread          => Statutory.Ruling.Unread
end Schemes

object Schemes:
  /** A jurisdiction holding the matter asked, and the schemes the consumer registers under it, in
    * row order.
    */
  final case class Registered(jurisdiction: Jurisdiction, schemes: Vector[Scheme[?, ?]]) derives CanEqual

  def apply(rows: (Jurisdiction, Scheme[?, ?])*): Schemes = new Schemes(rows.toVector)
