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

import boilerplate.EnumSet

// Every zero-padded text world-core writes, and check-digit completion under each family that
// writes digits.
@main def texts(): Unit =
  object Bank extends Authority("a bank")
  def scheme(check: Scheme.Check, mask: Vector[Scheme.Segment]) =
    Scheme.of(Bank, Account, "account", Scheme.Rules(Scheme.Normalisation(" ", Scheme.Fold.Upper), mask, check))
  val left = scheme(Scheme.Check.Mod97(Scheme.Anchor.Left), Vector(Scheme.Segment.Run("A-Z", 2, 2), Scheme.Segment.Run("0-9A-Z", 2, 30)))
  val right = scheme(Scheme.Check.Mod97(Scheme.Anchor.Right), Vector(Scheme.Segment.Run("0-9A-Z", 3, 30)))
  val cyclic = scheme(Scheme.Check.Cyclic(Vector(3, 1), 10, Scheme.Anchor.Right, ""), Vector(Scheme.Segment.Run("0-9", 13, 13)))
  val written = Vector
    (
      left.flatMap(_.of("GBWEST12345698765432")).fold(_ => "refused", _.value),
      right.flatMap(_.of("5493001KJTIIGC8Y1R")).fold(_ => "refused", _.value),
      cyclic.flatMap(_.of("400638133393")).fold(_ => "refused", _.value),
      Date.of(2026, 2, 8).fold(_ => "refused", _.value),
      Time.of(9, 5, 7).fold(_ => "refused", _.value),
      YearMonth.of(2026, 7).fold(_ => "refused", _.value),
      Offset.of(330).fold(_ => "refused", _.value),
      Stamp.of(DateTime(Date(2026, 1, 1), Time(0, 0)), 5, Offset.utc).fold(_ => "refused", _.value),
      Moment.of(1_700_000_000L, 500_000_000).fold(_ => "refused", _.value),
      Zone.Tail.parse("<+0545>-5:45").fold(_ => "refused", _.value),
      Zone.Tail.parse("IST-1GMT0,M10.5.0,M3.5.0/1").fold(_ => "refused", _.value)
    )
  val expected = Vector
    (
      "GB82WEST12345698765432",
      "5493001KJTIIGC8Y1R12",
      "4006381333931",
      "2026-02-08",
      "09:05:07",
      "2026-07",
      "+05:30",
      "2026-01-01T00:00:00.000000005Z",
      "1700000000.5",
      "<+0545>-5:45",
      "<+01>-1<+00>0,M10.5.0,M3.5.0/1"
    )
  expect(written == expected, written.mkString(", "))
  written.foreach(println)
end texts

// Each set world-core builds itself, written through its Set type, and the weekdays a calendar rests on
// and a weekly rule falls on, written through their cases: a library HashSet among them would bring its
// node's toString, which formats.
@main def sets(): Unit =
  val personal = Classification.personal(Classification.Category.Health, Classification.Category.Family)
  val week = BusinessCalendar.weekly(Week(Weekday.Monday, 4, Weekday.Saturday, Weekday.Sunday))
  val brunei = BusinessCalendar.weekly(EnumSet(Weekday.Friday, Weekday.Sunday))
  val classes = Recurrence.of
    (Date(2026, 7, 21), Recurrence.Rule.Weekly(1, EnumSet(Weekday.Tuesday, Weekday.Thursday)), Recurrence.Until.Count(3))
  val names = Places.empty.names(ISO3166.Codes("territory", "KE"), Date(2026, 1, 1))
  val named = Places.empty.named("Kenya", Date(2026, 1, 1))
  val written = Vector
    (
      personal.toString,
      week.rest.toList.toString,
      brunei.rest.toList.toString,
      classes.flatMap(_.occurrences(Interval("2026-07-01/2026-07-31"))).fold(_ => "refused", _.map(_.value).mkString(" ")),
      names.toString,
      named.toString,
      week.business(Date(2026, 7, 25)).fold(_ => "refused", _.toString)
    )
  val expected = Vector
    (
      "Personal(ListSet(Category(health), Category(family details)))",
      "List(Saturday, Sunday)",
      "List(Friday, Sunday)",
      "2026-07-21 2026-07-23 2026-07-28",
      "ListSet()",
      "ListSet()",
      "false"
    )
  expect(written == expected, written.mkString(", "))
  written.foreach(println)
end sets
