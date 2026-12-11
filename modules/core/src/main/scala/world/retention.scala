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

/** The statutory rule families a deployment declares and its systems consult - what a
  * statute requires kept (retention), where it requires records to sit (residency), how long
  * a data subject's request may take to answer (response), and what a breach notice owes
  * (breach) - with the citation, time-limit and answer vocabulary they share. Every rule is
  * filed under the [[Jurisdiction]] whose law it states, never a territory: Zanzibar keeps tax
  * records seven years "in no case moved out of Zanzibar" beside the mainland's five within
  * the Union, under one ISO code. The concepts are world's; the rows are never library data -
  * statutory tables change by legislation on no schedule - so a deployment supplies its own.
  * Every family resolves under the one effective-dating law of [[Effective]] and answers a
  * [[Statutory.Ruling]], which keeps "the law provides none" apart from "nothing is known"; a
  * time limit is a [[Counting.Limit]], counted under the jurisdiction's [[Counting]].
  */
object Statutory:

  /** The instrument a statutory rule cites: the Act or regulation, and the provision within
    * it - the citation every rule carries.
    */
  final case class Statute(instrument: String, provision: String) derives CanEqual

  /** What a resolution over the consumer's rows answers for its key on a day - a statutory
    * table's rule, the jurisdictions holding a matter at a place, the schemes registered there.
    * A consumer acts differently on each: an erasure job may erase where the law keeps nothing,
    * and must keep where nothing is known.
    */
  enum Ruling[+R] derives CanEqual:
    /** A row in force states the answer. */
    case Stated(value: R)

    /** The instrument was read and provides no such rule: a verified negative, citing what
      * was read. A repeal is one, from the day the rule ends.
      */
    case Silent(statute: Statute)

    /** No row is in force for the key on the day: nothing is known, so neither of the other
      * answers may be assumed.
      */
    case Unread
  end Ruling

  object Retention:
    /** The day a retention period runs from, as the instrument states it; `V` is the consumer's
      * vocabulary of the dated events its records carry.
      */
    enum Start[+V] derives CanEqual:
      /** The record's making: "for three years from the date on which they are made"
        * (Companies Act 2006 s.388(4)(a)).
        */
      case Made

      /** The end of the calendar year the record was made in: "six years after the end of the
        * calendar year in which the records are created" (Kenya, Tourism Fund Regulations 2015
        * r.18(2)(b)).
        */
      case YearEnd

      /** A dated event the record carries: the end of the reporting period, the last entry, the
        * employment's termination.
        */
      case After(event: V)

      /** The instrument states the period and no start: the duty cannot be shown to have run,
        * so a consumer keeps the record.
        */
      case Unstated
    end Start

    extension [V](s: Start[V])
      /** The day the period runs from, for a record made on `made` whose dated events are
        * `dated`; `None` where the start is unstated or its event is not yet dated, so the
        * period has not begun to run.
        */
      def day(made: Date, dated: V => Option[Date]): Option[Date] = s match
        case Start.Made         => Some(made)
        case Start.YearEnd      => Some(Date.fromCivil(made.year, 12, 31))
        case Start.After(event) => dated(event)
        case Start.Unstated     => None

    /** A retention period: so many months from the start its instrument states, counted as its
      * words count them - from and including the start's day ("from and including the date on
      * which they were created", Kenya's Companies Act 2015 s.630(2)) or from it ("from the date on
      * which they are made", Companies Act 2006 s.388(4)(a)) - under the month reckoning that
      * decides its last day.
      */
    final case class Period[+V](months: Months, from: Start[V], counted: Counting.Start, reckoning: Counting.Reckoning) derives CanEqual

    extension [V](p: Period[V])
      /** The first day the record may go: the day after the period's last day. `None` while the
        * period has not begun to run; the calendar's refusal at its ceiling.
        */
      def lapses(made: Date, dated: V => Option[Date]): Either[Date.Error.Year, Option[Date]] =
        p.from.day(made, dated) match
          case None        => Right(None)
          case Some(start) => Counting.last(start, p.months, p.counted, p.reckoning).flatMap(_ + Days(1)).map(Some(_))

    /** How long a record is kept: for a period, until a dated event of the record, or the later
      * of both.
      */
    enum Term[+V] derives CanEqual:
      case Fixed(period: Period[V])
      case Until(event: V)
      case Later(period: Period[V], event: V)

    extension [V](t: Term[V])
      /** The first day the record may go: after the period, after the event's day, or after the
        * later of both. `None` while what the term waits on has not run or is not yet dated, so
        * the record is kept.
        */
      def lapses(made: Date, dated: V => Option[Date]): Either[Date.Error.Year, Option[Date]] = t match
        case Term.Fixed(p)    => p.lapses(made, dated)
        case Term.Until(e)    => after(e, dated)
        case Term.Later(p, e) =>
          for
            a <- p.lapses(made, dated)
            b <- after(e, dated)
          yield a.zip(b).map((x, y) => Ordering[Date].max(x, y))
    end extension

    // The day after the event's date, where it is dated.
    private def after[V](event: V, dated: V => Option[Date]): Either[Date.Error.Year, Option[Date]] =
      dated(event).fold(Right(None))(d => (d + Days(1)).map(Some(_)))

    /** A row of a retention table: the rule a statute states for a record class, or the
      * instrument read and found to require nothing for it. `entity` is set only where the
      * statute distinguishes a kind; a row without one serves every kind.
      */
    sealed trait Row[R, E, +V]:
      def jurisdiction: Jurisdiction
      def record: R
      def entity: Option[E]
      def effective: Effective

    final case class Rule[R, E, +V]
      (jurisdiction: Jurisdiction, record: R, entity: Option[E], term: Term[V], statute: Statute, effective: Effective)
        extends Row[R, E, V] derives CanEqual

    final case class Silent[R, E](jurisdiction: Jurisdiction, record: R, entity: Option[E], statute: Statute, effective: Effective)
        extends Row[R, E, Nothing] derives CanEqual

    final case class Table[R, E, V](rows: Vector[Row[R, E, V]])

    extension [R, E, V](t: Table[R, E, V])
      /** What the law requires kept of the record class under the jurisdiction on the day:
        * the entity-kinded row where one applies, else the general one; among those the row
        * [[Effective]] selects.
        */
      def rule(j: Jurisdiction, record: R, entity: E, at: Date)(using CanEqual[R, R], CanEqual[E, E]): Ruling[Rule[R, E, V]] =
        val applicable = t.rows.filter
          (x => x.jurisdiction == j && x.record == record && x.effective.covers(at) && x.entity.forall(_ == entity))
        val specific = applicable.filter(_.entity.isDefined)
        Effective.latest(if specific.nonEmpty then specific else applicable, _.effective, at) match
          case Some(r: Rule[R, E, V]) => Ruling.Stated(r)
          case Some(s: Silent[R, E])  => Ruling.Silent(s.statute)
          case None                   => Ruling.Unread
    end extension
  end Retention

  /** Where a statute requires records to sit: within the jurisdiction's own scope alone, or
    * anywhere provided a copy that serves a demand is kept there. The place is the
    * jurisdiction's own scope - the competence rows say where that is.
    */
  object Residency:
    enum Mode derives CanEqual:
      case Exclusive, ServingCopy

    /** A row of a residency table, bound to the record class the statute names or, with none,
      * to every record: the place a statute requires, or the instrument read and found to bind
      * the records to none. A statute naming several classes is a row for each.
      */
    sealed trait Row[R]:
      def jurisdiction: Jurisdiction
      def record: Option[R]
      def effective: Effective

    final case class Rule[R](jurisdiction: Jurisdiction, record: Option[R], mode: Mode, statute: Statute, effective: Effective)
        extends Row[R] derives CanEqual

    final case class Silent[R](jurisdiction: Jurisdiction, record: Option[R], statute: Statute, effective: Effective) extends Row[R]
        derives CanEqual

    final case class Table[R](rows: Vector[Row[R]])

    extension [R](t: Table[R])
      /** Where the law requires the record class kept under the jurisdiction on the day: the
        * class-bound row where one applies, else the general one; among those the row
        * [[Effective]] selects.
        */
      def rule(j: Jurisdiction, record: R, at: Date)(using CanEqual[R, R]): Ruling[Rule[R]] =
        val applicable = t.rows.filter(x => x.jurisdiction == j && x.effective.covers(at) && x.record.forall(_ == record))
        val specific = applicable.filter(_.record.isDefined)
        Effective.latest(if specific.nonEmpty then specific else applicable, _.effective, at) match
          case Some(r: Rule[R])   => Ruling.Stated(r)
          case Some(s: Silent[R]) => Ruling.Silent(s.statute)
          case None               => Ruling.Unread
    end extension
  end Residency

  /** What a statute allows a controller to answer a data subject's request in - the table
    * the request ledger clocks against, per jurisdiction and request kind.
    */
  object Response:
    /** The data subject's request a response answers. */
    enum Request derives CanEqual:
      case Access, Portability, Erasure, Rectification, Restriction, Objection

    /** A condition a controller may raise before the clock starts. */
    enum Condition derives CanEqual:
      case Identity, Fee

    /** How the period may be extended: by a fixed further limit, or by a period determined
      * case by case with the authority.
      */
    enum Extension derives CanEqual:
      case Fixed(by: Counting.Limit)
      case Determined

    /** A row of a response table: the rule for a request kind, or the instrument read and
      * found to set none for it.
      */
    sealed trait Row:
      def jurisdiction: Jurisdiction
      def request: Request
      def effective: Effective

    /** `waits` says the clock starts only once every condition is met; `pausable` says a
      * request for further information stops a running clock; `refusal` is the separate
      * limit for a refusal notice where a statute sets one.
      */
    final case class Rule
      (jurisdiction: Jurisdiction,
       request: Request,
       initial: Counting.Limit,
       conditions: Set[Condition],
       waits: Boolean,
       pausable: Boolean,
       extension: Option[Extension],
       refusal: Option[Counting.Limit],
       statute: Statute,
       effective: Effective)
        extends Row derives CanEqual

    final case class Silent(jurisdiction: Jurisdiction, request: Request, statute: Statute, effective: Effective) extends Row
        derives CanEqual

    final case class Table(rows: Vector[Row]) derives CanEqual

    extension (t: Table)
      /** The answer for the request kind under the jurisdiction on the day. */
      def rule(j: Jurisdiction, request: Request, at: Date): Ruling[Rule] =
        Effective.latest(t.rows.filter(x => x.jurisdiction == j && x.request == request), _.effective, at) match
          case Some(r: Rule)   => Ruling.Stated(r)
          case Some(s: Silent) => Ruling.Silent(s.statute)
          case None            => Ruling.Unread
  end Response

  /** What a statute requires of a personal-data breach notice: the processor's notice to each
    * controller, the controller's to the authority and to the data subjects, and the risk at which
    * the authority notice and the subject communication are owed.
    */
  object Breach:
    enum Risk derives CanEqual:
      case Unlikely, Likely, High

    /** What a party owes the one it tells: notice against the statute's standard of time - "without
      * undue delay" (GDPR art. 33(2), 34(1)), "without delay" (Kenya's Data Protection Act 2019
      * s.43(1)(a)), "within a reasonably practical period" (s.43(1)(b)) - within a ceiling where
      * the statute sets one, so a notice inside the ceiling can still be late; or none, the statute
      * putting no such duty on that party.
      */
    enum Notice derives CanEqual:
      case Owed(within: Option[Ceiling])
      case NotRequired

    /** A notice's ceiling and what a notice after it owes: "not later than 72 hours" with "reasons
      * for the delay" after it (GDPR art. 33(1); Kenya s.43(1)(a) with s.43(2)), or forty-eight hours
      * "where reasonably practicable" with nothing stated after it (Kenya s.43(3)).
      */
    final case class Ceiling(limit: Counting.Limit, late: Late) derives CanEqual

    /** What a notice after its ceiling owes: the reasons for its delay, or nothing the statute states. */
    enum Late derives CanEqual:
      case Reasons, Unstated

    /** A row of a breach table: the notice a statute requires, or the instrument read and
      * found to require none.
      */
    sealed trait Row:
      def jurisdiction: Jurisdiction
      def effective: Effective

    final case class Rule
      (jurisdiction: Jurisdiction,
       processor: Notice,
       authority: Notice,
       authorityAt: Risk,
       subject: Notice,
       subjectAt: Risk,
       statute: Statute,
       effective: Effective)
        extends Row derives CanEqual

    final case class Silent(jurisdiction: Jurisdiction, statute: Statute, effective: Effective) extends Row derives CanEqual

    final case class Table(rows: Vector[Row]) derives CanEqual

    extension (t: Table)
      /** The answer under the jurisdiction on the day. */
      def rule(j: Jurisdiction, at: Date): Ruling[Rule] =
        Effective.latest(t.rows.filter(_.jurisdiction == j), _.effective, at) match
          case Some(r: Rule)   => Ruling.Stated(r)
          case Some(s: Silent) => Ruling.Silent(s.statute)
          case None            => Ruling.Unread
  end Breach

  /** The categories of personal data a statute protects further, by jurisdiction: GDPR art. 9(1)'s
    * "special categories", the "sensitive personal data" of Kenya's Data Protection Act 2019 s.2,
    * POPIA's "special personal information" (s.26). The lists differ - Kenya's names property
    * details, marital status and family details, which GDPR's does not, and GDPR's names political
    * opinions and trade union membership, which Kenya's does not - so whether a value is protected
    * further is the statute's answer, never the value's own. The rows are the consumer's.
    */
  object Sensitive:
    /** A row of a table: the categories a statute protects further, or the instrument read and
      * found to protect none.
      */
    sealed trait Row:
      def jurisdiction: Jurisdiction
      def effective: Effective

    final case class Rule(jurisdiction: Jurisdiction, categories: Set[Classification.Category], statute: Statute, effective: Effective)
        extends Row derives CanEqual

    final case class Silent(jurisdiction: Jurisdiction, statute: Statute, effective: Effective) extends Row derives CanEqual

    final case class Table(rows: Vector[Row]) derives CanEqual

    extension (t: Table)
      /** The answer under the jurisdiction on the day: a rule naming no category is the statute
        * found to protect none, so it answers as the silence that states it.
        */
      def rule(j: Jurisdiction, at: Date): Ruling[Rule] =
        Effective.latest(t.rows.filter(_.jurisdiction == j), _.effective, at) match
          case Some(r: Rule) if r.categories.isEmpty => Ruling.Silent(r.statute)
          case Some(r: Rule)                         => Ruling.Stated(r)
          case Some(s: Silent)                       => Ruling.Silent(s.statute)
          case None                                  => Ruling.Unread

    extension (r: Rule)
      /** The categories of the classification the rule protects further; empty where the value
        * reveals none of them.
        */
      def protects(c: Classification): Set[Classification.Category] = c match
        case Classification.Personal(categories) => categories.intersect(r.categories)
        case Classification.None                 => scala.collection.immutable.ListSet.empty
  end Sensitive
end Statutory
