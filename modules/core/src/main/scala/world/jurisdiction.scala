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

import scala.annotation.targetName

import boilerplate.TypedError

/** The days a row is in force: from `from`, until `until` where the row has ended - the
  * one law for every dated row (a competence, a placement, a statutory rule): the row in
  * force on a day is the latest `from` among those covering it, a same-day tie going to
  * the later-declared row, so an amendment supersedes what it amends. Instances via
  * [[Effective$ Effective]].
  */
final case class Effective private (from: Date, until: Option[Date]) derives CanEqual

object Effective:
  extension (e: Effective)
    /** Whether the span is in force on `day`: from its first day, up to the day before its end. */
    @targetName("coversOn")
    def covers(day: Date): Boolean = e.from.days <= day.days && e.until.forall(u => day.days < u.days)

  def covers(e: Effective, day: Date): Boolean = e.covers(day)

  /** Why a span of days makes no row. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The span ends on or before the day it begins, so a row would be in force on no day. */
    case object Empty extends Error("a span that ends on or before the day it begins")
    type Empty = Empty.type

  /** In force from the day on, with no end. */
  def apply(from: Date): Effective = new Effective(from, None)

  /** A span between two date literals, from `from` to the day before `until`, checked while
    * compiling: one ending on or before it begins is a compile error, and dates known only at
    * run time go to [[of]].
    */
  inline def apply(inline from: Date, inline until: Date): Effective = ${ placemacros.span('from, 'until) }

  /** In force from `from` to the day before `until`. */
  def of(from: Date, until: Date): Either[Error.Empty, Effective] =
    if from.days < until.days then Right(new Effective(from, Some(until))) else Left(Error.Empty)

  // The literal's emitted call (binary-public for it).
  @scala.annotation.publicInBinary
  private[world] def make(from: Date, until: Option[Date]): Effective = new Effective(from, until)

  /** The row governing `day`: in force on it, the latest `from`, a same-day tie resolving
    * to the later-declared row.
    */
  def latest[R](rows: Vector[R], effective: R => Effective, day: Date): Option[R] =
    // One pass and no intermediate collection: every resolution runs it. A later row whose day
    // is not earlier takes the place, so a same-day tie goes to the later-declared row.
    rows.foldLeft(Option.empty[R]) { (best, r) =>
      val e = effective(r)
      if e.covers(day) && best.forall(b => effective(b).from.days <= e.from.days) then Some(r) else best
    }
end Effective

/** An authority's competence over a matter - the key every statutory rule and every
  * scheme register is filed under. Never a territory: within ISO `TZ`, VAT is two
  * jurisdictions (TRA's over the mainland, ZRA's over Zanzibar under its own Act) and
  * income tax is one (TRA's over both parts). Where the competence runs, and from when,
  * is [[Competence]] data.
  */
final case class Jurisdiction(authority: Authority, matter: Matter) derives CanEqual

/** A hierarchy of places one authority keeps for one purpose - electoral, administrative,
  * cadastral, statistical, the ISO 3166 subdivisions - with its own levels and its own codes.
  * A territory keeps several at once and they do not nest into each other; where one lies
  * within another, a [[Containment]] says so. Each level is a series of codes the authority
  * issues: the IEBC numbers its counties `001` to `047` and its constituencies `001` to `290`,
  * so a code names a place only at its level.
  *
  * Declared as an object, its levels written inline so the compiler reads them, screens them
  * and checks every place literal against them:
  *
  * {{{
  * object Electoral extends Hierarchy(IEBC, "electoral"):
  *   protected inline def levels: Vector[Hierarchy.Level] = Vector(...)
  *   protected val active: Hierarchy.Levels = Hierarchy.Levels(levels)
  *
  * val mombasa: Place = Electoral("county", "001")
  * }}}
  *
  * A hierarchy read from rows is [[Hierarchy.of]], and its places are read by [[Place.parse]]. A
  * hierarchy is an entity, as an authority is: two values are the same hierarchy only when they
  * are the same value.
  */
abstract class Hierarchy(val authority: Authority, val purpose: String) derives CanEqual:
  /** The levels, outermost first, inline so a place literal reads them while compiling. */
  protected inline def levels: Vector[Hierarchy.Level]

  /** The levels as screened: [[Hierarchy.Levels]] over `levels`. */
  protected def active: Hierarchy.Levels

  /** A place literal: the code read at the level by the level's form while compiling and
    * emitted canonical. A level the hierarchy does not have, or a code its form refuses, is a
    * compile error; codes read from data, and the places of a hierarchy read from rows, go to
    * [[Place.parse]].
    */
  inline def apply(inline level: String, inline code: String): Place =
    ${ placemacros.place('this, 'level, 'code, 'levels) }

  final private[world] def outline: Vector[Hierarchy.Level] = active.values
end Hierarchy

object Hierarchy:
  /** Why levels make no hierarchy. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals: each level's by its index, outermost `0`. */
  object Error:
    /** No level. */
    case object Empty extends Error("a hierarchy with no levels")
    type Empty = Empty.type

    /** The level's name is empty, or begins or ends with white space, a control or a character that shows as nothing. */
    final case class Name(level: Int)
        extends Error("a level name empty or padded with white space, a control or a character that shows as nothing")

    /** The level's name is an earlier level's. */
    final case class Repeated(level: Int) extends Error("a level name an earlier level uses")

    /** The level's form can accept nothing; `refusal` is what [[Scheme.of]] would say of it. */
    final case class Form(level: Int, refusal: Scheme.Error.Rules) extends Error("a level whose form accepts nothing")

    /** The purpose is empty, or begins or ends with white space, a control or a character that shows as nothing. */
    case object Purpose extends Error("a purpose empty or padded with white space, a control or a character that shows as nothing")
    type Purpose = Purpose.type
  end Error

  /** One series of codes a hierarchy issues, outermost first, and the form its codes take: the
    * normalisation and mask of [[Scheme.Rules]], which one engine reads for identifiers and
    * places alike.
    */
  final case class Level(name: String, form: Scheme.Rules) derives CanEqual

  object Level:
    /** A level whose authority publishes no form: any code of printable characters - no white
      * space, control or format character, surrogate or noncharacter - kept as written.
      */
    def apply(name: String): Level = Level(name, open)

    // The Basic Multilingual Plane less White_Space, Cc, Cf, the surrogates and the noncharacters
    // (Unicode 18.0.0's PropList and DerivedGeneralCategory), as ranges; a code outside the plane
    // takes a declared form.
    private[world] val printable: String =
      "!-~\u00A1-\u00AC\u00AE-\u05FF\u0606-\u061B\u061D-\u06DC\u06DE-\u070E\u0710-\u088F\u0892-\u08E1\u08E3-\u167F" +
        "\u1681-\u180D\u180F-\u1FFF\u2010-\u2027\u2030-\u205E\u2065\u2070-\u2FFF\u3001-\uD7FF\uE000-\uFDCF\uFDF0-\uFEFE" +
        "\uFF00-\uFFF8\uFFFC-\uFFFD"

    private[world] val open = Scheme.Rules
      (Scheme.Normalisation("", Scheme.Fold.Preserve), Vector(Scheme.Segment.Run(printable, 1, Int.MaxValue)), Scheme.Check.None)
  end Level

  /** A hierarchy's levels as screened. A declared hierarchy builds them while compiling, from
    * levels written in source; a hierarchy read from rows, by [[Hierarchy.of]].
    */
  opaque type Levels = Vector[Level]

  object Levels:
    /** The levels written in source, screened while compiling: no level, an empty, padded or
      * repeated name, or a form that accepts nothing is a compile error naming the level.
      */
    inline def apply(inline levels: Vector[Level]): Levels = ${ placemacros.levels('levels) }

    // The screened levels' emitted call, and the library's own declarations (binary-public for
    // the macro).
    @scala.annotation.publicInBinary
    private[world] def make(levels: Vector[Level]): Levels = levels

  extension (l: Levels) private[world] def values: Vector[Level] = l

  // What a hierarchy's levels must hold, from source or from rows: the first fault, by level.
  private[world] def screen(levels: Vector[Level]): Option[Error] =
    if levels.isEmpty then Some(Error.Empty)
    else
      Iterator
        .range(0, levels.length)
        .flatMap { i =>
          val l = levels(i)
          if spaces.padded(l.name) then Some(Error.Name(i))
          else if levels.take(i).exists(_.name == l.name) then Some(Error.Repeated(i))
          else Scheme.screen(l.form).map(Error.Form(i, _))
        }
        .nextOption()

  /** The hierarchy one authority keeps for one purpose, read from rows, its levels outermost
    * first.
    */
  def of(authority: Authority, purpose: String, levels: Level*): Either[Error, Hierarchy] =
    if spaces.padded(purpose) then Left(Error.Purpose)
    else screen(levels.toVector).toLeft(new Read(authority, purpose, levels.toVector))

  // A hierarchy read from rows: its levels are data, so the compiler refuses its literal. `data` is
  // public so the inline `levels` needs no accessor.
  final private class Read(keeper: Authority, kept: String, val data: Vector[Level]) extends Hierarchy(keeper, kept):
    protected inline def levels: Vector[Level] = data
    protected val active: Levels = data
end Hierarchy

/** The ISO 3166 Maintenance Agency, and the hierarchy of its codes, ISO 3166's own "Codes for the
  * representation of names of countries and their subdivisions".
  */
object ISO3166 extends Authority("ISO 3166 Maintenance Agency"):
  /** Territories at the top level by their ISO 3166-1 alpha-2 codes, and the principal
    * subdivisions beneath them by their ISO 3166-2 codes - "the alpha-2 code for the country,
    * followed by up to three characters" (`KE-30`, `TZ-15`, `GB-ENG`). A subdivision lies within
    * the territory its code begins with, a fact of the code, so it reaches that territory with no
    * row; a consumer's placement may put it under another of that territory's. world ships the
    * level and its form, and no subdivision rows: a consumer's rows supply them.
    */
  object Codes extends Hierarchy(ISO3166, "ISO 3166"):
    protected inline def levels: Vector[Hierarchy.Level] = Vector
      (
        Hierarchy.Level
          ("territory",
           Scheme.Rules(Scheme.Normalisation("", Scheme.Fold.Upper), Vector(Scheme.Segment.Run("A-Z", 2, 2)), Scheme.Check.None)),
        Hierarchy.Level
          (
            "subdivision",
            Scheme.Rules
              (
                Scheme.Normalisation("", Scheme.Fold.Upper),
                Vector(Scheme.Segment.Run("A-Z", 2, 2), Scheme.Segment.Text("-"), Scheme.Segment.Run("0-9A-Z", 1, 3)),
                Scheme.Check.None
              )
          )
      )
    // The library's own levels, in this file, where the screening macro cannot expand; the place
    // literal screens them again wherever it expands.
    protected val active: Hierarchy.Levels = Hierarchy.Levels.make(levels)
  end Codes
end ISO3166

/** A place: one area of one hierarchy, by the code its authority issues at one of its levels.
  * The same code at another level, or in another hierarchy, is another place. Instances via a
  * declared hierarchy's literal (`Electoral("county", "001")`) or [[Place$ Place]].
  */
final case class Place private (hierarchy: Hierarchy, level: String, code: String) derives CanEqual

object Place:
  /** Why a code names no place. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The hierarchy has no level of that name. */
    case object Level extends Error("a level the hierarchy does not have")
    type Level = Level.type

  /** Reads a code at one level of a hierarchy, normalised by the level's form: `TZ-15` from
    * `tz-15` in ISO 3166's subdivisions. A code the form refuses surfaces the form's refusal.
    */
  def parse(hierarchy: Hierarchy, level: String, code: String): Either[Error.Level | Scheme.Error.Invalid, Place] =
    hierarchy.outline.find(_.name == level) match
      case Some(l) => engine.run(l.form, code).map(new Place(hierarchy, level, _))
      case None    => Left(Error.Level)

  // The literal's emitted call, and a territory's own place from a code the register holds
  // canonical (binary-public for the macro).
  @scala.annotation.publicInBinary
  private[world] def make(hierarchy: Hierarchy, level: String, code: String): Place = new Place(hierarchy, level, code)
end Place

/** One placement of a place in its hierarchy: the kind of area its authority calls it (`County`,
  * `Region`, `City Council` - a kind a rule can turn on, as a rate does on a council's), the names
  * its authority spells it by, its parent in the same hierarchy, and the days the placement is in
  * force. Membership and kind move by instrument, so a later row supersedes.
  */
final case class Placement(place: Place, category: String, names: Set[String], parent: Option[Place], effective: Effective) derives CanEqual

/** A place of one hierarchy lying wholly within a place of another, for the days the row is in
  * force: an ISO region within the consumer's Zanzibar, an electoral county and ISO's coextensive
  * (a row each way). A competence filed at the container reaches the place; a place that only
  * overlaps another is not within it.
  */
final case class Containment(place: Place, within: Place, effective: Effective) derives CanEqual

/** The consumer's rows of every hierarchy it cares about, validated whole, with the walks over
  * them: a parent, the ancestors, the places containing a place across hierarchies, the names in
  * force, and the places a spelling names - matching is by code within a hierarchy, never by
  * spelling. Instances via [[Places$ Places]].
  */
final case class Places private (placements: Vector[Placement], containments: Vector[Containment]):
  private val byPlace: Map[Place, Vector[Placement]] = placements.groupBy(_.place)
  private val byInner: Map[Place, Vector[Containment]] = containments.groupBy(_.place)
  // Every place a spelling has named, by the spelling's caseless fold.
  private val bySpelling: Map[String, Vector[Place]] =
    placements.flatMap(r => r.names.iterator.map(n => Places.caseless(n) -> r.place)).groupMap(_._1)(_._2).view.mapValues(_.distinct).toMap

  /** The placement in force on the day. */
  def at(place: Place, day: Date): Option[Placement] =
    Effective.latest(byPlace.getOrElse(place, Vector.empty), _.effective, day)

  /** The parent on the day: the placement's, else, for an ISO 3166 subdivision, the territory
    * its code begins with.
    */
  def parent(place: Place, day: Date): Option[Place] = at(place, day).flatMap(_.parent).orElse(Places.territory(place))

  /** Every ancestor within the place's own hierarchy, nearest first, as placed on the day. */
  def ancestors(place: Place, day: Date): Vector[Place] =
    // `Places.of` admits no rows placing a place under itself on any day, and a territory has no
    // parent, so the walk ends.
    Vector.unfold(place)(p => parent(p, day).map(q => (q, q)))

  /** Every place containing this one on the day, in any hierarchy: its parent, the places
    * containments put it within, and theirs in turn - the places whose competence reaches it.
    * Nearest first: a place comes before every place that contains it, so ISO's `TZ-15` reaches
    * the consumer's Zanzibar before the Union both lie in; places neither of which contains the
    * other come in the order the walk reaches them, fewest steps first and a parent before a
    * containment. Coextensive places contain each other, so each is visited once.
    */
  def containing(place: Place, day: Date): Vector[Place] =
    def up(p: Place): Vector[Place] = parent(p, day).toVector ++ within(p, day)
    @scala.annotation.tailrec
    // The places reached are few, so a Vector holds them: on Native a HashSet links a toString
    // formatter for its nodes.
    def walk(frontier: Vector[Place], seen: Vector[Place], acc: Vector[Place], forked: Boolean): (Vector[Place], Boolean) =
      if frontier.isEmpty then (acc, forked)
      else
        val steps = frontier.map(up)
        val next = steps.flatten.distinct.filterNot(seen.contains)
        walk(next, seen ++ next, acc ++ next, forked || steps.exists(_.size > 1))
    val (reached, forked) = walk(Vector(place), Vector(place), Vector.empty, false)
    // A single path up is already in containment order; only a fork can reach a container first.
    if !forked then reached
    else
      def closure(p: Place): Vector[Place] =
        @scala.annotation.tailrec
        def go(frontier: Vector[Place], seen: Vector[Place]): Vector[Place] =
          val next = frontier.flatMap(up).filterNot(seen.contains)
          if next.isEmpty then seen else go(next.distinct, seen ++ next.distinct)
        go(Vector(p), Vector.empty)
      val above = reached.map(p => p -> closure(p)).toMap
      // Strictly within: contained by the other and not containing it back.
      def inside(p: Place, q: Place): Boolean = above(p).contains(q) && !above(q).contains(p)
      Vector.unfold(reached) { left =>
        left.find(q => !left.exists(p => inside(p, q))).map(q => (q, left.filterNot(_ == q)))
      }
    end if
  end containing

  private def within(place: Place, day: Date): Vector[Place] =
    byInner.getOrElse(place, Vector.empty).filter(_.effective.covers(day)).map(_.within)

  /** The names the authority spells the place by on the day; empty where the code means
    * nothing in its hierarchy.
    */
  def names(place: Place, day: Date): Set[String] = at(place, day).map(_.names).getOrElse(scala.collection.immutable.ListSet.empty)

  /** Every place, in any hierarchy, whose placement in force on the day carries the spelling -
    * a spelling a superseded placement carried names nothing.
    */
  def named(spelling: String, day: Date): Set[Place] =
    val folded = Places.caseless(spelling)
    // A ListSet: on Native a HashSet links a toString formatter for its nodes, and a ListSet links none.
    scala.collection.immutable.ListSet.from
      (
        bySpelling
          .getOrElse(folded, Vector.empty)
          .iterator
          .filter(p => at(p, day).exists(_.names.exists(n => Places.caseless(n) == folded))))
end Places

object Places:
  /** Why rows form no places. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals: every issue the rows hold, reported at once, each by its row's index. */
  object Error:
    /** One structural problem in the rows. */
    sealed trait Issue extends Error

    /** The rows hold these issues, each placement's on the first day it arises. */
    final case class Rows(issues: Vector[Issue]) extends Error("rows that do not form places")

    /** The placement's category is empty, or begins or ends with white space, a control or a character that shows as nothing. */
    final case class Category(row: Int)
        extends Error("a category empty or padded with white space, a control or a character that shows as nothing"),
          Issue

    /** The placement's parent lies in another hierarchy: across hierarchies a place is within another. */
    final case class Foreign(row: Int) extends Error("a parent in another hierarchy"), Issue

    /** The placement's parent sits at a level below its child's. */
    final case class Inverted(row: Int) extends Error("a parent at a level below its child's"), Issue

    /** The placement puts an ISO 3166-2 subdivision under a territory, or a subdivision of one,
      * its code does not begin with.
      */
    final case class Prefix(row: Int) extends Error("a subdivision under a territory its code does not name"), Issue

    /** The containment at `row` lies inside one hierarchy, where placements say what lies within what. */
    final case class Within(row: Int) extends Error("a containment inside one hierarchy"), Issue

    /** On the day, the placement in force names a parent with no placement in force. */
    final case class Dangling(row: Int, day: Date) extends Error("a parent with no placement in force"), Issue

    /** On the day, the placements in force put their places under their own descendants. */
    final case class Cycle(rows: Set[Int], day: Date) extends Error("places placed under their own descendants"), Issue
  end Error

  val empty: Places = new Places(Vector.empty, Vector.empty)

  // The territory an ISO 3166-2 subdivision's code begins with.
  private[world] def territory(place: Place): Option[Place] =
    Option.when(place.hierarchy == ISO3166.Codes && place.level == "subdivision")
      (Place.make(ISO3166.Codes, "territory", place.code.take(2)))

  // A spelling folded by code point through world's own fold table, Unicode's simple case folding with two Turkic
  // additions: two spellings name one place when their folds are equal, on every runtime alike, supplementary
  // scripts' cases among them.
  private[world] def caseless(s: String): String =
    // By index, since `String.codePoints` is absent from Scala.js's javalib.
    @scala.annotation.tailrec
    def fold(i: Int, b: java.lang.StringBuilder): String =
      if i >= s.length then b.toString
      else
        val c = s.codePointAt(i)
        fold(i + Character.charCount(c), b.appendCodePoint(casefold(c)))
    fold(0, new java.lang.StringBuilder(s.length))

  /** Placements alone, validated whole. */
  def of(placements: Placement*): Either[Error.Rows, Places] = of(placements.toVector, Vector.empty)

  /** Placements and containments, validated whole: every issue is reported by its row's index,
    * a placement's dated issues on the first day each arises, so a loader marks every bad row at
    * once.
    */
  def of(placements: Vector[Placement], containments: Vector[Containment]): Either[Error.Rows, Places] =
    val draft = new Places(placements, containments)
    def depth(p: Place): Int = p.hierarchy.outline.indexWhere(_.name == p.level)
    def iso(p: Place, level: String): Boolean = p.hierarchy == ISO3166.Codes && p.level == level
    val static: Vector[Error.Issue] =
      Iterator.range(0, placements.length).toVector.flatMap { i =>
        val row = placements(i)
        val category = Option.when(spaces.padded(row.category))(Error.Category(i))
        // A subdivision's parent is its own territory or another of that territory's subdivisions,
        // checked row by row: every walk up from a subdivision reaches its own territory first.
        val parent = row.parent.flatMap { q =>
          if q.hierarchy != row.place.hierarchy then Some(Error.Foreign(i))
          else if depth(q) > depth(row.place) then Some(Error.Inverted(i))
          else Option.when(iso(row.place, "subdivision") && q.code.take(2) != row.place.code.take(2))(Error.Prefix(i))
        }
        category.toVector ++ parent
      } ++ Iterator.range(0, containments.length).collect {
        case i if containments(i).place.hierarchy == containments(i).within.hierarchy => Error.Within(i)
      }
    // The rows in force change only on a row's first day and the day after its last, and then only
    // for the places those rows place: a dangling parent arises on such a day at a changed place or
    // at a child of one, and a cycle only through a changed place.
    val indexed = Iterator.range(0, placements.length).toVector.groupBy(i => placements(i).place)
    def inForce(p: Place, day: Date): Option[Int] = Effective.latest(indexed.getOrElse(p, Vector.empty), placements(_).effective, day)
    def placed(p: Place, day: Date): Option[Place] = inForce(p, day).flatMap(placements(_).parent)
    val children: Map[Place, Vector[Place]] =
      placements.flatMap(r => r.parent.map(_ -> r.place)).groupMap(_._1)(_._2).view.mapValues(_.distinct).toMap
    val changes: Vector[(Date, Vector[Place])] =
      placements
        .flatMap(r => (r.effective.from +: r.effective.until.toVector).map(_ -> r.place))
        .groupBy(_._1.days)
        .toVector
        .sortBy(_._1)
        .map((_, rows) => (rows.head._1, rows.map(_._2).distinct))
    val dated: Vector[Error.Issue] = changes.flatMap { (day, changed) =>
      val dangling = (changed ++ changed.flatMap(children.getOrElse(_, Vector.empty))).distinct.flatMap { p =>
        inForce(p, day)
          .filter(i => placements(i).parent.exists(q => q.hierarchy == p.hierarchy && inForce(q, day).isEmpty && !territory(p).contains(q)))
          .map(Error.Dangling(_, day))
      }
      // A walk that meets its own path has found a cycle; its members are the path from the repeat.
      def path(p: Place): Vector[Place] =
        Vector.unfold((Some(p): Option[Place], Vector.empty[Place])) {
          case (Some(q), seen) if !seen.contains(q) => Some((q, (placed(q, day), seen :+ q)))
          case _                                    => None
        }
      val cycles = changed
        .flatMap { p =>
          val walked = path(p)
          walked.lastOption
            .flatMap(placed(_, day))
            .filter(walked.contains)
            .map(repeat => scala.collection.immutable.ListSet.from(walked.drop(walked.indexOf(repeat)).flatMap(inForce(_, day))))
        }
        .distinct
        .map(Error.Cycle(_, day))
      dangling ++ cycles
    }
    // Each dated issue once, on the first day it arises.
    val issues = static ++ dated.distinctBy[Matchable] {
      case Error.Dangling(row, _) => row
      case Error.Cycle(rows, _)   => rows
      case other                  => other
    }
    if issues.isEmpty then Right(draft) else Left(Error.Rows(issues))
  end of
end Places

/** One statement of competence: this jurisdiction applies at this place - and at every place
  * the place contains, by its hierarchy or by containment - for these days. A competence ends by
  * its own `until`: a later row for the same jurisdiction at the same place supersedes it (an
  * amendment), while a row for another authority over the same matter is another jurisdiction
  * in force beside it, since two authorities do hold one matter at one place.
  */
final case class Competence(place: Place, jurisdiction: Jurisdiction, effective: Effective) derives CanEqual

/** The consumer's statement of which jurisdictions apply where, over its places, and where the
  * instruments it read give a matter to no authority. Several jurisdictions apply at one place
  * as a matter of course. Instances via [[Jurisdictions$ Jurisdictions]].
  */
final case class Jurisdictions private (places: Places, rows: Vector[Competence | Jurisdictions.Silent]):
  private val competences: Map[Place, Vector[Competence]] = rows.collect { case c: Competence => c }.groupBy(_.place)
  private val silences: Map[Place, Vector[Jurisdictions.Silent]] =
    rows.collect { case s: Jurisdictions.Silent => s }.groupBy(_.place)

  @targetName("extended")
  def +(row: Competence | Jurisdictions.Silent): Jurisdictions = Jurisdictions(places, rows :+ row)

  /** Who holds the matter at the place on the day: every jurisdiction in force there or at a
    * place containing it whose matter concerns the one asked, nearest place first - at
    * `Tax.VAT` a competence filed under `Tax` answers, and at `Tax` every tax competence does.
    * Where none does, the nearest silence over the matter answers that the instruments read give
    * it to no authority; where none does either, nothing is known.
    */
  def at(place: Place, matter: Matter, day: Date): Statutory.Ruling[Vector[Jurisdiction]] =
    val reach = place +: places.containing(place, day)
    val held = reach.flatMap { p =>
      val here = competences.getOrElse(p, Vector.empty).filter(_.jurisdiction.matter.concerns(matter))
      here
        .map(_.jurisdiction)
        .distinct
        .flatMap(j => Effective.latest(here.filter(_.jurisdiction == j), _.effective, day).map(_.jurisdiction))
    }.distinct
    if held.nonEmpty then Statutory.Ruling.Stated(held)
    else
      reach.iterator
        .flatMap(p => Effective.latest(silences.getOrElse(p, Vector.empty).filter(_.matter.covers(matter)), _.effective, day))
        .nextOption() match
        case Some(s) => Statutory.Ruling.Silent(s.statute)
        case None    => Statutory.Ruling.Unread
  end at
end Jurisdictions

object Jurisdictions:
  /** A verified negative: the instruments read give the matter, and every matter under it, to no
    * authority at the place or anywhere within it - a territory levying no VAT - citing what was
    * read. It is filed only where no place within holds the matter: where the parts of a place
    * hold it by different authorities, as the Union's VAT is held by each part's, the place itself
    * is unread. Rows that contradict answer by the competence.
    */
  final case class Silent(place: Place, matter: Matter, statute: Statutory.Statute, effective: Effective) derives CanEqual

  def apply(places: Places, rows: (Competence | Silent)*): Jurisdictions = new Jurisdictions(places, rows.toVector)
