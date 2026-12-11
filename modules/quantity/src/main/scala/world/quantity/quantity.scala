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
package world.quantity

import scala.annotation.publicInBinary
import scala.annotation.targetName

import world.*
import world.Ratio

import boilerplate.TypedError

/** A kind of quantity: the axis along which amounts are comparable (ISO 80000-1's "kind of
  * quantity") - a value whose singleton type indexes measures and quantities. world ships the
  * commercial kinds; a consumer's own is a literal in source (`val Sacks = Kind("sacks")`) or a value read from data
  * ([[Kind.of]]), indexing exactly as a shipped kind does where it is held in a stable `val`,
  * and through the dynamic arm `Quantity[Kind]` where a program holds many. A kind is a value:
  * two kinds with one name are one kind, so a kind read twice, persisted and read back, or
  * written as a literal at two sites meets itself on the dynamic arm. On the static arm each
  * stable `val` is its own index. Instances via [[Kind$ Kind]].
  */
final class Kind private (val name: String) derives CanEqual:
  override def equals(other: Any): Boolean = other match
    case k: Kind => k.name == name
    case _       => false
  override def hashCode: Int = name.hashCode
  override def toString: String = name

/** The shipped kinds, the literal and data doors, and the refusals for [[Kind]]. */
object Kind:
  /** Why a kind could not be minted, or two quantities' kinds met where one was required. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** What minting a kind can refuse. */
    sealed trait Invalid extends Error

    /** The name is empty, or begins or ends with white space, a control or a character that shows as nothing. */
    case object Name
        extends Error("a kind's name is empty or padded with white space, a control or a character that shows as nothing"),
          Invalid
    type Name = Name.type

    /** The name is a shipped kind's, which a minted kind never impersonates: [[Kind.from]]
      * resolves it.
      */
    case object Shipped extends Error("the name is a shipped kind's"), Invalid
    type Shipped = Shipped.type

    /** No shipped kind has the name. */
    case object Unknown extends Error("no shipped kind has the name")
    type Unknown = Unknown.type

    /** Two run-time quantities of different kinds met where one kind was required; the two
      * kinds that met are the payload.
      */
    final case class Mismatch(left: Kind, right: Kind) extends Error("quantities of different kinds")
  end Error

  val Mass: Kind = new Kind("mass")
  type Mass = Mass.type
  val Volume: Kind = new Kind("volume")
  type Volume = Volume.type
  val Length: Kind = new Kind("length")
  type Length = Length.type
  val Area: Kind = new Kind("area")
  type Area = Area.type
  val Count: Kind = new Kind("count")
  type Count = Count.type
  val Duration: Kind = new Kind("duration")
  type Duration = Duration.type
  val Energy: Kind = new Kind("energy")
  type Energy = Energy.type
  val Data: Kind = new Kind("data")
  type Data = Data.type

  /** The shipped kinds. */
  val all: Vector[Kind] = Vector(Mass, Volume, Length, Area, Count, Duration, Energy, Data)

  /** The shipped kind a row names (`"mass"`), its ASCII letters read in either case; [[of]] refuses
    * exactly the names this finds.
    */
  def from(name: String): Either[Error.Unknown, Kind] = shipped(name).toRight(Error.Unknown)

  private def shipped(name: String): Option[Kind] = all.find(k => named(k.name, name))

  // Whether `text` spells a shipped kind's lower-case ASCII `name`, folding ASCII letters alone, as a code or a
  // shipped name folds in world: a non-ASCII letter that Unicode folds onto one (the long s, U+017F; the Kelvin
  // sign, U+212A) names no kind on any runtime. Compared in place, with no lowered copy.
  private def named(name: String, text: String): Boolean =
    @scala.annotation.tailrec
    def at(k: Int): Boolean =
      k == name.length || {
        val c = text.charAt(k)
        name.charAt(k) == (if c >= 'A' && c <= 'Z' then (c + 32).toChar else c) && at(k + 1)
      }
    name.length == text.length && at(0)

  private def refusal(name: String): Option[Error.Invalid] =
    if spaces.padded(name) then Some(Error.Name)
    else if shipped(name).isDefined then Some(Error.Shipped)
    else None

  /** A consumer's kind in source, its name validated while compiling; a name read at run time
    * goes to [[of]].
    */
  inline def apply(inline name: String): Kind = ${ literal.kind('name) }

  @publicInBinary private[quantity] def make(name: String): Kind = new Kind(name)

  /** A kind read from data: a deployment's own axis, which it measures on as on a shipped one. */
  def of(name: String): Either[Error.Invalid, Kind] = refusal(name).toLeft(new Kind(name))

  // The literal macro reads the same rule.
  private[quantity] def check(name: String): Option[String] = refusal(name).map(_.getMessage)
end Kind

/** A unit of measure within kind `K`: the kind, a symbol and an exact positive factor to the
  * kind's base scale. Measures are values, so per-product packaging (a crate of 24) is
  * ordinary data, and a measure read from data is [[Measure.of]] on the kind it measures.
  * Instances via [[Measure$ Measure]].
  */
final case class Measure[K <: Kind] private[quantity] (kind: K, symbol: String, factor: Ratio)

/** Shipped measures, the literal and data doors for [[Measure]]. */
object Measure:
  /** Why a measure could not be built. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The symbol is empty, or begins or ends with white space, a control or a character that shows as nothing. */
    case object Symbol
        extends Error("a measure's symbol is empty or padded with white space, a control or a character that shows as nothing")
    type Symbol = Symbol.type

    /** The factor to the kind's base scale is not positive. */
    case object Factor extends Error("a factor that is not positive")
    type Factor = Factor.type

    /** What a code list's rows can hold wrong, each by its row's index. */
    sealed trait Issue extends Error

    /** The rows hold these issues, every one at once. */
    final case class Rows(issues: Vector[Issue]) extends Error("rows that do not form a code list")

    /** The code at `row` is empty, or begins or ends with white space, a control or a character that shows as nothing. */
    final case class Code(row: Int)
        extends Error("a code empty or padded with white space, a control or a character that shows as nothing"),
          Issue

    /** The code at `row` is an earlier row's: a code names one measure. */
    final case class Repeated(row: Int) extends Error("a code an earlier row lists"), Issue
  end Error

  /** A compile-time-validated measure literal: `Measure(Kind.Count, "crate24", 24)` is a
    * constant whose symbol and positivity the build decides, typed by its kind. Fractional and
    * computed factors go through [[Measure.of]], which is also where non-constant arguments
    * are directed.
    */
  inline def apply(kind: Kind, inline symbol: String, inline factor: Int): Measure[kind.type] =
    checked(symbol, factor)
    make(kind, symbol, Ratio(factor))

  private inline def checked(inline symbol: String, inline factor: Int): Unit = ${ literal.measure('symbol, 'factor) }

  @publicInBinary private[quantity] def make(kind: Kind, symbol: String, factor: Ratio): Measure[kind.type] =
    new Measure[kind.type](kind, symbol, factor)

  /** A measure from parts - a consumer's own, or one read from data - typed by its kind. */
  def of(kind: Kind, symbol: String, factor: Ratio): Either[Error.Symbol | Error.Factor, Measure[kind.type]] =
    if spaces.padded(symbol) then Left(Error.Symbol)
    else if factor.signum <= 0 then Left(Error.Factor)
    else Right(new Measure[kind.type](kind, symbol, factor))

  val Kilogram: Measure[Kind.Mass] = make(Kind.Mass, "kg", Ratio.One)
  val Gram: Measure[Kind.Mass] = make(Kind.Mass, "g", Ratio.make(1, 1000))
  val Milligram: Measure[Kind.Mass] = make(Kind.Mass, "mg", Ratio.make(1, 1000000))
  val Tonne: Measure[Kind.Mass] = make(Kind.Mass, "t", Ratio(1000))

  val Litre: Measure[Kind.Volume] = make(Kind.Volume, "l", Ratio.One)
  val Millilitre: Measure[Kind.Volume] = make(Kind.Volume, "ml", Ratio.make(1, 1000))

  val Metre: Measure[Kind.Length] = make(Kind.Length, "m", Ratio.One)
  val Centimetre: Measure[Kind.Length] = make(Kind.Length, "cm", Ratio.make(1, 100))
  val Millimetre: Measure[Kind.Length] = make(Kind.Length, "mm", Ratio.make(1, 1000))
  val Kilometre: Measure[Kind.Length] = make(Kind.Length, "km", Ratio(1000))

  val SquareMetre: Measure[Kind.Area] = make(Kind.Area, "m2", Ratio.One)
  // Exact by NIST SP 811 B.8 (9.290 304 E-02 m2, marked exact): the floor area listings and
  // leases quote in the markets that use it.
  val SquareFoot: Measure[Kind.Area] = make(Kind.Area, "ft2", Ratio(9290304, 100000000))
  val Hectare: Measure[Kind.Area] = make(Kind.Area, "ha", Ratio(10000))

  val CubicMetre: Measure[Kind.Volume] = make(Kind.Volume, "m3", Ratio(1000))

  // Every factor below is exact by international definition (yard 0.9144 m, avoirdupois pound
  // 0.45359237 kg, inch 25.4 mm). The US and imperial gallons differ by a fifth, so each is its
  // own measure.
  val Pound: Measure[Kind.Mass] = make(Kind.Mass, "lb", Ratio.make(45359237, 100000000))
  val Ounce: Measure[Kind.Mass] = make(Kind.Mass, "oz", Ratio.make(45359237, 1600000000))
  val Inch: Measure[Kind.Length] = make(Kind.Length, "in", Ratio.make(254, 10000))
  val Foot: Measure[Kind.Length] = make(Kind.Length, "ft", Ratio.make(3048, 10000))
  val Yard: Measure[Kind.Length] = make(Kind.Length, "yd", Ratio.make(9144, 10000))
  val Mile: Measure[Kind.Length] = make(Kind.Length, "mi", Ratio.make(1609344, 1000))
  val GallonUS: Measure[Kind.Volume] = make(Kind.Volume, "gal US", Ratio.make(3785411784L, 1000000000L))
  val GallonImperial: Measure[Kind.Volume] = make(Kind.Volume, "gal imp", Ratio.make(454609, 100000))

  val Each: Measure[Kind.Count] = make(Kind.Count, "ea", Ratio.One)
  val Pair: Measure[Kind.Count] = make(Kind.Count, "pr", Ratio(2))
  val Dozen: Measure[Kind.Count] = make(Kind.Count, "dz", Ratio(12))
  val Gross: Measure[Kind.Count] = make(Kind.Count, "gr", Ratio(144))

  // Day is the 24-hour billing day of equipment hire, not a civil calendar day.
  val Second: Measure[Kind.Duration] = make(Kind.Duration, "s", Ratio.One)
  val Millisecond: Measure[Kind.Duration] = make(Kind.Duration, "ms", Ratio.make(1, 1000))
  val Microsecond: Measure[Kind.Duration] = make(Kind.Duration, "\u00B5s", Ratio.make(1, 1000000))
  val Nanosecond: Measure[Kind.Duration] = make(Kind.Duration, "ns", Ratio.make(1, 1000000000))
  val Minute: Measure[Kind.Duration] = make(Kind.Duration, "min", Ratio(60))
  val Hour: Measure[Kind.Duration] = make(Kind.Duration, "h", Ratio(3600))
  val Day: Measure[Kind.Duration] = make(Kind.Duration, "d", Ratio(86400))

  // The watt-hour family is definitional: 1 Wh = 3600 J.
  val Joule: Measure[Kind.Energy] = make(Kind.Energy, "J", Ratio.One)
  val Kilojoule: Measure[Kind.Energy] = make(Kind.Energy, "kJ", Ratio(1000))
  val Megajoule: Measure[Kind.Energy] = make(Kind.Energy, "MJ", Ratio(1000000))
  val WattHour: Measure[Kind.Energy] = make(Kind.Energy, "Wh", Ratio(3600))
  val KilowattHour: Measure[Kind.Energy] = make(Kind.Energy, "kWh", Ratio(3600000))
  val MegawattHour: Measure[Kind.Energy] = make(Kind.Energy, "MWh", Ratio(3600000000L))

  // IEC 80000-13: the byte is the eight-bit byte the standard reserves the name for (item 13-9);
  // the decimal family takes SI prefixes and the binary family the standard's binary prefixes
  // (Table 2), so 1 MB is 10^6 B and 1 MiB is 2^20 B.
  val Bit: Measure[Kind.Data] = make(Kind.Data, "bit", Ratio.One)
  val Byte: Measure[Kind.Data] = make(Kind.Data, "B", Ratio(8))
  val Kilobyte: Measure[Kind.Data] = make(Kind.Data, "kB", Ratio(8000))
  val Megabyte: Measure[Kind.Data] = make(Kind.Data, "MB", Ratio(8000000))
  val Gigabyte: Measure[Kind.Data] = make(Kind.Data, "GB", Ratio(8000000000L))
  val Terabyte: Measure[Kind.Data] = make(Kind.Data, "TB", Ratio(8000000000000L))
  val Kibibyte: Measure[Kind.Data] = make(Kind.Data, "KiB", Ratio(8192))
  val Mebibyte: Measure[Kind.Data] = make(Kind.Data, "MiB", Ratio(8388608))
  val Gibibyte: Measure[Kind.Data] = make(Kind.Data, "GiB", Ratio(8589934592L))
  val Tebibyte: Measure[Kind.Data] = make(Kind.Data, "TiB", Ratio(8796093022208L))

  /** A code list an authority publishes for units of measure - UN/CEFACT Recommendation 20 on an
    * EN 16931 invoice line, a revenue authority's own unit codes on a fiscal document - mapping
    * each code to the measure it names, on the dynamic arm, since a list spans kinds. A measure
    * listed under several codes reads from each and is written as the first (Recommendation 20's
    * `EA`, `C62` and `H87` all read as an each). Codes are matched as the list writes them; both
    * lookups are one map read. Instances via [[Codes$ Codes]].
    */
  final case class Codes private (rows: Vector[(String, Measure[Kind])])
    (private[quantity] val byCode: Map[String, Measure[Kind]], private[quantity] val byMeasure: Map[Measure[Kind], String])
      derives CanEqual

  /** The data door and the lookups for [[Codes]]. */
  object Codes:
    // The first row a measure is listed under is the one it is written as.
    private def build(rows: Vector[(String, Measure[Kind])]): Codes =
      new Codes(rows)(rows.toMap, rows.reverseIterator.map((k, m) => m -> k).toMap)

    /** A deployment's list, an authority's codes with any measures of its own added, refused with
      * every row's issue at once.
      */
    def of(rows: (String, Measure[Kind])*): Either[Error.Rows, Codes] =
      // The codes seen are a Map's keys: on Native a library Set links a toString formatter for its
      // nodes, and a TreeSet does too beside world's Set-typed paths.
      val issues = rows.iterator.zipWithIndex
        .foldLeft((Vector.empty[Error.Issue], Map.empty[String, Unit])) { case ((found, seen), ((code, _), i)) =>
          if spaces.padded(code) then (found :+ Error.Code(i), seen)
          else if seen.contains(code) then (found :+ Error.Repeated(i), seen)
          else (found, seen.updated(code, ()))
        }
        ._1
      if issues.isEmpty then Right(build(rows.toVector)) else Left(Error.Rows(issues))

    /** The measure the code names, where the list has it. */
    def at(c: Codes, code: String): Option[Measure[Kind]] = c.at(code)

    /** The code the list writes the measure as. */
    def code(c: Codes, m: Measure[? <: Kind]): Option[String] = c.code(m)

    extension (c: Codes)
      /** The measure the code names, where the list has it. */
      @targetName("extAt")
      def at(code: String): Option[Measure[Kind]] = c.byCode.get(code)

      /** The code the list writes the measure as: the first it lists the measure under. */
      @targetName("extCode")
      def code(m: Measure[? <: Kind]): Option[String] = c.byMeasure.get(m.dynamic)
  end Codes

  extension [K <: Kind](m: Measure[K])
    // Overloads rather than one `into` parameter: an `into`-typed extension takes no part in apply
    // insertion from another module (Scala 3.9.0). Retire once it does.
    /** A quantity of this measure: `Measure.Dozen(3)`, `Measure.Kilogram(BigDecimal("2.5"))`. */
    def apply(amount: Ratio): Quantity[K] = Quantity(amount, m)

    /** The measure with its kind carried only in the value - the dynamic arm. */
    def dynamic: Measure[Kind] = new Measure[Kind](m.kind, m.symbol, m.factor)
    def apply(amount: Int): Quantity[K] = Quantity(Ratio(amount), m)

    /** A whole amount past an `Int`: a data size in bytes, a memory cost in kibibytes. */
    def apply(amount: Long): Quantity[K] = Quantity(Ratio(amount), m)
    def apply(amount: BigDecimal): Quantity[K] = Quantity(Ratio(amount), m)
    inline def apply(amount: Double): Quantity[K] =
      scala.compiletime.error("binary floating-point cannot carry exact amounts; construct from a decimal string or integer")
    inline def apply(amount: Float): Quantity[K] =
      scala.compiletime.error("binary floating-point cannot carry exact amounts; construct from a decimal string or integer")
  end extension

  extension (m: Measure[Kind])
    /** The same measure re-entered at a static kind, where its kind is `K`: what a row's or an
      * invoice line's measure needs to build a table declared over a static kind.
      */
    def in[K <: Kind & Singleton](using k: ValueOf[K]): Option[Measure[K]] =
      Option.when(m.kind == k.value)(new Measure[K](k.value, m.symbol, m.factor))

  given equality: [K <: Kind] => CanEqual[Measure[K], Measure[K]] = CanEqual.derived
end Measure

/** An exact amount of some measure: the amount is stored in the measure it was given, so `3`
  * dozen stays three-of-dozen for presentation while comparing and converting exactly. One
  * type whose parameter is the kind as far as the program knows it: where the kind is one value
  * held while compiling -
  * `Quantity[Kind.Mass]`, or a deployment's kind in a stable `val` - two quantities combine
  * totally and a mixed pair does not compile; where it is known only at run time
  * (`Quantity[Kind]`: a line of a document whose unit came from a row) the measure carries
  * it and a mixed pair is a typed [[Kind.Error.Mismatch]]. `dynamic` widens and `in[K]`
  * re-enters the static arm.
  */
final case class Quantity[K <: Kind](amount: Ratio, measure: Measure[K])

/** Arithmetic, conversion, and comparison for [[Quantity]], on both arms. */
object Quantity:
  /** Why a quantity is no whole count of a measure. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The quantity is no whole number of the measure: `1.5 KiB` in kibibytes, `12 bit` in bytes. */
    case object Fractional extends Error("the quantity is no whole number of the measure")
    type Fractional = Fractional.type

    /** The whole count lies outside the span asked for. */
    case object Outside extends Error("the whole count lies outside the span asked for")
    type Outside = Outside.type

  /** The quantity as a whole count of a measure of its kind, within `span`. */
  def whole[K <: Kind & Singleton](q: Quantity[K], m: Measure[K], span: (min: Long, max: Long)): Either[Error, Long] =
    q.whole(m, span)

  /** The same quantity under another measure of its kind, exactly. */
  def in[K <: Kind & Singleton](q: Quantity[K], m: Measure[K]): Quantity[K] = q.in(m)

  /** The same quantity under another measure, where the measure is of its kind. */
  @targetName("dynamicInForwarder")
  def in(q: Quantity[Kind], m: Measure[Kind]): Either[Kind.Error.Mismatch, Quantity[Kind]] = q.in(m)

  /** This quantity under another kind, through the product's own declared conversion. */
  def via[A <: Kind, B <: Kind](q: Quantity[A], c: Conversion[A, B]): Quantity[B] = q.via(c)

  /** The amount rounded to `scale` decimal places by `mode`, keeping the measure. */
  def rounded[K <: Kind](q: Quantity[K], scale: Int, mode: Rounding): Quantity[K] = q.rounded(scale, mode)

  // What reads one quantity alone serves both arms.
  extension [K <: Kind](q: Quantity[K])
    /** The kind the quantity's measure measures. */
    def kind: Kind = q.measure.kind

    /** The amount at the kind's base scale. */
    def base: Ratio = q.amount * q.measure.factor

    /** The same quantity with its kind carried only in the value. */
    def dynamic: Quantity[Kind] = Quantity(q.amount, q.measure.dynamic)

    @targetName("negated") def unary_- : Quantity[K] = Quantity(-q.amount, q.measure)
    @targetName("multiply") def *(k: Ratio): Quantity[K] = Quantity(q.amount * k, q.measure)
    @targetName("multiplyInt") def *(k: Int): Quantity[K] = Quantity(q.amount * k, q.measure)
    @targetName("multiplyDouble") inline def *(k: Double): Quantity[K] =
      scala.compiletime.error("binary floating-point cannot carry exact amounts; construct from a decimal string or integer")
    @targetName("divide") def /(parts: Int): Either[Undefined, Quantity[K]] =
      (q.amount / Ratio(parts)).map(Quantity(_, q.measure))

    /** This quantity under another kind, through the product's own declared conversion -
      * the supplier-sells-by-kilogram, shelf-sells-by-piece intake step, exact throughout.
      */
    @targetName("extVia")
    def via[B <: Kind](c: Conversion[K, B]): Quantity[B] =
      Quantity((q.base * c.factor).over(c.target.factor), c.target)

    /** The amount rounded to `scale` decimal places by `mode`, keeping the measure - the
      * scale's print precision, the stock ledger's declared precision. Nothing else here rounds.
      */
    @targetName("extRounded")
    def rounded(scale: Int, mode: Rounding): Quantity[K] =
      Quantity(Ratio(q.amount.decimal(scale, mode)), q.measure)

    def isZero: Boolean = q.amount.isZero
  end extension

  // Two quantities of one kind: total on the static arm, where the type says they agree.
  extension [K <: Kind & Singleton](q: Quantity[K])
    /** The same quantity under another measure of its kind, exactly. */
    @targetName("extIn")
    def in(m: Measure[K]): Quantity[K] = Quantity(q.base.over(m.factor), m)

    @targetName("add") def +(o: Quantity[K]): Quantity[K] =
      Quantity(q.amount + o.base.over(q.measure.factor), q.measure)
    @targetName("subtract") def -(o: Quantity[K]): Quantity[K] =
      Quantity(q.amount - o.base.over(q.measure.factor), q.measure)

    /** Same magnitude, regardless of measure: `Dozen(1) =~ Each(12)`. */
    @targetName("equivalent") def =~(o: Quantity[K]): Boolean = q.base == o.base

    @targetName("lessThan") def <(o: Quantity[K]): Boolean = q.base < o.base
    @targetName("lessOrEqual") def <=(o: Quantity[K]): Boolean = q.base <= o.base
    @targetName("greaterThan") def >(o: Quantity[K]): Boolean = q.base > o.base
    @targetName("greaterOrEqual") def >=(o: Quantity[K]): Boolean = q.base >= o.base

    /** The quantity as a whole count of `m`, within `span`, which holds both its ends: a configured
      * size as the bytes a buffer holds (`size.whole(Byte, (0, Int.MaxValue))`), a memory cost in
      * kibibytes. `Fractional` where it is no whole number of `m`; `Outside` where the whole count lies
      * outside the span, as every whole count does where the span's minimum passes its maximum.
      */
    @targetName("extWhole")
    def whole(m: Measure[K], span: (min: Long, max: Long)): Either[Error, Long] =
      q.base
        .over(m.factor)
        .whole
        .toRight(Error.Fractional)
        .flatMap(n => if n.isValidLong && n.toLong >= span.min && n.toLong <= span.max then Right(n.toLong) else Left(Error.Outside))

    /** The quantity as a whole count of `m`: `Outside` where the count passes a `Long`. */
    @targetName("extWholeLong")
    def whole(m: Measure[K]): Either[Error, Long] = q.whole(m, (Long.MinValue, Long.MaxValue))
  end extension

  // The same operations on the dynamic arm, where the kinds are checked.
  extension (q: Quantity[Kind])
    /** The same quantity under another measure, where the measure is of its kind. */
    @targetName("dynamicIn") def in(m: Measure[Kind]): Either[Kind.Error.Mismatch, Quantity[Kind]] =
      if q.kind == m.kind then Right(Quantity(q.base.over(m.factor), m)) else Left(Kind.Error.Mismatch(q.kind, m.kind))

    @targetName("dynamicAdd") def +(o: Quantity[Kind]): Either[Kind.Error.Mismatch, Quantity[Kind]] =
      if q.kind == o.kind then Right(Quantity(q.amount + o.base.over(q.measure.factor), q.measure))
      else Left(Kind.Error.Mismatch(q.kind, o.kind))
    @targetName("dynamicSubtract") def -(o: Quantity[Kind]): Either[Kind.Error.Mismatch, Quantity[Kind]] =
      if q.kind == o.kind then Right(Quantity(q.amount - o.base.over(q.measure.factor), q.measure))
      else Left(Kind.Error.Mismatch(q.kind, o.kind))

    /** Re-enters the static arm where the kind is the one asked for. */
    def in[K <: Kind & Singleton](using k: ValueOf[K]): Option[Quantity[K]] =
      Option.when(q.kind == k.value)(Quantity(q.amount, new Measure[K](k.value, q.measure.symbol, q.measure.factor)))
  end extension

  // Cut-to-size area (tiles, glass, fabric, timber) and freight cubing, each in the derived kind's
  // SI measure: no task needs a power beyond these, so there is no general dimension algebra.
  extension (q: Quantity[Kind.Length])
    @targetName("area") def *(o: Quantity[Kind.Length]): Quantity[Kind.Area] =
      Quantity(q.base * o.base, Measure.SquareMetre)

  extension (a: Quantity[Kind.Area])
    @targetName("volume") def *(l: Quantity[Kind.Length]): Quantity[Kind.Volume] =
      Quantity(a.base * l.base, Measure.CubicMetre)

  extension (l: Quantity[Kind.Length])
    @targetName("volumeCommuted") def *(a: Quantity[Kind.Area]): Quantity[Kind.Volume] =
      Quantity(l.base * a.base, Measure.CubicMetre)

  given equality: [K <: Kind] => CanEqual[Quantity[K], Quantity[K]] = CanEqual.derived
  // An order exists where the type says the kinds agree; on the dynamic arm two quantities
  // of different kinds have none.
  given ordering: [K <: Kind & Singleton] => Ordering[Quantity[K]] = Ordering.by(_.base)
end Quantity

/** A typed conversion between kinds: the product's own fact - "5 kg is 3 pieces" - captured
  * once, applied explicitly, never ambient (dimensional safety survives because nothing
  * converts without a declared value). Instances via [[Conversion$ Conversion]].
  */
final case class Conversion[A <: Kind, B <: Kind] private (factor: Ratio, source: Measure[A], target: Measure[B])

/** Capture and application for [[Conversion]]. */
object Conversion:
  /** The conversion the captured pair states: `Conversion.of(Measure.Kilogram(5), Measure.Each(3))`
    * converts mass to pieces at the product's own rate. `Undefined` when `from` is zero.
    */
  def of[A <: Kind, B <: Kind](from: Quantity[A], to: Quantity[B]): Either[Undefined, Conversion[A, B]] =
    (to.base / from.base).map(Conversion(_, from.measure, to.measure))

  extension [A <: Kind, B <: Kind](c: Conversion[A, B])
    def inverse: Either[Undefined, Conversion[B, A]] =
      c.factor.inverse.map(Conversion(_, c.target, c.source))

  given equality: [A <: Kind, B <: Kind] => CanEqual[Conversion[A, B], Conversion[A, B]] = CanEqual.derived
end Conversion

extension (dt: DateTime)
  /** Civil date-time plus a duration quantity, at DateTime's own second precision: a
    * quantity with a sub-second remainder is the caller's rounding decision
    * (`q.rounded(0, mode)`) before this boundary, never a silent one inside it. Civil
    * arithmetic is zone-free by construction: adding `Measure.Hour(24)` is elapsed civil
    * time, and what a wall clock does across a DST transition is the zone vocabulary's
    * business (`Zone.resolve`), not this operation's.
    */
  @targetName("dateTimePlus")
  def +(q: Quantity[Kind.Duration]): Either[DateTime.Error.Precision | Date.Error.Year, DateTime] =
    q.in(Measure.Second).amount.whole match
      case None => Left(DateTime.Error.Precision)
      // Past a Long, the seconds are more days than the Int day count holds.
      case Some(s) if !s.isValidLong => Left(Date.Error.Year)
      case Some(s)                   =>
        val clock = dt.time.seconds + Math.floorMod(s.toLong, 86400L)
        val days = Math.floorDiv(s.toLong, 86400L) + clock / 86400
        if days < Int.MinValue || days > Int.MaxValue then Left(Date.Error.Year)
        else (dt.date + Days(days.toInt)).map(d => DateTime(d, Time.fromSeconds((clock % 86400).toInt)))

  @targetName("dateTimeMinusDuration")
  def -(q: Quantity[Kind.Duration]): Either[DateTime.Error.Precision | Date.Error.Year, DateTime] = dt + -q

  /** The exact elapsed civil duration from `other` to this date-time: the billable job, the hire
    * period, the shift length.
    */
  @targetName("dateTimeMinus")
  def -(other: DateTime): Quantity[Kind.Duration] =
    val seconds =
      (dt.date - other.date).value.toLong * 86400L + (dt.time.seconds - other.time.seconds)
    Measure.Second(Ratio(seconds))
end extension

extension (i: Instant)
  /** Advances an instant by an exact duration, at the instant's own second denomination:
    * a sub-second remainder is the caller's rounding decision before this boundary, as at
    * [[DateTime]].
    */
  @targetName("instantPlus")
  def +(q: Quantity[Kind.Duration]): Either[Instant.Error, Instant] =
    q.in(Measure.Second).amount.whole match
      case Some(s) if (BigInt(i.seconds) + s).isValidLong => Right(Instant.seconds((BigInt(i.seconds) + s).toLong))
      case Some(_)                                        => Left(Instant.Error.Range)
      case None                                           => Left(Instant.Error.Precision)

  @targetName("instantMinusDuration")
  def -(q: Quantity[Kind.Duration]): Either[Instant.Error, Instant] = i + -q

  /** The exact elapsed duration from `other` to this instant, in whole seconds. */
  @targetName("instantMinus")
  def -(other: Instant): Quantity[Kind.Duration] =
    Measure.Second(Ratio.make(BigInt(i.seconds) - BigInt(other.seconds), BigInt(1)))
end extension

extension (m: Moment)
  /** Advances a moment by an exact duration at its own nanosecond denomination; a
    * sub-nanosecond remainder is the caller's rounding decision, as at the coarser types.
    */
  @targetName("momentPlus")
  def +(q: Quantity[Kind.Duration]): Either[Moment.Error.Precision | Moment.Error.Range, Moment] =
    q.in(Measure.Nanosecond).amount.whole match
      case Some(n) =>
        val total = BigInt(m.seconds) * 1000000000L + m.nano + n
        val secs = total / 1000000000L
        val rem = total % 1000000000L
        val (s, r) = if rem < 0 then (secs - 1, rem + 1000000000L) else (secs, rem)
        if s.isValidLong then Right(Moment.make(s.toLong, r.toInt))
        else Left(Moment.Error.Range)
      case None => Left(Moment.Error.Precision)

  @targetName("momentMinusDuration")
  def -(q: Quantity[Kind.Duration]): Either[Moment.Error.Precision | Moment.Error.Range, Moment] = m + -q

  /** The exact elapsed duration from `other` to this moment, to the nanosecond. */
  @targetName("momentMinus")
  def -(other: Moment): Quantity[Kind.Duration] =
    val nanos = (BigInt(m.seconds) - BigInt(other.seconds)) * 1000000000L + (m.nano - other.nano)
    Measure.Second(Ratio(nanos) * Ratio(1, 1000000000))
end extension

extension (w: Window[DateTime])
  /** The window's civil length: the hire period, the shift length. */
  @targetName("civilWindowLength")
  def length: Quantity[Kind.Duration] = w.end - w.start

extension (w: Window[Instant])
  @targetName("instantWindowLength")
  def length: Quantity[Kind.Duration] = w.end - w.start

extension (w: Window[Moment])
  /** The span's exact length, to the nanosecond. */
  @targetName("momentWindowLength")
  def length: Quantity[Kind.Duration] = w.end - w.start
