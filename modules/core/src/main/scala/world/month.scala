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

import boilerplate.TypedError

/** A month of the Gregorian year, January to December. Distinguishes a calendar month from
  * the many other small integers civil arithmetic carries - a fiscal period ordinal, a day of
  * the month, a week number - so a month can only be built from a month, and the twelve cases
  * match exhaustively (seasonal and quarter logic needs no wildcard arm). Instances via
  * [[Month$ Month]].
  */
enum Month derives CanEqual:
  case January, February, March, April, May, June, July, August, September, October, November,
    December

/** Resolution and the month number for [[Month]]. */
object Month:
  /** Why a month could not be resolved. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** No month bears the number: it lies outside 1 to 12. */
    case object Unknown extends Error("month number outside 1 to 12")
    type Unknown = Unknown.type

  /** The twelve months in calendar order - the picker's own list. */
  val all: Vector[Month] = Month.values.toVector

  /** Resolves a month number, January being one - the lookup verb, as every code
    * resolution across the surface.
    */
  def from(number: Int): Either[Error.Unknown, Month] =
    if number >= 1 && number <= 12 then Right(Month.fromOrdinal(number - 1))
    else Left(Error.Unknown)

  private[world] def fromNumber(number: Int): Month = Month.fromOrdinal(number - 1)

  extension (m: Month)
    /** The month number, January being one - the argument [[Month.from]] resolves it from. */
    def value: Int = m.ordinal + 1

  given ordering: Ordering[Month] = Ordering.by(_.ordinal)
end Month
