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

/** What a value's own content says about a person, under the convergent statutory definitions
  * of personal data (GDPR art. 4(1) and Kenya's Data Protection Act 2019 s.2: information
  * relating to an identified or identifiable natural person): `None` for a value that is about no
  * person, `Personal` for one that is, with the [[Classification.Category categories]] it reveals - health,
  * biometrics, beliefs. Which of those a statute protects further is the statute's answer
  * ([[Statutory.Sensitive]]), never the value's: Kenya's list names family details and GDPR's does
  * not. POPIA s.1 additionally reaches identifiable juristic persons - a recorded divergence:
  * world's instances carry the natural-person reading, and a consumer under POPIA raises an
  * organisation-bearing type through a local instance.
  */
sealed abstract class Classification derives CanEqual

/** The two classes, the plain personal class, the join, and the categories of [[Classification]]. */
object Classification:
  /** About no person. */
  case object None extends Classification

  /** About a person, revealing these categories. */
  final case class Personal(categories: Set[Category]) extends Classification

  /** A kind of fact about a person that a statute may protect further - what the value reveals,
    * named once so that a library marking its values and a consumer reading a statute's list meet
    * on one vocabulary. The library names the categories the collected statutes list; a consumer
    * names its own through [[Classification.Category.of]]. Two categories are the same when they
    * carry the same name. Instances via [[Classification.Category$ Category]].
    */
  final case class Category private (name: String) derives CanEqual

  object Category:
    /** Why a name makes no category. */
    sealed abstract class Error(message: String) extends TypedError(message, scala.None)

    object Error:
      /** The name is empty, or begins or ends with white space, a control or a character that shows as nothing. */
      case object Name
          extends Error("a category's name is empty or padded with white space, a control or a character that shows as nothing")
      type Name = Name.type

    /** A category written in source, its name checked while compiling: an empty or padded name
      * is a compile error, and a name read from data goes to [[of]].
      */
    inline def apply(inline name: String): Category = ${ civil.categoryLiteral('name) }

    /** A category read from data, or one no shipped category names. */
    def of(name: String): Either[Error.Name, Category] =
      if spaces.padded(name) then Left(Error.Name)
      else Right(new Category(name))

    // The literal's emitted call, and the shipped categories (binary-public for the macro).
    @scala.annotation.publicInBinary
    private[world] def make(name: String): Category = new Category(name)

    /** Racial or ethnic origin (GDPR art. 9(1); Kenya s.2 "race", "ethnic social origin"; POPIA s.26). */
    val Origin: Category = make("racial or ethnic origin")

    /** Political opinions (GDPR art. 9(1); POPIA s.26 "political persuasion"). */
    val Politics: Category = make("political opinions")

    /** Religious or philosophical beliefs (GDPR art. 9(1); Kenya s.2 "conscience, belief"; POPIA s.26). */
    val Belief: Category = make("religious or philosophical beliefs")

    /** Trade union membership (GDPR art. 9(1); POPIA s.26). */
    val Union: Category = make("trade union membership")

    /** Genetic data (GDPR art. 9(1); Kenya s.2). */
    val Genetic: Category = make("genetic data")

    /** Biometric data that identifies a person (GDPR art. 9(1); Kenya s.2; POPIA s.26). */
    val Biometric: Category = make("biometric data")

    /** Health (GDPR art. 9(1); Kenya s.2 "health status"; POPIA s.26). */
    val Health: Category = make("health")

    /** Sex life (GDPR art. 9(1); POPIA s.26). */
    val SexLife: Category = make("sex life")

    /** Sexual orientation (GDPR art. 9(1); Kenya s.2). */
    val Orientation: Category = make("sexual orientation")

    /** A person's sex (Kenya s.2). */
    val Sex: Category = make("sex")

    /** Criminal convictions, offences and proceedings (GDPR art. 10, as art. 30(5) names it; POPIA
      * s.26(b)).
      */
    val Criminal: Category = make("criminal convictions and offences")

    /** Property details (Kenya s.2). */
    val Property: Category = make("property details")

    /** Marital status (Kenya s.2). */
    val Marital: Category = make("marital status")

    /** Family details, the names of children, parents and spouses among them (Kenya s.2). */
    val Family: Category = make("family details")
  end Category

  /** Personal data revealing the categories given, or none. */
  // A ListSet: on Native a HashSet links a toString formatter for its nodes, and a ListSet links none.
  def personal(categories: Category*): Classification = Personal(scala.collection.immutable.ListSet.from(categories))

  extension (c: Classification)
    /** What a record holding both values says about a person: personal if either is, revealing
      * every category either reveals.
      */
    def and(other: Classification): Classification = (c, other) match
      case (Personal(a), Personal(b))         => Personal(a ++ b)
      case (p: Personal, Classification.None) => p
      case (Classification.None, p)           => p
end Classification

/** A type's personal-data classification: what the type's values reveal, and the per-field
  * classes where one type mixes them (a customer record holds a person's name beside a juristic
  * organisation's). Consumed as a typeclass - redaction, retention, transfer and grounding
  * gates read it; world ships instances for its own types in their companions and a consumer's
  * types join through [[Classified$ Classified]]. A classification change is a semantic-version
  * event: retention decisions rest on it.
  */
trait Classified[A]:
  /** What the type's values reveal - the join of its fields' classes where it has them. */
  def classification: Classification

  /** Per-field classes where the type mixes them; empty for uniform types. */
  def fields: Vector[(String, Classification)]

/** Uniform-instance construction for [[Classified]]. */
object Classified:
  /** A uniform instance: every field the one class - the consumer's one-liner
    * (`given Classified[Diagnosis] = Classified(Classification.personal(Classification.Category.Health))`).
    */
  def apply[A](c: Classification): Classified[A] = new Classified[A]:
    def classification: Classification = c
    def fields: Vector[(String, Classification)] = Vector.empty

  /** A mixed instance from its field classes; the type reveals what any field reveals. */
  def apply[A](entries: (String, Classification)*): Classified[A] = new Classified[A]:
    def classification: Classification = entries.map(_._2).foldLeft(Classification.None: Classification)(_.and(_))
    def fields: Vector[(String, Classification)] = entries.toVector
end Classified
