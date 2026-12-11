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

import scala.annotation.targetName

import boilerplate.TypedError

/** Civil-period operands for calendar arithmetic: counts of calendar units, not durations - a
  * month has no fixed length, so month-class addition names its [[Overflow]] policy at the call
  * site. Values may be negative; a sum, difference or negation of counts that would leave the
  * `Int` range is a typed `Range` refusal. The exact units add to a date with the symbols; the
  * irregular ones take the verb `plus` with their policy, so the operand's type selects the
  * arithmetic and requires the policy exactly where one is needed.
  */
opaque type Days = Int

/** Construction, the count and the closed algebra for [[Days]]. */
object Days:
  /** Why a count could not be formed. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The result would leave the `Int` range. */
    case object Range extends Error("a count beyond the Int range")
    type Range = Range.type

  def apply(count: Int): Days = count
  private def exact(n: Long): Either[Error.Range, Days] =
    if n >= Int.MinValue && n <= Int.MaxValue then Right(n.toInt) else Left(Error.Range)
  extension (d: Days)
    /** The count of days - the argument `Days(n)` reconstructs it from. */
    @targetName("daysValue") def value: Int = d
    @targetName("daysPlus") def +(o: Days): Either[Error.Range, Days] = exact(d.toLong + o)
    @targetName("daysMinus") def -(o: Days): Either[Error.Range, Days] = exact(d.toLong - o)
    @targetName("daysNegated") def unary_- : Either[Error.Range, Days] = exact(-d.toLong)
  given equality: CanEqual[Days, Days] = CanEqual.derived
  given ordering: Ordering[Days] = Ordering.Int.on(identity)
end Days

/** Whole weeks: exactly seven days each, so week arithmetic is exact. */
opaque type Weeks = Int

/** Construction, the count and the closed algebra for [[Weeks]]. */
object Weeks:
  /** Why a count could not be formed. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The result would leave the `Int` range. */
    case object Range extends Error("a count beyond the Int range")
    type Range = Range.type

  def apply(count: Int): Weeks = count
  private def exact(n: Long): Either[Error.Range, Weeks] =
    if n >= Int.MinValue && n <= Int.MaxValue then Right(n.toInt) else Left(Error.Range)
  extension (w: Weeks)
    /** The count of weeks - the argument `Weeks(n)` reconstructs it from. */
    @targetName("weeksValue") def value: Int = w
    @targetName("weeksPlus") def +(o: Weeks): Either[Error.Range, Weeks] = exact(w.toLong + o)
    @targetName("weeksMinus") def -(o: Weeks): Either[Error.Range, Weeks] = exact(w.toLong - o)
    @targetName("weeksNegated") def unary_- : Either[Error.Range, Weeks] = exact(-w.toLong)
  given equality: CanEqual[Weeks, Weeks] = CanEqual.derived
  given ordering: Ordering[Weeks] = Ordering.Int.on(identity)
end Weeks

/** Calendar months - irregular, so additions carry an [[Overflow]] policy. */
opaque type Months = Int

/** Construction, the count and the closed algebra for [[Months]]. */
object Months:
  /** Why a count could not be formed. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The result would leave the `Int` range. */
    case object Range extends Error("a count beyond the Int range")
    type Range = Range.type

  def apply(count: Int): Months = count
  private def exact(n: Long): Either[Error.Range, Months] =
    if n >= Int.MinValue && n <= Int.MaxValue then Right(n.toInt) else Left(Error.Range)
  extension (m: Months)
    /** The count of months - the argument `Months(n)` reconstructs it from. */
    @targetName("monthsValue") def value: Int = m
    @targetName("monthsPlus") def +(o: Months): Either[Error.Range, Months] = exact(m.toLong + o)
    @targetName("monthsMinus") def -(o: Months): Either[Error.Range, Months] = exact(m.toLong - o)
    @targetName("monthsNegated") def unary_- : Either[Error.Range, Months] = exact(-m.toLong)
  given equality: CanEqual[Months, Months] = CanEqual.derived
  given ordering: Ordering[Months] = Ordering.Int.on(identity)
end Months

/** Calendar years: exactly twelve months each, sharing the month policy. */
opaque type Years = Int

/** Construction, the count and the closed algebra for [[Years]]. */
object Years:
  /** Why a count could not be formed. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The result would leave the `Int` range. */
    case object Range extends Error("a count beyond the Int range")
    type Range = Range.type

  def apply(count: Int): Years = count
  private def exact(n: Long): Either[Error.Range, Years] =
    if n >= Int.MinValue && n <= Int.MaxValue then Right(n.toInt) else Left(Error.Range)
  extension (y: Years)
    /** The count of years - the argument `Years(n)` reconstructs it from. */
    @targetName("yearsValue") def value: Int = y
    @targetName("yearsPlus") def +(o: Years): Either[Error.Range, Years] = exact(y.toLong + o)
    @targetName("yearsMinus") def -(o: Years): Either[Error.Range, Years] = exact(y.toLong - o)
    @targetName("yearsNegated") def unary_- : Either[Error.Range, Years] = exact(-y.toLong)
  given equality: CanEqual[Years, Years] = CanEqual.derived
  given ordering: Ordering[Years] = Ordering.Int.on(identity)
end Years
