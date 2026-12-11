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

import world.Ratio
import world.quantity.*
import world.quantity.Measure.*

import munit.ScalaCheckSuite

import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class WholeSuite extends ScalaCheckSuite:

  private val buffer: (min: Long, max: Long) = (0L, Int.MaxValue.toLong)
  // RFC 9106's memory cost: at least eight kibibytes, at most an unsigned 32-bit count.
  private val memory: (min: Long, max: Long) = (8L, 4294967295L)

  test("a configured size is the whole bytes a buffer holds"):
    assertEquals(Kibibyte(4).whole(Byte, buffer), Right(4096L))
    assertEquals(Mebibyte(64).whole(Byte, buffer), Right(67108864L))
    assertEquals(Megabyte(1).whole(Byte, buffer), Right(1000000L))
    assertEquals(Kibibyte(Ratio(3, 2)).whole(Byte), Right(1536L))

  test("a memory cost is a whole count of kibibytes within its span"):
    assertEquals(Mebibyte(64).whole(Kibibyte, memory), Right(65536L))
    assertEquals(Gibibyte(1).whole(Kibibyte, memory), Right(1048576L))

  test("a size that is no whole number of the measure is refused as fractional"):
    assertEquals(Kibibyte(Ratio(3, 2)).whole(Kibibyte), Left(Quantity.Error.Fractional))
    assertEquals(Bit(12).whole(Byte), Left(Quantity.Error.Fractional))
    assertEquals(Kilobyte(1).whole(Kibibyte), Left(Quantity.Error.Fractional))
    assertEquals(Kibibyte(Ratio(3, 2)).whole(Kibibyte, buffer), Left(Quantity.Error.Fractional))

  test("a fraction is refused as fractional even where its count would also lie outside the span"):
    assertEquals(Bit(12).whole(Byte, (0L, 0L)), Left(Quantity.Error.Fractional))

  test("a buffer size past Int.MaxValue bytes is refused as outside"):
    assertEquals(Gibibyte(2).whole(Byte, buffer), Left(Quantity.Error.Outside))
    assertEquals(Gibibyte(5).whole(Byte, buffer), Left(Quantity.Error.Outside))
    assertEquals(Byte(Int.MaxValue.toLong).whole(Byte, buffer), Right(Int.MaxValue.toLong))
    assertEquals(Byte(Int.MaxValue.toLong + 1).whole(Byte, buffer), Left(Quantity.Error.Outside))

  test("the span holds both its ends"):
    assertEquals(Kibibyte(8).whole(Kibibyte, memory), Right(8L))
    assertEquals(Kibibyte(4294967295L).whole(Kibibyte, memory), Right(4294967295L))
    assertEquals(Kibibyte(7).whole(Kibibyte, memory), Left(Quantity.Error.Outside))
    assertEquals(Kibibyte(4294967296L).whole(Kibibyte, memory), Left(Quantity.Error.Outside))
    assertEquals(Byte(0).whole(Byte, buffer), Right(0L))

  test("the companion turns a quantity into a whole count as the extension does"):
    assertEquals(Quantity.whole(Kibibyte(4), Byte, (0L, 4096L)), Right(4096L))
    assertEquals(Quantity.whole(Kibibyte(4), Byte, (0L, 4095L)), Left(Quantity.Error.Outside))
    assertEquals(Quantity.whole(Bit(4), Byte, buffer), Left(Quantity.Error.Fractional))

  test("a negative size lies outside a span of sizes, and is a whole count within a Long"):
    assertEquals(Kibibyte(-1).whole(Byte, (0L, Long.MaxValue)), Left(Quantity.Error.Outside))
    assertEquals(Kibibyte(-1).whole(Byte), Right(-1024L))

  test("a reversed span refuses every quantity"):
    assertEquals(Byte(1).whole(Byte, (2L, 1L)), Left(Quantity.Error.Outside))
    assertEquals(Byte(1).whole(Byte, (1L, 0L)), Left(Quantity.Error.Outside))
    assertEquals(Byte(0).whole(Byte, (1L, 0L)), Left(Quantity.Error.Outside))

  test("without a span, a whole count is any a Long holds, and one past it is outside"):
    assertEquals(Gibibyte(5).whole(Byte), Right(5368709120L))
    assertEquals(Tebibyte(1).whole(Byte), Right(1099511627776L))
    assertEquals(Bit(Long.MaxValue).whole(Bit), Right(Long.MaxValue))
    assertEquals(Bit(Long.MinValue).whole(Bit), Right(Long.MinValue))
    assertEquals(Bit(Ratio(BigInt(Long.MaxValue) + 1)).whole(Bit), Left(Quantity.Error.Outside))
    assertEquals(Bit(Ratio(BigInt(Long.MinValue) - 1)).whole(Bit), Left(Quantity.Error.Outside))
    assertEquals(Bit(Ratio(BigInt(2).pow(70))).whole(Bit), Left(Quantity.Error.Outside))

  test("a whole count serves every kind, not data alone"):
    assertEquals(Hour(2).whole(Minute), Right(120L))
    assertEquals(Dozen(Ratio(1, 2)).whole(Each), Right(6L))
    assertEquals(Kilogram(BigDecimal("0.0015")).whole(Gram), Left(Quantity.Error.Fractional))

  property("a whole number of a data unit counts back as itself, and in bits as its exact product"):
    forAll(Gen.choose(-1000000000000L, 1000000000000L), generators.data) { (n, m) =>
      assertEquals(m(n).whole(m), Right(n))
      val bits = BigInt(n) * m.factor.numerator
      assertEquals(m(n).whole(Bit), if bits.isValidLong then Right(bits.toLong) else Left(Quantity.Error.Outside))
    }

  property("a whole count is admitted exactly where it lies within the span, both ends included"):
    val point = Gen.oneOf(Gen.choose(-20L, 20L), Gen.choose(Long.MinValue, Long.MaxValue))
    forAll(point, point, point) { (n, min, max) =>
      assertEquals(Byte(n).whole(Byte, (min, max)), if min <= n && n <= max then Right(n) else Left(Quantity.Error.Outside))
    }
end WholeSuite
