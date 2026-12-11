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
package linked

import world.*
import world.quantity.*

// A deployment's unit codes and the quantities its rows carry, read, converted and counted as a
// consumer's program does, so world-quantity's paths are held to linking no formatter and no
// regular-expression engine.
@main def quantity(): Unit =
  val box = Measure(Kind.Count, "box12", 12)
  val codes = Measure.Codes.of("KG" -> Measure.Kilogram.dynamic, "U" -> Measure.Each.dynamic, "BX" -> box.dynamic)
  val read = Vector
    (
      Kind.from("MASS").fold(_ => "refused", _.name),
      Kind.of("pallets").fold(_ => "refused", _.name),
      Measure.of(Kind.Mass, "sack", Ratio(50)).fold(_ => "refused", _.symbol),
      codes.fold(_ => "refused", _.at("BX").fold("none")(_.symbol)),
      codes.fold(_ => "refused", _.code(Measure.Each).getOrElse("none")),
      box(3).in(Measure.Each).whole(Measure.Each).fold(_ => "refused", _.toString),
      Measure.Kibibyte(4).whole(Measure.Byte, (0L, Int.MaxValue.toLong)).fold(_ => "refused", _.toString),
      Measure.Kilogram(BigDecimal("2.5")).in(Measure.Gram).whole(Measure.Gram).fold(_ => "refused", _.toString),
      (DateTime("2026-07-23T22:00") + Measure.Hour(10)).fold(_ => "refused", _.value)
    )
  val expected = Vector("mass", "pallets", "sack", "box12", "U", "36", "4096", "2500", "2026-07-24T08:00:00")
  expect(read == expected, read.mkString(", "))
  read.foreach(println)
end quantity
