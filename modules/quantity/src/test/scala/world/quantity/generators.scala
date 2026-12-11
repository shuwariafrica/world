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

import world.DateTime
import world.Instant
import world.Moment
import world.Ratio
import world.quantity.*

import org.scalacheck.Gen

// Values as their own doors build them.
object generators:

  private def right[E, A](e: Either[E, A]): A = e.fold(error => sys.error(error.toString), identity)

  private val shippedKindName: Gen[String] =
    for
      k <- Gen.oneOf(Kind.all)
      flips <- Gen.listOfN(k.name.length, Gen.oneOf(true, false))
    yield k.name.zip(flips).map((c, up) => if up then c.toUpper else c).mkString

  // Names a loader meets: shipped names in any case, empty ones, ones padded with white space or a
  // control, and ordinary ones.
  val kindName: Gen[String] = Gen.frequency
    (
      2 -> shippedKindName,
      3 -> Gen.alphaStr,
      2 -> Gen.listOf(Gen.oneOf(Gen.alphaChar, Gen.oneOf(' ', '\t', '\u00A0', '\u0007', '-'))).map(_.mkString)
    )

  val amount: Gen[Ratio] =
    for
      n <- Gen.choose(-1000000000L, 1000000000L)
      d <- Gen.choose(1L, 1000000L)
    yield right(Ratio.of(n, d))

  val mass: Gen[Measure[Kind.Mass]] =
    Gen.oneOf(Measure.Kilogram, Measure.Gram, Measure.Milligram, Measure.Tonne, Measure.Pound, Measure.Ounce)

  val length: Gen[Measure[Kind.Length]] =
    Gen.oneOf
      (Measure.Metre, Measure.Centimetre, Measure.Millimetre, Measure.Kilometre, Measure.Inch, Measure.Foot, Measure.Yard, Measure.Mile)

  val data: Gen[Measure[Kind.Data]] =
    Gen.oneOf
      (
        Measure.Bit,
        Measure.Byte,
        Measure.Kilobyte,
        Measure.Megabyte,
        Measure.Gigabyte,
        Measure.Terabyte,
        Measure.Kibibyte,
        Measure.Mebibyte,
        Measure.Gibibyte,
        Measure.Tebibyte
      )

  val duration: Gen[Measure[Kind.Duration]] =
    Gen.oneOf
      (
        Measure.Nanosecond,
        Measure.Microsecond,
        Measure.Millisecond,
        Measure.Second,
        Measure.Minute,
        Measure.Hour,
        Measure.Day
      )

  val massQuantity: Gen[Quantity[Kind.Mass]] = for m <- mass; a <- amount yield m(a)

  // A civil date-time anywhere in the calendar's years 1 to 9999.
  val dateTime: Gen[DateTime] = Gen.choose(-62135596800L, 253402300799L).map(s => right(Instant.seconds(s).utc))

  // A machine timestamp within some thirty thousand years of the epoch, at any nanosecond.
  val moment: Gen[Moment] =
    for
      s <- Gen.choose(-1000000000000L, 1000000000000L)
      n <- Gen.choose(0, 999999999)
    yield right(Moment.of(s, n))

  // A code list's rows as a loader reads them: codes that repeat, are empty, or are padded.
  val rows: Gen[Vector[(String, Measure[Kind])]] =
    val code = Gen.oneOf("KG", "U", "L", "BX", "", " U", "KG ", "\u00A0L", "\tBX", "kg")
    val measure = Gen.oneOf(Measure.Kilogram.dynamic, Measure.Each.dynamic, Measure.Litre.dynamic, Measure.Gram.dynamic)
    Gen.choose(0, 8).flatMap(n => Gen.listOfN(n, Gen.zip(code, measure)).map(_.toVector))
end generators
