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

import org.scalacheck.Prop.forAll

class IntervalSuite extends ScalaCheckSuite:

  private def interval(start: Date, end: Date): Interval = Interval.of(start, end).fold(e => fail(e.getMessage), identity)
  private def window[A: Ordering](start: A, end: A): Window[A] = Window.of(start, end).fold(e => fail(e.getMessage), identity)

  private val policyYear = Interval("2026-01-01/2026-12-31")
  private def civil(s: String): DateTime = DateTime.parse(s).fold(e => fail(e.getMessage), identity)
  private val stay = window(civil("2026-08-21T14:00:00"), civil("2026-08-23T11:00:00"))
  private val nextStay = window(civil("2026-08-23T11:00:00"), civil("2026-08-25T11:00:00"))
  private val tenancy = Window.Ongoing(civil("2026-09-01T12:00:00"))

  test("a policy period reads and writes the ISO 8601 interval form"):
    assertEquals(Interval.parse("2026-01-01/2026-12-31").map(_.value), Right("2026-01-01/2026-12-31"))
    assertEquals(policyYear.start, Date(2026, 1, 1))
    assertEquals(policyYear.end, Date(2026, 12, 31))

  test("reversed bounds are a typed refusal, and a bound's own refusal is the date's"):
    assertEquals(Interval.of(Date(2026, 12, 31), Date(2026, 1, 1)), Left(Interval.Error.Reversed))
    assertEquals(Interval.parse("2026-12-31/2026-01-01"), Left(Interval.Error.Reversed))
    assertEquals(Interval.parse("2026-01-01/2026-02-30"), Left(Date.Error.Day))
    assertEquals(Interval.parse("2026-13-01/2026-12-31"), Left(Date.Error.Month))
    assertEquals(Interval.parse("2026-01-01"), Left(Interval.Error.Form))
    assertEquals(Interval.parse("2026-01-01/2026-01-02/2026-01-03"), Left(Interval.Error.Form))
    assertEquals(Interval.parse("2026-01-01/2026-12-31/"), Left(Interval.Error.Form))

  test("a single day is an interval containing itself alone"):
    val day = Interval(Date(2026, 7, 23))
    assertEquals(day.days, Days(1))
    assert(day.contains(Date(2026, 7, 23)))
    assert(!day.contains(Date(2026, 7, 24)))
    assert(!day.contains(Date(2026, 7, 22)))

  test("containment is inclusive at both edges, the policy year's last day covered"):
    assert(policyYear.contains(Date(2026, 1, 1)))
    assert(policyYear.contains(Date(2026, 12, 31)))
    assert(!policyYear.contains(Date(2027, 1, 1)))
    assert(!policyYear.contains(Date(2025, 12, 31)))

  test("an interval's length counts both edges, and a calendar month is one"):
    assertEquals(interval(Date(2026, 1, 1), Date(2026, 1, 31)).days, Days(31))
    assertEquals(policyYear.days, Days(365))
    assertEquals(Interval(YearMonth(2026, 2)).days, Days(28))
    assertEquals(Interval(YearMonth(2024, 2)).days, Days(29))
    assertEquals(Interval(YearMonth(2026, 2)).start, Date(2026, 2, 1))
    assertEquals(Interval(YearMonth(2026, 2)).end, Date(2026, 2, 28))

  test("intervals at both ends of the calendar keep their bounds"):
    val all = interval(Date(1, 1, 1), Date(9999, 12, 31))
    assertEquals((all.start, all.end), (Date(1, 1, 1), Date(9999, 12, 31)))
    assertEquals(interval(Date(1969, 12, 31), Date(1970, 1, 1)).days, Days(2))

  test("overlapping policy periods share the days both cover"):
    val next = interval(Date(2026, 7, 1), Date(2027, 6, 30))
    assert(policyYear.overlaps(next) && next.overlaps(policyYear))
    assertEquals(policyYear.intersection(next).map(_.value), Some("2026-07-01/2026-12-31"))
    assertEquals(policyYear.intersection(Interval(Date(2026, 12, 31))).map(_.value), Some("2026-12-31/2026-12-31"))

  test("disjoint intervals share nothing, and the uncovered days between them are their gap"):
    val january = Interval(YearMonth(2026, 1))
    val march = Interval(YearMonth(2026, 3))
    assert(!january.overlaps(march))
    assertEquals(january.intersection(march), None)
    assertEquals(january.gap(march), Some(Interval(YearMonth(2026, 2))))
    assertEquals(march.gap(january), Some(Interval(YearMonth(2026, 2))))
    assertEquals(january.union(march), None)

  test("consecutive statement periods abut, unite, and leave no gap"):
    val january = Interval(YearMonth(2026, 1))
    val february = Interval(YearMonth(2026, 2))
    assert(january.abuts(february) && february.abuts(january))
    assert(!january.overlaps(february))
    assertEquals(january.union(february), Some(interval(Date(2026, 1, 1), Date(2026, 2, 28))))
    assertEquals(january.gap(february), None)
    assert(!january.abuts(Interval(YearMonth(2026, 3))))

  test("intervals order by start, then by end"):
    assert(Ordering[Interval].lt(Interval(YearMonth(2026, 1)), Interval(YearMonth(2026, 2))))
    assert(Ordering[Interval].lt(Interval(Date(2026, 1, 1)), Interval(YearMonth(2026, 1))))

  property("the intersection is contained in both, and the union covers both where it exists"):
    forAll { (a: Interval, b: Interval) =>
      a.intersection(b).forall(i => a.contains(i.start) && a.contains(i.end) && b.contains(i.start) && b.contains(i.end))
      && (a.intersection(b).isDefined == a.overlaps(b))
      && a.union(b).forall(u => u.contains(a.start) && u.contains(a.end) && u.contains(b.start) && u.contains(b.end))
    }

  test("an interval literal is its wire form read while compiling"):
    assertEquals(Interval("2026-01-01/2026-12-31"), Interval.parse("2026-01-01/2026-12-31").fold(e => fail(e.getMessage), identity))
    assertEquals(Interval("2024-02-29/2024-02-29").days, Days(1))
    assert(typeCheckErrors("world.Interval(\"2026-12-31/2026-01-01\")").exists(_.message.contains("invalid interval")))
    assert(typeCheckErrors("{ val s = \"2026-01-01/2026-01-02\"; world.Interval(s) }").exists(_.message.contains("use Interval.parse")))
    assertEquals(typeCheckErrors("world.Interval(\"2026-01-01/2026-01-02\")"), Nil)

  test("a stay contains its check-in and not its check-out, and an empty or reversed stay is refused"):
    assert(stay.contains(civil("2026-08-21T14:00:00")))
    assert(stay.contains(civil("2026-08-23T10:59:59")))
    assert(!stay.contains(civil("2026-08-23T11:00:00")))
    assert(!stay.contains(civil("2026-08-21T13:59:59")))
    assertEquals(Window.of(civil("2026-08-21T14:00:00"), civil("2026-08-21T14:00:00")), Left(Window.Error.Empty))
    assertEquals(Window.of(civil("2026-08-23T11:00:00"), civil("2026-08-21T14:00:00")), Left(Window.Error.Empty))

  test("consecutive stays abut without overlapping, and unite"):
    assert(stay.abuts(nextStay) && nextStay.abuts(stay))
    assert(!stay.overlaps(nextStay))
    assertEquals(stay.intersection(nextStay), None)
    assertEquals(stay.union(nextStay).map(w => (w.start.value, w.end.value)), Some(("2026-08-21T14:00:00", "2026-08-25T11:00:00")))
    assertEquals(stay.gap(nextStay), None)

  test("a double booking shares its moments, and disjoint windows have a gap and no union"):
    val late = window(civil("2026-08-22T00:00:00"), civil("2026-08-24T00:00:00"))
    assert(stay.overlaps(late) && late.overlaps(stay))
    assertEquals(stay.intersection(late).map(w => (w.start.value, w.end.value)), Some(("2026-08-22T00:00:00", "2026-08-23T11:00:00")))
    assertEquals(stay.union(late).map(w => (w.start.value, w.end.value)), Some(("2026-08-21T14:00:00", "2026-08-24T00:00:00")))
    val far = window(civil("2026-08-26T00:00:00"), civil("2026-08-27T00:00:00"))
    assertEquals(stay.gap(far).map(w => (w.start.value, w.end.value)), Some(("2026-08-23T11:00:00", "2026-08-26T00:00:00")))
    assertEquals(far.gap(stay), stay.gap(far))
    assertEquals(stay.union(far), None)
    assert(!stay.overlaps(far))

  test("one window shape serves instants and moments, ordered by its bounds"):
    assert(window(Instant.seconds(10), Instant.seconds(20)).contains(Instant.seconds(15)))
    assert(!window(Instant.seconds(10), Instant.seconds(20)).contains(Instant.seconds(20)))
    val m5 = Moment.of(1, 5).fold(e => fail(e.getMessage), identity)
    val m6 = Moment.of(1, 6).fold(e => fail(e.getMessage), identity)
    assert(window(m5, m6).contains(m5))
    assert(!window(m5, m6).contains(m6))
    assert(Ordering[Window[DateTime]].lt(stay, nextStay))

  test("an ongoing tenancy contains its start and every moment after"):
    assert(tenancy.contains(civil("2026-09-01T12:00:00")))
    assert(tenancy.contains(civil("2030-01-01T00:00:00")))
    assert(!tenancy.contains(civil("2026-09-01T11:59:59")))

  test("an ongoing tenancy overlaps a booking only where the booking ends after it starts, either way round"):
    val across = window(civil("2026-08-31T12:00:00"), civil("2026-09-02T12:00:00"))
    assert(across.overlaps(tenancy) && tenancy.overlaps(across))
    // A booking ending at the moment the tenancy starts shares no moment with it.
    val before = window(civil("2026-08-31T12:00:00"), civil("2026-09-01T12:00:00"))
    assert(!before.overlaps(tenancy))
    assert(!tenancy.overlaps(before))
    assert(!tenancy.overlaps(stay) && !stay.overlaps(tenancy))

  test("an ongoing tenancy ended at a later moment is the window it ran, and ended at its start is refused"):
    assertEquals
      (tenancy.ends(civil("2027-08-31T12:00:00")).map(w => (w.start.value, w.end.value)),
       Right(("2026-09-01T12:00:00", "2027-08-31T12:00:00")))
    assertEquals(tenancy.ends(civil("2026-09-01T12:00:00")), Left(Window.Error.Empty))
    assertEquals(tenancy.ends(civil("2026-08-01T12:00:00")), Left(Window.Error.Empty))

  test("a month's billing clipped to a tenancy that began in it runs from the tenancy's start"):
    val september = window(civil("2026-09-01T00:00:00"), civil("2026-10-01T00:00:00"))
    assertEquals
      (september.intersection(tenancy).map(w => (w.start.value, w.end.value)), Some(("2026-09-01T12:00:00", "2026-10-01T00:00:00")))
    val august = window(civil("2026-08-01T00:00:00"), civil("2026-09-01T00:00:00"))
    assertEquals(august.intersection(tenancy), None)
    val october = window(civil("2026-10-01T00:00:00"), civil("2026-11-01T00:00:00"))
    assertEquals(october.intersection(tenancy), Some(october))
end IntervalSuite
