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

import org.scalacheck.Arbitrary
import org.scalacheck.Gen

// Values as their own doors build them, so each is canonical for the codec laws. The calendar's
// edges, leap days and month ends are weighted in, since a writer's or a reader's defect lives
// there.
object timeGenerators:

  private def right[E, A](e: Either[E, A]): A = e.fold(error => sys.error(error.toString), identity)

  private val firstDay: Int = Date(1, 1, 1).days
  private val lastDay: Int = Date(9999, 12, 31).days

  val date: Gen[Date] = Gen.frequency
    (
      6 -> Gen.choose(firstDay, lastDay).map(d => right(Date.days(d.toLong))),
      2 -> Gen.choose(1, 9999).map(y => right(YearMonth.of(y, Month.February)).last),
      1 -> Gen.choose(1, 9999).flatMap(y => Gen.oneOf(Month.all).map(m => right(YearMonth.of(y, m)).last)),
      1 -> Gen.oneOf(Date(1, 1, 1), Date(9999, 12, 31), Date(1970, 1, 1), Date(1969, 12, 31), Date(2024, 2, 29))
    )

  // Every second of the day, and the end of the day the time of day admits.
  val time: Gen[Time] = Gen.frequency
    (
      20 -> Gen.choose(0, 86399).map(s => right(Time.of(s / 3600, s / 60 % 60, s % 60))),
      1 -> Gen.oneOf(Time.midnight, Time.endOfDay)
    )

  // A time strictly within the day, which a date-time never normalises.
  private val second: Gen[Time] = Gen.choose(0, 86399).map(s => right(Time.of(s / 3600, s / 60 % 60, s % 60)))

  val dateTime: Gen[DateTime] = for d <- date; t <- time yield DateTime(d, t)

  val yearMonth: Gen[YearMonth] = for y <- Gen.choose(1, 9999); m <- Gen.oneOf(Month.all) yield right(YearMonth.of(y, m))

  val offset: Gen[Offset] = Gen.frequency
    (
      4 -> Gen.choose(-1439, 1439).map(m => right(Offset.of(m))),
      1 -> Gen.oneOf(-720, -570, -210, 0, 180, 330, 345, 525, 765, 840).map(m => right(Offset.of(m)))
    )

  // Nanoseconds at every width a fraction is written in, trailing zeros included.
  val nano: Gen[Int] = Gen.frequency
    (
      2 -> Gen.const(0),
      4 -> Gen.choose(0, 999999999),
      3 -> Gen.choose(0, 8).flatMap(width => Gen.choose(1, 9).map(d => d * Math.pow(10, width.toDouble).toInt))
    )

  val moment: Gen[Moment] =
    for
      s <- Gen.frequency
             (
               4 -> Gen.choose(Long.MinValue, Long.MaxValue),
               4 -> Gen.choose(-62135596800L, 253402300799L),
               1 -> Gen.oneOf(Long.MinValue, Long.MaxValue, -1L, 0L, 1L)
             )
      n <- nano
    yield right(Moment.of(s, n))

  // A stamp at every offset form and fraction, and RFC 3339's unknown-offset `-00:00` among them.
  val stamp: Gen[Stamp] =
    for
      d <- date
      t <- second
      n <- nano
      o <- offset
      unstated <- Gen.frequency(5 -> false, 1 -> true)
    yield
      val stated = right(Stamp.of(DateTime(d, t), n, o))
      if unstated then right(Stamp.parse(right(Stamp.of(DateTime(d, t), n, Offset.utc)).value.dropRight(1) + "-00:00")) else stated

  val interval: Gen[Interval] =
    for
      start <- date
      length <- Gen.frequency(3 -> Gen.choose(0, 400), 1 -> Gen.const(0), 1 -> Gen.choose(0, 3660000))
    yield right(Interval.of(start, (start + Days(length)).getOrElse(Date(9999, 12, 31))))

  private val switch: Gen[Zone.Tail.Switch] =
    for
      m <- Gen.oneOf(Month.all)
      w <- Gen.oneOf(Zone.Tail.Switch.Occurrence.values.toSeq)
      d <- Gen.oneOf(Weekday.values.toSeq)
      s <- Gen.frequency(2 -> Gen.const(7200), 3 -> Gen.choose(-604799, 604799), 2 -> Gen.choose(0, 86400))
    yield right(Zone.Tail.Switch.of(m, w, d, s))

  // Tails with and without a saving, at every offset RFC 3339 writes: what a TZif footer or a
  // POSIX TZ variable carries.
  val tail: Gen[Zone.Tail] =
    for
      standard <- offset
      saving <- Gen.option(for o <- offset; a <- switch; b <- switch yield Zone.Tail.Saving(o, a, b))
    yield Zone.Tail(standard, saving)

  // Rules a consumer writes from facts: offsets in seconds as TZif admits them (a local mean
  // time's among them), changes in order, and a standing rule that continues the last change.
  val rules: Gen[Zone.Rules] =
    for
      initial <- Gen.choose(-89999, 93599)
      count <- Gen.choose(0, 12)
      instants <- Gen.listOfN(count, Gen.choose(-4000000000L, 8000000000L)).map(_.distinct.sorted.toVector)
      offsets <- Gen.listOfN
                   (instants.size, Gen.frequency(3 -> Gen.choose(-50400, 50400).map(_ / 900 * 900), 1 -> Gen.choose(-89999, 93599)))
      saving <- Gen.option(for o <- offset; a <- switch; b <- switch yield Zone.Tail.Saving(o, a, b))
      standard <- offset
    yield
      val changes = instants.zip(offsets).map((at, o) => (Instant.seconds(at), o))
      val last = changes.lastOption.fold(initial)(_._2)
      val tail = saving match
        case Some(s)                => Some(Zone.Tail(standard, Some(s)))
        case None if last % 60 == 0 => Offset.of(last / 60).toOption.map(Zone.Tail(_))
        case None                   => None
      right(Zone.Rules.of(initial, changes, tail))

  given arbitraryDate: Arbitrary[Date] = Arbitrary(date)
  given arbitraryTime: Arbitrary[Time] = Arbitrary(time)
  given arbitraryDateTime: Arbitrary[DateTime] = Arbitrary(dateTime)
  given arbitraryYearMonth: Arbitrary[YearMonth] = Arbitrary(yearMonth)
  given arbitraryOffset: Arbitrary[Offset] = Arbitrary(offset)
  given arbitraryMoment: Arbitrary[Moment] = Arbitrary(moment)
  given arbitraryStamp: Arbitrary[Stamp] = Arbitrary(stamp)
  given arbitraryInterval: Arbitrary[Interval] = Arbitrary(interval)
  given arbitraryTail: Arbitrary[Zone.Tail] = Arbitrary(tail)
  given arbitraryRules: Arbitrary[Zone.Rules] = Arbitrary(Gen.frequency(1 -> Gen.oneOf(timeFixtures.zones.all.map(_.rules)), 3 -> rules))
end timeGenerators
