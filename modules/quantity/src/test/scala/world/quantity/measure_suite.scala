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
package consumer

import scala.compiletime.testing.typeCheckErrors
import scala.compiletime.testing.typeChecks

import world.Ratio
import world.quantity.*
import world.quantity.Measure.*

import munit.FunSuite

import consumer.diagnostics.refuses

class MeasureSuite extends FunSuite:

  test("a packaging literal is the measure its validated door builds, typed by its kind"):
    assertEquals(Right(Measure(Kind.Count, "crate24", 24)), Measure.of(Kind.Count, "crate24", Ratio(24)))
    assert
      (typeChecks
        ("""val m: world.quantity.Measure[world.quantity.Kind.Count] = world.quantity.Measure(world.quantity.Kind.Count, "crate24", 24)"""))
    refuses
      (
        typeCheckErrors
          ("""val m: world.quantity.Measure[world.quantity.Kind.Mass] = world.quantity.Measure(world.quantity.Kind.Count, "crate24", 24)"""),
        "Required: world.quantity.Measure[world.quantity.Kind.Mass]"
      )

  test("a packaging literal on a deployment's own kind measures that kind"):
    val sack = Measure(deployment.sacks, "sack50", 50)
    assertEquals(sack(2).base, Ratio(100))
    assertEquals(sack(2).kind, Kind("sacks"))

  test("a packaging literal whose factor is not positive does not compile"):
    refuses
      (typeCheckErrors("""world.quantity.Measure(world.quantity.Kind.Count, "bad", 0)"""),
       "invalid measure: bad has a factor that is not positive")
    refuses
      (typeCheckErrors("""world.quantity.Measure(world.quantity.Kind.Count, "credit", -12)"""),
       "invalid measure: credit has a factor that is not positive")

  test("a packaging literal whose symbol is empty or padded does not compile"):
    refuses
      (typeCheckErrors("""world.quantity.Measure(world.quantity.Kind.Count, " crate", 24)"""),
       "the symbol \" crate\" is empty or padded with white space")
    refuses(typeCheckErrors("""world.quantity.Measure(world.quantity.Kind.Count, "crate\t", 24)"""), "is empty or padded with white space")
    refuses
      (typeCheckErrors("""world.quantity.Measure(world.quantity.Kind.Count, "", 24)"""),
       "the symbol \"\" is empty or padded with white space")

  test("a packaging literal padded with a no-break space or a control character does not compile"):
    refuses
      (typeCheckErrors("world.quantity.Measure(world.quantity.Kind.Count, \"crate24\\u00A0\", 24)"), "is empty or padded with white space")
    refuses
      (typeCheckErrors("world.quantity.Measure(world.quantity.Kind.Count, \"\\u0007crate24\", 24)"), "is empty or padded with white space")
    assert(typeChecks("world.quantity.Measure(world.quantity.Kind.Count, \"crate24\", 24)"))

  test("a packaging literal over a value known only at run time is directed to the data door"):
    refuses
      (
        typeCheckErrors("""{ val n = 24; world.quantity.Measure(world.quantity.Kind.Count, "crate24", n) }"""),
        "Measure literals must be constant; use Measure.of for runtime input"
      )
    refuses
      (
        typeCheckErrors("""{ def s = "crate24"; world.quantity.Measure(world.quantity.Kind.Count, s, 24) }"""),
        "Measure literals must be constant; use Measure.of for runtime input"
      )

  test("a measure read from data refuses an empty or padded symbol before its factor"):
    assertEquals(Measure.of(deployment.crates, "", Ratio.One), Left(Measure.Error.Symbol))
    assertEquals(Measure.of(deployment.crates, " crate", Ratio.One), Left(Measure.Error.Symbol))
    assertEquals(Measure.of(deployment.crates, "crate\n", Ratio.One), Left(Measure.Error.Symbol))
    assertEquals(Measure.of(deployment.crates, "", Ratio.Zero), Left(Measure.Error.Symbol))

  test("a measure read from data refuses a symbol padded with a no-break space or a control character, and takes it unpadded"):
    assertEquals(Measure.of(Kind.Mass, "kg\u00A0", Ratio.One), Left(Measure.Error.Symbol))
    assertEquals(Measure.of(Kind.Mass, "\u00A0kg", Ratio.One), Left(Measure.Error.Symbol))
    assertEquals(Measure.of(Kind.Mass, "kg\u0007", Ratio.One), Left(Measure.Error.Symbol))
    assertEquals(Measure.of(Kind.Mass, "kg", Ratio.One), Right(Kilogram))
    assertEquals(Measure.of(Kind.Volume, "gal\u00A0US", Ratio(BigDecimal("3.785411784"))).map(_.symbol), Right("gal\u00A0US"))

  test("a measure read from data refuses a factor that is not positive"):
    assertEquals(Measure.of(deployment.crates, "x", Ratio.Zero), Left(Measure.Error.Factor))
    assertEquals(Measure.of(Kind.Mass, "neg", -Ratio.One), Left(Measure.Error.Factor))
    assertEquals(Measure.of(Kind.Mass, "neg", Ratio(-1, 1000)), Left(Measure.Error.Factor))

  test("a measure read from data takes a fractional factor and measures exactly by it"):
    val cylinder = Measure.of(Kind.Mass, "cyl12.5", Ratio(BigDecimal("12.5"))).fold(e => fail(e.getMessage), identity)
    val perHundred = Measure.of(Kind.Mass, "100kg", Ratio(100)).fold(e => fail(e.getMessage), identity)
    assert(cylinder(2) =~ Kilogram(25))
    assertEquals(Kilogram(250).in(perHundred).amount, Ratio(5, 2))

  test("a measure read from data with a shipped measure's parts is that measure"):
    assertEquals(Measure.of(Kind.Mass, "kg", Ratio.One), Right(Kilogram))
    assertNotEquals(Measure.of(Kind.Mass, "kilo", Ratio.One), Right(Kilogram))

  test("the metric prefixes relate exactly"):
    assertEquals(Kilometre(1).in(Metre), Metre(1000))
    assert(Centimetre(100) =~ Metre(1))
    assert(Millimetre(10) =~ Centimetre(1))
    assert(Tonne(1) =~ Kilogram(1000))
    assert(Milligram(1000) =~ Gram(1))
    assert(Millilitre(1000) =~ Litre(1))
    assertEquals(CubicMetre(1).in(Litre), Litre(1000))
    assert(Hectare(1) =~ SquareMetre(10000))

  test("the non-metric measures convert exactly by their international definitions"):
    assertEquals(Pound(1).in(Gram).amount, Ratio(BigDecimal("453.59237")))
    assert(Ounce(16) =~ Pound(1))
    assertEquals(Inch(1).in(Millimetre).amount, Ratio(BigDecimal("25.4")))
    assert(Foot(1) =~ Inch(12))
    assert(Yard(1) =~ Foot(3))
    assert(Mile(1) =~ Yard(1760))
    assertEquals(Mile(1).in(Metre).amount, Ratio(BigDecimal("1609.344")))

  test("the US and imperial gallons are distinct measures, each exact"):
    assertEquals(GallonUS(1).in(Litre).amount, Ratio(BigDecimal("3.785411784")))
    assert((Inch(1) * Inch(1)) * Inch(231) =~ GallonUS(1))
    assertEquals(GallonImperial(1).in(Litre).amount, Ratio(BigDecimal("4.54609")))
    assert(GallonUS(1) < GallonImperial(1))
    assert(!(GallonUS(1) =~ GallonImperial(1)))

  test("the square foot converts exactly and is the square of the foot"):
    assertEquals(SquareFoot(1000).in(SquareMetre).amount, Ratio(9290304, 100000))
    assert(SquareFoot(1) =~ Foot(1) * Foot(1))
    assert(SquareFoot(144) =~ Foot(12) * Foot(12))

  test("the counts of one relate as their names say"):
    assert(Pair(1) =~ Each(2))
    assert(Dozen(1) =~ Each(12))
    assert(Gross(1) =~ Dozen(12))

  test("the watt-hour family is exact against the joule"):
    assert(WattHour(1) =~ Joule(3600))
    assert(KilowattHour(1) =~ Joule(3600000))
    assert(MegawattHour(1) =~ KilowattHour(1000))
    assert(Kilojoule(1) =~ Joule(1000))
    assert(Megajoule(1) =~ Kilojoule(1000))
    assertEquals(KilowattHour(1).in(Megajoule).amount, Ratio(18, 5))

  test("the byte is eight bits, and the decimal and binary data families are distinct units"):
    assert(Byte(1) =~ Bit(8))
    assert(Kilobyte(1) =~ Byte(1000))
    assert(Megabyte(1) =~ Byte(1000000))
    assert(Gigabyte(1) =~ Byte(1000000000))
    assert(Terabyte(1) =~ Megabyte(1000000))
    assert(Kibibyte(1) =~ Byte(1024))
    assert(Mebibyte(1) =~ Byte(1048576))
    assert(Gibibyte(1) =~ Byte(1073741824))
    assert(Tebibyte(1) =~ Mebibyte(1048576))
    assert(Kilobyte(1) < Kibibyte(1))
    assert(Gigabyte(1) < Gibibyte(1))

  test("the billing day is twenty-four hours, and the sub-second measures convert exactly"):
    assertEquals(Day(1).in(Hour), Hour(24))
    assert(Hour(1) =~ Minute(60))
    assert(Minute(1) =~ Second(60))
    assertEquals(Millisecond(1500).in(Second).amount, Ratio(3, 2))
    assertEquals(Nanosecond(1).in(Microsecond).amount, Ratio(1, 1000))
    assert(Microsecond(1000) =~ Millisecond(1))

  test("the shipped measures write the symbols their standards give"):
    val written = Vector(Kilogram, Tonne, Litre, CubicMetre, SquareFoot, Hectare, Each, Microsecond, KilowattHour, Byte, Kibibyte, Gigabyte)
      .map(_.dynamic.symbol)
    assertEquals(written, Vector("kg", "t", "l", "m3", "ft2", "ha", "ea", "\u00B5s", "kWh", "B", "KiB", "GB"))
    assertEquals(Vector(GallonUS.symbol, GallonImperial.symbol), Vector("gal US", "gal imp"))

  test("a measure held on the dynamic arm re-enters its own static kind and no other, and builds there"):
    assertEquals(Gram.dynamic.in[Kind.Mass], Some(Gram))
    assertEquals(Gram.dynamic.in[Kind.Length], None)
    assertEquals(deployment.crate24.dynamic.in[deployment.crates.type], Some(deployment.crate24))
    assertEquals(deployment.crate24.dynamic.in[deployment.bales.type], None)
    assertEquals(Gram.dynamic.in[Kind.Mass].map(g => (g(500) + Kilogram(1)).base), Some(Ratio(3, 2)))

  test("a measure widened to the dynamic arm keeps its kind, symbol and factor"):
    val m = Mebibyte.dynamic
    assertEquals((m.kind, m.symbol, m.factor), (Kind.Data: Kind, "MiB", Ratio(8388608)))
end MeasureSuite
