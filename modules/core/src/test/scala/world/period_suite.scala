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

import scala.compiletime.testing.typeCheckErrors

import world.timeGenerators.given

import munit.ScalaCheckSuite

import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class PeriodSuite extends ScalaCheckSuite:

  test("the operand's type selects the arithmetic: days and weeks by symbol, months and years by policy"):
    assertEquals(Date(2026, 1, 31) + Weeks(2), Right(Date(2026, 2, 14)))
    assertEquals(Date(2026, 1, 31).plus(Years(1), Overflow.Constrain), Right(Date(2027, 1, 31)))
    assertEquals(Date(2026, 3, 1) - Days(1), Right(Date(2026, 2, 28)))
    assertEquals(Date(2024, 3, 1) - Days(1), Right(Date(2024, 2, 29)))
    assertEquals(Date(2026, 3, 1) - Weeks(1), Right(Date(2026, 2, 22)))
    assertEquals(Date(2024, 2, 28) + Days(2), Right(Date(2024, 3, 1)))
    assertEquals(Date(2026, 12, 31) + Days(1), Right(Date(2027, 1, 1)))

  test("a month has no symbol, since a symbol cannot name its overflow policy"):
    assert(typeCheckErrors("world.Date(2026, 1, 31) + world.Months(1)").exists(_.message.contains("value + is not a member of world.Date")))
    assertEquals(typeCheckErrors("world.Date(2026, 1, 31).plus(world.Months(1), world.Overflow.Constrain)"), Nil)

  test("the difference of two dates is a signed count of nights"):
    assertEquals(Date(2026, 7, 23) - Date(2026, 1, 1), Days(203))
    assertEquals(Date(2026, 1, 1) - Date(2026, 7, 23), Days(-203))
    // A stay checked in on 21 August and out on 23 August is two nights.
    assertEquals(Date(2026, 8, 23) - Date(2026, 8, 21), Days(2))

  property("adding a date's difference from another lands on the other"):
    forAll((a: Date, b: Date) => (a + (b - a)) == Right(b) && (b - (b - a)) == Right(a))

  test("counts add, subtract and negate in their own unit"):
    assertEquals(Days(3) + Days(4), Right(Days(7)))
    assertEquals(Days(3) - Days(4), Right(Days(-1)))
    assertEquals(Weeks(1) + Weeks(1), Right(Weeks(2)))
    assertEquals(Months(12) - Months(1), Right(Months(11)))
    assertEquals(-Years(1), Right(Years(-1)))
    assertEquals(Years(Int.MaxValue) + Years(-1), Right(Years(Int.MaxValue - 1)))

  test("a sum, difference or negation leaving the Int range is a Range refusal"):
    assertEquals(Days(Int.MaxValue) + Days(1), Left(Days.Error.Range))
    assertEquals(Days(Int.MinValue) - Days(1), Left(Days.Error.Range))
    assertEquals(-Days(Int.MinValue), Left(Days.Error.Range))
    assertEquals(-Weeks(Int.MinValue), Left(Weeks.Error.Range))
    assertEquals(Weeks(Int.MaxValue) + Weeks(1), Left(Weeks.Error.Range))
    assertEquals(Months(Int.MinValue) - Months(1), Left(Months.Error.Range))
    assertEquals(-Months(Int.MinValue), Left(Months.Error.Range))
    assertEquals(Years(Int.MaxValue) + Years(1), Left(Years.Error.Range))
    assertEquals(-Years(Int.MinValue), Left(Years.Error.Range))

  property("a sum of days is exact or refused, never wrapped"):
    forAll(Gen.choose(Int.MinValue, Int.MaxValue), Gen.choose(Int.MinValue, Int.MaxValue)) { (a, b) =>
      val exact = a.toLong + b.toLong
      (Days(a) + Days(b)).fold(_ => exact > Int.MaxValue || exact < Int.MinValue, d => d.value.toLong == exact)
    }

  test("a count too large for the calendar is refused, however large its multiple"):
    assertEquals(Date(2026, 1, 1) + Weeks(613566757), Left(Date.Error.Year))
    assertEquals(Date(2026, 1, 1) - Weeks(613566757), Left(Date.Error.Year))
    assertEquals(Date(2026, 1, 1) + Weeks(Int.MaxValue), Left(Date.Error.Year))
    assertEquals(Date(2026, 1, 1).plus(Years(357913942), Overflow.Constrain), Left(Date.Error.Year))
    assertEquals(Date(2026, 1, 1).plus(Months(Int.MaxValue), Overflow.Constrain), Left(Date.Error.Year))
    assertEquals(Date(2026, 1, 1).plus(Months(Int.MinValue), Overflow.Constrain), Left(Date.Error.Year))
    assertEquals(Date(2026, 1, 1) - Days(Int.MinValue), Left(Date.Error.Year))
    assertEquals(Date(2026, 1, 1) + Days(Int.MaxValue), Left(Date.Error.Year))

  test("the calendar's own edges are reached and not passed"):
    assertEquals(Date(9999, 12, 30) + Days(1), Right(Date(9999, 12, 31)))
    assertEquals(Date(9999, 12, 31) + Days(1), Left(Date.Error.Year))
    assertEquals(Date(1, 1, 2) - Days(1), Right(Date(1, 1, 1)))
    assertEquals(Date(1, 1, 1) - Days(1), Left(Date.Error.Year))
    assertEquals(Date(9998, 12, 31).plus(Years(1), Overflow.Reject), Right(Date(9999, 12, 31)))

  test("each count's value is the argument that rebuilds it"):
    assertEquals(Days(Days(3).value), Days(3))
    assertEquals(Weeks(Weeks(2).value), Weeks(2))
    assertEquals(Months(Months(5).value), Months(5))
    assertEquals(Years(Years(1).value), Years(1))
    assert(Ordering[Days].lt(Days(-1), Days(0)))
    assert(Ordering[Months].lt(Months(1), Months(12)))

  test("a count has one name for its argument, and does not compare with another unit"):
    assert(typeCheckErrors("world.Days(3).count").exists(_.message.contains("count is not a member")))
    assert(typeCheckErrors("world.Days(7) == world.Weeks(1)").exists(_.message.contains("cannot be compared")))
    assertEquals(typeCheckErrors("world.Days(3).value"), Nil)
end PeriodSuite
