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

import munit.FunSuite

class LocaleDigitsSuite extends FunSuite:

  // Default locales whose number systems write their own digits: Arabic-Indic, Devanagari, Persian
  // and Thai.
  private val locales = Vector("ar-EG", "hi-IN-u-nu-deva", "fa-IR", "th-TH-u-nu-thai")

  // The JVM default locale is process-wide state, so each body runs under it and puts back what it
  // found, whatever the body does. The JDK's own formatting must write other digits first: where the
  // locale took no effect, world's ASCII text would pass for nothing.
  private def under[A](tag: String)(body: => A): A =
    val saved = java.util.Locale.getDefault
    java.util.Locale.setDefault(java.util.Locale.forLanguageTag(tag))
    try
      assertNotEquals(String.format("%04d", Integer.valueOf(2026)), "2026", s"$tag is not in effect")
      body
    finally java.util.Locale.setDefault(saved)

  test("a date, a time, a date-time and a year-month write ASCII digits under a locale with its own"):
    locales.foreach { tag =>
      under(tag) {
        assertEquals(Date(2026, 7, 23).value, "2026-07-23", tag)
        assertEquals(Date(1, 1, 1).value, "0001-01-01", tag)
        assertEquals(Time(9, 5, 7).value, "09:05:07", tag)
        assertEquals(DateTime("2026-07-23T09:05:07").value, "2026-07-23T09:05:07", tag)
        assertEquals(YearMonth(2002, 3).value, "2002-03", tag)
        assertEquals(Interval("2026-01-01/2026-12-31").value, "2026-01-01/2026-12-31", tag)
        assertEquals(Date.parse(Date(2026, 7, 23).value), Right(Date(2026, 7, 23)), tag)
      }
    }

  test("an offset, a stamp's fraction and a moment write ASCII digits under a locale with its own"):
    locales.foreach { tag =>
      under(tag) {
        assertEquals(Offset("-05:30").value, "-05:30", tag)
        assertEquals(Offset("+03:00").value, "+03:00", tag)
        assertEquals
          (Stamp.of(DateTime("2026-08-21T12:00:00"), 5, Offset("+03:00")).map(_.value), Right("2026-08-21T12:00:00.000000005+03:00"), tag)
        assertEquals(Stamp("1985-04-12T23:20:50.52Z").value, "1985-04-12T23:20:50.52Z", tag)
        assertEquals(Moment("-1723456789.05").value, "-1723456789.05", tag)
      }
    }

  test("a zone's footer and a reading in it write ASCII digits under a locale with its own"):
    locales.foreach { tag =>
      under(tag) {
        assertEquals(Zone.Tail(Offset("+05:45")).value, "<+0545>-5:45", tag)
        assertEquals(timeFixtures.zones.kolkata.at(Instant.seconds(1784808000L)).map(_.value), Right("2026-07-23T17:30:00+05:30"), tag)
      }
    }
end LocaleDigitsSuite
