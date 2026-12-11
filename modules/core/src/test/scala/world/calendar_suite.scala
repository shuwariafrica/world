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

import world.Calendar.Buddhist
import world.Calendar.Coptic
import world.Calendar.Ethiopic
import world.Calendar.Gregorian
import world.Calendar.Parts
import world.Calendar.ROC

import munit.ScalaCheckSuite

import org.scalacheck.Gen
import org.scalacheck.Prop.forAll

class CalendarSuite extends ScalaCheckSuite:

  // Enkutatash and Nayrouz, the Ethiopian and Coptic new years, fell on 11 September 2025.
  test("one day carries every calendar's labels at once"):
    assertEquals(Ethiopic.at(Date(2025, 9, 11)), Parts(2018, 1, 1))
    assertEquals(Coptic.at(Date(2025, 9, 11)), Parts(1742, 1, 1))
    assertEquals(Buddhist.at(Date(2025, 9, 11)), Parts(2568, 9, 11))
    assertEquals(ROC.at(Date(2025, 9, 11)), Parts(114, 9, 11))
    assertEquals(Gregorian.at(Date(2025, 9, 11)), Parts(2025, 9, 11))

  test("the Ethiopic and Coptic labels of one day are 276 years apart"):
    assertEquals(Ethiopic.at(Date(2024, 9, 11)).year - Coptic.at(Date(2024, 9, 11)).year, 276)

  test("the Thai Buddhist era is the common era plus 543"):
    assertEquals(Buddhist.of(2569, 1, 1), Right(Date(2026, 1, 1)))
    assertEquals(Buddhist.of(2484, 1, 1), Right(Date(1941, 1, 1)))
    assertEquals(Buddhist.at(Date(2026, 1, 1)), Parts(2569, 1, 1))

  test("the Minguo calendar's year 1 is 1912"):
    assertEquals(ROC.of(115, 1, 1), Right(Date(2026, 1, 1)))
    assertEquals(ROC.of(1, 1, 1), Right(Date(1912, 1, 1)))
    assertEquals(ROC.at(Date(1912, 1, 1)), Parts(1, 1, 1))
    assertEquals(ROC.at(Date(1911, 12, 31)), Parts(0, 12, 31))

  test("Ethiopic dates land on their Gregorian days, the day after the Unix epoch among them"):
    assertEquals(Ethiopic.of(2018, 1, 1), Right(Date(2025, 9, 11)))
    assertEquals(Ethiopic.of(2017, 1, 1), Right(Date(2024, 9, 11)))
    assertEquals(Ethiopic.of(1962, 4, 24), Right(Date(1970, 1, 2)))
    assertEquals(Ethiopic.of(2018, 10, 1), Right(Date(2026, 6, 8)))
    assertEquals(Ethiopic.at(Date(1970, 1, 2)), Parts(1962, 4, 24))

  test("Coptic dates land on their Gregorian days"):
    assertEquals(Coptic.of(1742, 1, 1), Right(Date(2025, 9, 11)))
    assertEquals(Coptic.of(1741, 1, 1), Right(Date(2024, 9, 11)))
    assertEquals(Coptic.at(Date(2024, 9, 11)), Parts(1741, 1, 1))

  test("Pagume's sixth day exists in Ethiopic leap years alone"):
    assertEquals(Ethiopic.of(2015, 13, 6), Right(Date(2023, 9, 11)))
    assertEquals(Ethiopic.at(Date(2023, 9, 11)), Parts(2015, 13, 6))
    assertEquals(Ethiopic.of(2016, 13, 6), Left(Calendar.Error.Day))
    assertEquals(Ethiopic.of(2015, 13, 7), Left(Calendar.Error.Day))
    assertEquals(Ethiopic.of(2015, 14, 1), Left(Calendar.Error.Month))

  test("Nasie, the Coptic thirteenth month, labels and round-trips at both its lengths"):
    assert(Coptic.of(1741, 13, 5).exists(d => Coptic.at(d) == Parts(1741, 13, 5)))
    assertEquals(Coptic.days(1741, 13), Some(5))
    assertEquals(Coptic.days(1743, 13), Some(6))
    assertEquals(Coptic.of(1741, 13, 6), Left(Calendar.Error.Day))

  test("labelled entry refuses through the named calendar, each refusal naming its component"):
    assertEquals(Buddhist.of(2569, 2, 30), Left(Calendar.Error.Day))
    assertEquals(Buddhist.of(2569, 13, 1), Left(Calendar.Error.Month))
    assertEquals(Buddhist.of(10543, 1, 1), Left(Calendar.Error.Year))
    assertEquals(Ethiopic.of(2018, 0, 1), Left(Calendar.Error.Month))
    assertEquals(Ethiopic.of(2018, 1, 31), Left(Calendar.Error.Day))
    assertEquals(Ethiopic.of(10000, 1, 1), Left(Calendar.Error.Year))
    assertEquals(Coptic.of(-300, 1, 1), Left(Calendar.Error.Year))

  test("the Gregorian labelling is an instance of the same contract"):
    assertEquals(Gregorian.of(2026, 7, 23), Right(Date(2026, 7, 23)))
    assertEquals(Gregorian.at(Date(2026, 7, 23)), Parts(2026, 7, 23))
    assertEquals(Gregorian.of(2023, 2, 29), Left(Calendar.Error.Day))

  test("date arithmetic never enters a calendar: thirty days after Enkutatash is Tikimt 1"):
    assertEquals((Date(2025, 9, 11) + Days(30)).map(Ethiopic.at), Right(Parts(2018, 2, 1)))

  test("a consumer's year relabelling joins as one line"):
    object Anka extends Calendar.Era("ANKA", -1000)
    assertEquals(Anka.of(3026, 7, 23), Right(Date(2026, 7, 23)))
    assertEquals(Anka.at(Date(2026, 7, 23)), Parts(3026, 7, 23))
    assertEquals(Anka.name, "ANKA")

  test("a picker reads each calendar's months per year and days per month"):
    assertEquals(Gregorian.months(2026), 12)
    assertEquals(Gregorian.days(2024, 2), Some(29))
    assertEquals(Gregorian.days(2026, 13), None)
    assertEquals(Ethiopic.months(2018), 13)
    assertEquals(Ethiopic.days(2015, 13), Some(6))
    assertEquals(Ethiopic.days(2016, 13), Some(5))
    assertEquals(Ethiopic.days(2016, 14), None)
    assertEquals(Buddhist.days(2567, 2), Some(29))

  test("each calendar carries its own name"):
    assertEquals
      (Vector(Gregorian, Buddhist, ROC, Coptic, Ethiopic).map(_.name), Vector("Gregorian", "Buddhist", "ROC", "Coptic", "Ethiopic"))

  property("every day reads back from each calendar's labels for it"):
    forAll(Gen.oneOf(Gregorian, Buddhist, ROC, Coptic, Ethiopic), timeGenerators.date) { (calendar, d) =>
      val parts = calendar.at(d)
      calendar.of(parts.year, parts.month, parts.day) == Right(d) && calendar.days(parts.year, parts.month).exists(_ >= parts.day)
    }
end CalendarSuite
