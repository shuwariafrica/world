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

/** A calendar: a labelling of the same civil days every calendar labels - never a
  * different timeline. [[Date]] is the neutral epoch day; a calendar reads labels off
  * it (`at`, total) and admits labelled components onto it (`of`, validated), so
  * conversion between calendars is composition through the day itself and arithmetic
  * stays on [[Date]], bare and calendar-free. The concept is open: world ships arithmetic
  * calendars as instances (the Gregorian interchange labelling itself among them), and a
  * consumer's calendar, a tabular one backed by its own data included, is one more instance -
  * a fixed-offset labelling is a one-line [[Calendar.Era]].
  * Entry is through the named calendar (`Buddhist.of(2569, 1, 1)`), which is what
  * keeps a Buddhist-era year out of a Gregorian constructor: the discrimination is
  * the object, because the components themselves are bare numbers on every real
  * capture path. Instances via [[Calendar$ Calendar]].
  */
abstract class Calendar(val name: String):
  /** The day the labelled components denote, or the components' own typed refusal. */
  def of(year: Int, month: Int, day: Int): Either[Calendar.Error, Date]

  /** This calendar's labels for the day; total - every calendar labels every day. */
  def at(d: Date): Calendar.Parts

  /** How many months the labelled year carries - a picker's month axis (thirteen in the
    * Alexandrian family).
    */
  def months(year: Int): Int

  /** How many days the labelled month carries, or `None` for a month the year lacks -
    * a picker's day axis, without probing `of` day by day.
    */
  def days(year: Int, month: Int): Option[Int]
end Calendar

/** The labelled-component vocabulary, the failure, and the shipped instances. */
object Calendar:
  /** One calendar's reading of a day: year, month ordinal (1-13 where the calendar
    * has thirteen), and day of month - the calendar's own semantics throughout.
    */
  final case class Parts(year: Int, month: Int, day: Int) derives CanEqual

  /** Why labelled components denote no day: the contract's one refusal set, which every
    * calendar - a shipped one or a consumer's - answers with, so a capture form marks the
    * same three fields whatever calendar its user writes in.
    */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals, one per labelled component. */
  object Error:
    /** The labelled year lies outside what the calendar, or the interchange range its days
      * reach, admits.
      */
    case object Year extends Error("year outside the calendar's range")
    type Year = Year.type

    /** The labelled year carries no such month. */
    case object Month extends Error("no such month in the year")
    type Month = Month.type

    /** The labelled month carries no such day. */
    case object Day extends Error("no such day in the month")
    type Day = Day.type
  end Error

  /** A pure year-relabelling of the Gregorian months (the Thai Buddhist and Minguo
    * shape): civil year = labelled year + `epoch`. Open - a consumer's own offset
    * labelling is one line.
    */
  open class Era(label: String, val epoch: Int) extends Calendar(label):
    final def of(year: Int, month: Int, day: Int): Either[Error, Date] =
      Date.of(year + epoch, month, day).left.map {
        case Date.Error.Year  => Error.Year
        case Date.Error.Month => Error.Month
        case Date.Error.Day   => Error.Day
      }
    final def at(d: Date): Parts = Parts(d.year - epoch, d.month.value, d.day)
    final def months(year: Int): Int = 12
    final def days(year: Int, month: Int): Option[Int] =
      Option.when(month >= 1 && month <= 12)(Date.length(year + epoch, month))

  /** The Gregorian labelling as a calendar instance: the privileged interchange
    * labelling ([[Date]]'s own accessors and wire form), uniform under this contract.
    */
  object Gregorian extends Era("Gregorian", 0)

  /** The Thai solar Buddhist labelling: BE = CE + 543, Gregorian months (the Calendar Years
    * Act, 2483 BE).
    */
  object Buddhist extends Era("Buddhist", -543)

  /** The Minguo labelling: ROC = CE - 1911, Gregorian months; non-positive years are
    * the pre-1912 era read in extended form.
    */
  object ROC extends Era("ROC", 1911)

  // The Julian-quadrennial family (Coptic and Ethiopic): 12 months of 30 days and a
  // short 13th of 5 days - 6 in leap years, which are (year + 1) % 4 == 0 - over
  // fixed epochs. Constants and formulas are ICU4X's calendrical_calculations,
  // re-based from Rata Die to the epoch day (RD = epoch day + 719,163; Coptic epoch
  // RD 103,605; the Ethiopic epoch sits 100,809 days earlier, RD 2,796).
  private object alexandrian:
    def leap(year: Int): Boolean = Math.floorMod(year + 1, 4) == 0

    def monthLength(year: Int, month: Int): Int =
      if month != 13 then 30 else if leap(year) then 6 else 5

    def fixed(epoch: Long, year: Int, month: Int, day: Int): Long =
      epoch - 1 + 365L * (year - 1) + Math.floorDiv(year, 4) + 30L * (month - 1) + day

    def parts(epoch: Long, ed: Long): Parts =
      val year = Math.floorDiv(4 * (ed - epoch) + 1463, 1461).toInt
      val month = (Math.floorDiv(ed - fixed(epoch, year, 1, 1), 30) + 1).toInt
      val day = (ed + 1 - fixed(epoch, year, month, 1)).toInt
      Parts(year, month, day)

    def calendar(cname: String, epoch: Long): Calendar = new Calendar(cname):
      def of(year: Int, month: Int, day: Int): Either[Error, Date] =
        if month < 1 || month > 13 then Left(Error.Month)
        else if day < 1 || day > monthLength(year, month) then Left(Error.Day)
        else Date.days(fixed(epoch, year, month, day)).left.map(_ => Error.Year)
      def at(d: Date): Parts = parts(epoch, d.days)
      def months(year: Int): Int = 13
      def days(year: Int, month: Int): Option[Int] =
        Option.when(month >= 1 && month <= 13)(monthLength(year, month))
  end alexandrian

  /** The Coptic labelling (Anno Martyrum). */
  val Coptic: Calendar = alexandrian.calendar("Coptic", 103605L - 719163L)

  /** The Ethiopic labelling (Amete Mihret); the same arithmetic as [[Coptic]] with
    * the epoch 100,809 days earlier, so `Ethiopic year - 276 = Coptic year` on any
    * one day.
    */
  val Ethiopic: Calendar = alexandrian.calendar("Ethiopic", 2796L - 719163L)
end Calendar
