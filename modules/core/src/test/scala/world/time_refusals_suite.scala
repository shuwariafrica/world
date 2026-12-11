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

import munit.FunSuite

import boilerplate.ErrorTest
import boilerplate.TypedError

class TimeRefusalsSuite extends FunSuite:

  // One arm of each concept's refusal root, which a consumer lifts onto a typed channel.
  private val roots: Vector[(String, ErrorTest[?], Throwable)] = Vector
    (
      ("Date", summon[ErrorTest[Date.Error]], Date.Error.Day),
      ("Time", summon[ErrorTest[Time.Error]], Time.Error.Hour),
      ("DateTime", summon[ErrorTest[DateTime.Error]], DateTime.Error.Form),
      ("YearMonth", summon[ErrorTest[YearMonth.Error]], YearMonth.Error.Month),
      ("Days", summon[ErrorTest[Days.Error]], Days.Error.Range),
      ("Weeks", summon[ErrorTest[Weeks.Error]], Weeks.Error.Range),
      ("Months", summon[ErrorTest[Months.Error]], Months.Error.Range),
      ("Years", summon[ErrorTest[Years.Error]], Years.Error.Range),
      ("Instant", summon[ErrorTest[Instant.Error]], Instant.Error.Range),
      ("Moment", summon[ErrorTest[Moment.Error]], Moment.Error.Form),
      ("Offset", summon[ErrorTest[Offset.Error]], Offset.Error.Range),
      ("Stamp", summon[ErrorTest[Stamp.Error]], Stamp.Error.Nano),
      ("Interval", summon[ErrorTest[Interval.Error]], Interval.Error.Reversed),
      ("Window", summon[ErrorTest[Window.Error]], Window.Error.Empty),
      ("Month", summon[ErrorTest[Month.Error]], Month.Error.Unknown),
      ("Calendar", summon[ErrorTest[Calendar.Error]], Calendar.Error.Day),
      ("Zone", summon[ErrorTest[Zone.Error]], Zone.Error.Offsets(300)),
      ("Recurrence", summon[ErrorTest[Recurrence.Error]], Recurrence.Error.Every),
      ("Fiscal", summon[ErrorTest[Fiscal.Error]], Fiscal.Error.Weeks),
      ("OpeningHours", summon[ErrorTest[OpeningHours.Error]], OpeningHours.Error.Overlap(Weekday.Monday)),
      ("BusinessCalendar", summon[ErrorTest[BusinessCalendar.Error]], BusinessCalendar.Error.Uncovered(Date(2027, 1, 4))),
      ("Overflow", summon[ErrorTest[Overflow.Error]], Overflow.Error.Undecided(Date(2027, 1, 4)))
    )

  test("each refusal root catches its own arms and no other concept's"):
    roots.foreach { (name, catches, arm) =>
      assert(catches.test(arm), s"$name does not catch its own arm")
      roots.foreach { (other, _, foreign) =>
        if other != name then assert(!catches.test(foreign), s"$name catches $other's arm")
      }
    }

  test("every refusal is a typed error with no stack trace, its message the constraint it states"):
    roots.foreach { (name, _, arm) =>
      arm match
        case typed: TypedError =>
          assertEquals(typed.getStackTrace.toVector, Vector.empty, name)
          assert(typed.getMessage.nonEmpty, name)
        case other => fail(s"$name's arm is not a TypedError: ${other.getClass.getName}")
    }

  test("each door family catches its own members and not the root's others"):
    val families: Vector[(ErrorTest[?], Throwable, Throwable)] = Vector
      (
        (summon[ErrorTest[Date.Error.Components]], Date.Error.Day, Date.Error.Form),
        (summon[ErrorTest[Time.Error.Components]], Time.Error.Second, Time.Error.Form),
        (summon[ErrorTest[YearMonth.Error.Components]], YearMonth.Error.Year, YearMonth.Error.Form),
        (summon[ErrorTest[Zone.Error.Facts]], Zone.Error.Offsets(300), Zone.Error.Footer),
        (summon[ErrorTest[Zone.Error.File]], Zone.Error.Footer, Zone.Error.Offsets(300)),
        (summon[ErrorTest[Zone.Error.Facts]], Zone.Error.Order(1), Zone.Error.Unwritable(8836)),
        (summon[ErrorTest[Offset.Error.Text]], Offset.Error.Hour, Offset.Error.Range)
      )
    families.foreach { (catches, member, outsider) =>
      assert(catches.test(member), member.getMessage)
      assert(!catches.test(outsider), outsider.getMessage)
    }

  test("a door names exactly what it can refuse: a date from components, from text, by arithmetic"):
    assertEquals(typeCheckErrors("val e: Either[world.Date.Error.Components, world.Date] = world.Date.of(2026, 2, 30)"), Nil)
    assertEquals(typeCheckErrors("val e: Either[world.Date.Error.Year, world.Date] = world.Date(2026, 1, 1) + world.Days(1)"), Nil)
    assertEquals
      (typeCheckErrors
         ("val e: Either[world.Date.Error.Year | world.Date.Error.Day, world.Date] = world.Date.of(2026, world.Month.July, 1)"),
       Nil)
    assert
      (
        typeCheckErrors("val e: Either[world.Date.Error.Components, world.Date] = world.Date.parse(\"x\")")
          .exists(_.message.contains("Required: Either[world.Date.Error.Components, world.Date]")))

  test("a door that reads another concept's wire form declares that concept's refusal in its type"):
    assertEquals
      (typeCheckErrors
         ("val e: Either[world.DateTime.Error.Form | world.Date.Error | world.Time.Error, world.DateTime] = world.DateTime.parse(\"x\")"),
       Nil)
    assertEquals
      (typeCheckErrors("val e: Either[world.Interval.Error | world.Date.Error, world.Interval] = world.Interval.parse(\"x\")"), Nil)
    assertEquals(typeCheckErrors("val e: Either[world.Zone.Error.Footer, world.Zone.Tail] = world.Zone.Tail.parse(\"x\")"), Nil)
    assertEquals(typeCheckErrors("val e: Either[world.Zone.Error.File, world.Zone.Rules] = world.Zone.Rules.parse(\"x\")"), Nil)

  test("a curated resolution is from, a validated construction of, a total one apply"):
    assertEquals(typeCheckErrors("val r: Either[world.Month.Error.Unknown, world.Month] = world.Month.from(7)"), Nil)
    assertEquals(typeCheckErrors("val r: Either[world.Offset.Error.Range, world.Offset] = world.Offset.of(180)"), Nil)
    assertEquals(typeCheckErrors("val t: world.Trading = world.Trading(world.Time(4, 0))"), Nil)
    assertEquals(typeCheckErrors("val w: world.Window.Ongoing[world.Instant] = world.Window.Ongoing(world.Instant.seconds(0L))"), Nil)
    assert(typeCheckErrors("world.Month.March.number").exists(_.message.contains("number is not a member")))
end TimeRefusalsSuite
