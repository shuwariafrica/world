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

import scala.quoted.*

// The places layer's literals - a declared hierarchy's screened levels, a place, a span between two
// dates - beside the places they build: they call the engine and its rule decoders, and the engine
// knows nothing of places or spans.
@scala.annotation.publicInBinary
private[world] object placemacros:
  import engine.given

  // An inline member's expansion reaches a macro wrapped in the inliner's own nodes - an
  // `Inlined` with its proxies for the enclosing objects, a `Typed`, and the cast an overriding
  // inline member's result takes - none of which changes the value; the decoders read what they
  // wrap, and the emitted code keeps the expression as written.
  private def unwrap(using q: Quotes)(t: q.reflect.Term): q.reflect.Term =
    import q.reflect.*
    t match
      case Inlined(_, _, inner)                                => unwrap(inner)
      case Typed(inner, _)                                     => unwrap(inner)
      case Block(Nil, inner)                                   => unwrap(inner)
      case TypeApply(Select(inner, "$asInstanceOf$"), List(_)) => unwrap(inner)
      case other                                               => other

  private def bare[T: Type](e: Expr[T])(using Quotes): Expr[T] =
    import quotes.reflect.*
    unwrap(e.asTerm).asExprOf[T]

  private given FromExpr[Hierarchy.Level] with
    def unapply(x: Expr[Hierarchy.Level])(using Quotes): Option[Hierarchy.Level] = x match
      case '{ Hierarchy.Level($name: String, $form: Scheme.Rules) } => for n <- name.value; f <- form.value yield Hierarchy.Level(n, f)
      case '{ Hierarchy.Level($name: String) }                      => name.value.map(Hierarchy.Level(_))
      case _                                                        => None

  // What the compiler says of a hierarchy's first fault.
  private def fault(e: Hierarchy.Error): String = e match
    case Hierarchy.Error.Empty       => "a hierarchy with no levels"
    case Hierarchy.Error.Name(i)     => s"level $i: a name empty or padded with white space, a control or a character that shows as nothing"
    case Hierarchy.Error.Repeated(i) => s"level $i: a name an earlier level uses"
    case Hierarchy.Error.Form(i, why) => s"level $i: a form that accepts nothing (${why.getMessage})"
    case Hierarchy.Error.Purpose      => "a purpose empty or padded with white space, a control or a character that shows as nothing"

  /** A declared hierarchy's levels, screened while compiling and emitted as written. */
  // A declared hierarchy's `active` levels are its own `levels`, the member the place literal reads:
  // any other argument would let a literal compile that `Place.parse` and `Places.of` refuse.
  private def own(levels: Expr[Vector[Hierarchy.Level]])(using Quotes): Unit =
    import quotes.reflect.*
    def call(t: Term): Option[Symbol] = t match
      case Inlined(Some(c), _, _)                              => Some(c.symbol)
      case Inlined(None, _, inner)                             => call(inner)
      case Typed(inner, _)                                     => call(inner)
      case TypeApply(Select(inner, "$asInstanceOf$"), List(_)) => call(inner)
      case _                                                   => None
    given CanEqual[Symbol, Symbol] = CanEqual.derived
    def enclosing(s: Symbol): Symbol = if s.isClassDef then s else enclosing(s.owner)
    val home = enclosing(Symbol.spliceOwner)
    call(levels.asTerm).filter(s => s.name == "levels" && s.owner == home) match
      case Some(_) => ()
      case None    => report.errorAndAbort("a declared hierarchy's active levels are its own `levels`: Hierarchy.Levels(levels)")
  end own

  def levels(levels: Expr[Vector[Hierarchy.Level]])(using Quotes): Expr[Hierarchy.Levels] =
    import quotes.reflect.report
    own(levels)
    bare(levels).value match
      case None     => report.errorAndAbort("a declared hierarchy's levels are written in source; levels read from data go to Hierarchy.of")
      case Some(ls) =>
        Hierarchy.screen(ls) match
          case Some(e) => report.errorAndAbort(fault(e))
          case None    => '{ Hierarchy.Levels.make($levels) }

  /** A place literal: the hierarchy's levels screened, the code read at its level by the level's
    * form, and the canonical place emitted; any refusal is a compile error naming the constant.
    */
  def place(hierarchy: Expr[Hierarchy], level: Expr[String], code: Expr[String], levels: Expr[Vector[Hierarchy.Level]])(using Quotes): Expr[
    Place] =
    import quotes.reflect.report
    (level.value, code.value) match
      case (Some(l), Some(c)) =>
        bare(levels).value match
          case None     => report.errorAndAbort("this hierarchy's levels are not compile-time evaluable; use Place.parse")
          case Some(ls) =>
            Hierarchy.screen(ls).foreach(e => report.errorAndAbort(fault(e)))
            ls.find(_.name == l) match
              case None        => report.errorAndAbort(s"a level the hierarchy does not have: $l")
              case Some(found) =>
                engine.run(found.form, c) match
                  case Right(s) => '{ Place.make($hierarchy, ${ Expr(l) }, ${ Expr(s) }) }
                  // The constant is source the author is reading, so the error names it.
                  case Left(e) => report.errorAndAbort(s"${e.getMessage}: $c")
      case _ => report.errorAndAbort("place literals must be constant; use Place.parse for runtime input")
    end match
  end place

  /** A span between two date literals, checked while compiling. */
  def span(from: Expr[Date], until: Expr[Date])(using Quotes): Expr[Effective] =
    import quotes.reflect.*
    // A date literal expands to its day count, an Int constant behind the inlining.
    def day(e: Expr[Date]): Option[Int] = unwrap(e.asTerm) match
      case Literal(IntConstant(n)) => Some(n)
      case _                       => None
    (day(from), day(until)) match
      case (Some(a), Some(b)) =>
        if a < b then '{ Effective.make($from, Some($until)) } else report.errorAndAbort("a span that ends on or before the day it begins")
      case _ => report.errorAndAbort("Effective literals take two date literals; use Effective.of for dates known only at run time")

end placemacros
