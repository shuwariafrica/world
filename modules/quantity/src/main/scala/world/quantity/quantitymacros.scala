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

import scala.quoted.*

@scala.annotation.publicInBinary
private[quantity] object literal:
  // Validates only: the inline body at the call site constructs the measure, typed by the kind
  // it is given.
  def measure(symbol: Expr[String], factor: Expr[Int])(using Quotes): Expr[Unit] =
    import quotes.reflect.report
    (symbol.value, factor.value) match
      case (Some(s), _) if world.spaces.padded(s) =>
        report.errorAndAbort
          (s"invalid measure: the symbol \"$s\" is empty or padded with white space, a control or a character that shows as nothing")
      case (Some(_), Some(n)) if n > 0 => '{ () }
      case (Some(s), Some(_))          => report.errorAndAbort(s"invalid measure: $s has a factor that is not positive")
      case _                           =>
        report.errorAndAbort("Measure literals must be constant; use Measure.of for runtime input")

  // `Kind.check` is the rule `Kind.of` applies, so a literal and a row refuse the same names.
  def kind(name: Expr[String])(using Quotes): Expr[Kind] =
    import quotes.reflect.report
    name.value match
      case Some(n) =>
        Kind.check(n) match
          case Some(reason) => report.errorAndAbort(s"invalid kind \"$n\": $reason")
          case None         => '{ Kind.make($name) }
      case None => report.errorAndAbort("Kind literals must be constant; use Kind.of for runtime input")
end literal
