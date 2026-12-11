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

// A deployment's own axes: two read from its rows and one written in source, each held in a stable
// val, as a loader holds what it reads.
object deployment:
  private def read[E, A](e: Either[E, A]): A = e.fold(error => sys.error(error.toString), identity)

  val crates: Kind = read(Kind.of("crates"))
  val crate24: Measure[crates.type] = read(Measure.of(crates, "crate24", Ratio(24)))
  val crate: Measure[crates.type] = read(Measure.of(crates, "crate", Ratio.One))

  val bales: Kind = read(Kind.of("bales"))
  val bale: Measure[bales.type] = read(Measure.of(bales, "bale", Ratio.One))

  val sacks: Kind = Kind("sacks")

  val lines: Vector[Quantity[Kind]] = Vector(crate24(2).dynamic, crate(3).dynamic, bale(1).dynamic)
end deployment
