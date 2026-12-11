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
package world.net

import scala.collection.immutable.SortedMap

import world.Classification
import world.Classified

import boilerplate.TypedError
import boilerplate.ValueCodec

/** A media type: a top-level type, a subtype and parameters (RFC 6838 s4.2; RFC 9110 s8.3.1) - what
  * a document, an attachment, a clipboard entry or an HTTP body is. Type, subtype and parameter names
  * fold to lower case, and so does a `charset`'s value (matched case-insensitively, RFC 9110 s8.3.2);
  * parameters are held by name, their order meaning nothing (RFC 6838 s4.3). A range (`*` as a type
  * or subtype) belongs to HTTP's `Accept` and is never a media type.
  */
final case class MediaType private (top: String, subtype: String, parameters: SortedMap[String, String]) derives CanEqual:

  /** The structured syntax suffix (RFC 6838 s4.2.8): `json` of `application/problem+json`. */
  def suffix: Option[String] =
    val plus = subtype.lastIndexOf('+')
    Option.when(plus >= 0 && plus < subtype.length - 1)(subtype.substring(plus + 1))

  /** A parameter's value by its case-insensitive name. */
  def parameter(name: String): Option[String] = parameters.get(world.ascii.lower(name))

  /** The type without its parameters: what a registry names and a dispatch on format reads. */
  def essence: MediaType = if parameters.isEmpty then this else MediaType(top, subtype, SortedMap.empty)

  /** The text [[MediaType.parse]] reads back: `text/html;charset=utf-8`, parameters by name, a value
    * quoted only where it is not a token (RFC 9110 s5.6.6).
    */
  def value: String =
    val params = parameters.map((k, v) => s";$k=${if MediaType.token(v) then v else MediaType.quote(v)}").mkString
    s"$top/$subtype$params"
end MediaType

object MediaType:
  /** Why a media type could not be read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals; each position is where reading stopped. */
  object Error:
    /** Not `type/subtype` of RFC 9110 tokens, a parameter not `name=value`, or a control character in
      * a quoted value, here.
      */
    final case class Form(at: Int) extends Error("not type/subtype with name=value parameters")

    /** `*` as a type or subtype: a range, which HTTP's `Accept` carries, not a media type. */
    case object Range extends Error("a media range, not a media type")
    type Range = Range.type

    /** A parameter named twice, here (RFC 6838 s4.3). */
    final case class Duplicate(at: Int) extends Error("a parameter named twice")

    /** A quoted value with no closing quote, starting here. */
    final case class Unterminated(at: Int) extends Error("a quoted value with no closing quote")
  end Error

  // RFC 9110 s5.6.2's tchar.
  private[net] def tchar(c: Char): Boolean =
    (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || "!#$%&'*+-.^_`|~".indexOf(c.toInt) >= 0
  private[net] def token(s: String): Boolean = s.nonEmpty && s.forall(tchar)
  private[net] def quote(s: String): String =
    "\"" + s.flatMap(c => if c == '"' || c == '\\' then "\\" + c else c.toString) + "\""

  /** Reads `type/subtype` and its parameters (RFC 9110 s8.3.1): tokens, optional white space around
    * each `;` but none around `=`, a value as a token or a quoted string. A quoted value refuses a
    * control character, escaped or not (RFC 9110 s5.6.4), which would otherwise reach a header line
    * through `value`.
    */
  def parse(text: String): Either[Error, MediaType] =
    // scalafix:off DisableSyntax.var, DisableSyntax.while
    var i = 0
    def skipOws(): Unit = while i < text.length && (text.charAt(i) == ' ' || text.charAt(i) == '\t') do i += 1
    def readToken(): String =
      val start = i
      while i < text.length && tchar(text.charAt(i)) do i += 1
      text.substring(start, i)
    val top = readToken()
    if top.isEmpty || i >= text.length || text.charAt(i) != '/' then Left(Error.Form(i))
    else
      i += 1
      val sub = readToken()
      if sub.isEmpty then Left(Error.Form(i))
      else if top == "*" || sub == "*" then Left(Error.Range)
      else
        var params = SortedMap.empty[String, String]
        var refusal: Option[Error] = None
        while refusal.isEmpty && i < text.length do
          skipOws()
          if i >= text.length || text.charAt(i) != ';' then refusal = Some(Error.Form(i))
          else
            i += 1
            skipOws()
            if i < text.length && text.charAt(i) != ';' then
              val nameAt = i
              val name = world.ascii.lower(readToken())
              if name.isEmpty || i >= text.length || text.charAt(i) != '=' then refusal = Some(Error.Form(i))
              else
                i += 1
                val value: Option[String] =
                  if i < text.length && text.charAt(i) == '"' then
                    val open = i
                    i += 1
                    val b = new java.lang.StringBuilder
                    var closed = false
                    // HTAB, SP, VCHAR and obs-text, escaped or not.
                    def admitted(c: Char): Boolean = c == '\t' || (c >= ' ' && c != '\u007f' && c <= '\u00ff')
                    var bad = -1
                    while !closed && bad < 0 && i < text.length do
                      val c = text.charAt(i)
                      if c == '\\' && i + 1 < text.length then
                        if !admitted(text.charAt(i + 1)) then bad = i + 1
                        else
                          val _ = b.append(text.charAt(i + 1)); i += 2
                      else if c == '"' then
                        closed = true; i += 1
                      else if !admitted(c) then bad = i
                      else
                        val _ = b.append(c); i += 1
                    if bad >= 0 then
                      refusal = Some(Error.Form(bad)); None
                    else if closed then Some(b.toString)
                    else
                      refusal = Some(Error.Unterminated(open)); None
                  else
                    val v = readToken()
                    if v.isEmpty then
                      refusal = Some(Error.Form(i)); None
                    else Some(v)
                value.foreach { v =>
                  if params.contains(name) then refusal = Some(Error.Duplicate(nameAt))
                  else params = params.updated(name, if name == "charset" then world.ascii.lower(v) else v)
                }
              end if
            end if
          end if
        end while
        refusal.toLeft(MediaType(world.ascii.lower(top), world.ascii.lower(sub), params))
      end if
    end if
    // scalafix:on DisableSyntax.var, DisableSyntax.while
  end parse

  /** A media type in source, read while compiling by the same reader as [[parse]]:
    * `MediaType("text/event-stream")`.
    */
  inline def apply(inline text: String): MediaType = ${ mediaMacros.literal('text) }

  // The literal's emitted call, over the canonical text the reader accepted while compiling.
  @scala.annotation.publicInBinary
  private[net] def trusted(text: String): MediaType = parse(text).toOption.get

  // The registered types consumers name most, each in IANA's media-types registry.
  val JSON: MediaType = MediaType("application", "json", SortedMap.empty)
  val ProblemJSON: MediaType = MediaType("application", "problem+json", SortedMap.empty)
  val Text: MediaType = MediaType("text", "plain", SortedMap.empty)
  val HTML: MediaType = MediaType("text", "html", SortedMap.empty)
  val CSS: MediaType = MediaType("text", "css", SortedMap.empty)
  val CSV: MediaType = MediaType("text", "csv", SortedMap.empty)
  val JavaScript: MediaType = MediaType("text", "javascript", SortedMap.empty)
  val XML: MediaType = MediaType("application", "xml", SortedMap.empty)
  val FormURLEncoded: MediaType = MediaType("application", "x-www-form-urlencoded", SortedMap.empty)
  val FormData: MediaType = MediaType("multipart", "form-data", SortedMap.empty)
  val Octets: MediaType = MediaType("application", "octet-stream", SortedMap.empty)
  val MessagePack: MediaType = MediaType("application", "vnd.msgpack", SortedMap.empty)
  val PDF: MediaType = MediaType("application", "pdf", SortedMap.empty)
  val PNG: MediaType = MediaType("image", "png", SortedMap.empty)
  val JPEG: MediaType = MediaType("image", "jpeg", SortedMap.empty)
  val SVG: MediaType = MediaType("image", "svg+xml", SortedMap.empty)

  given codec: ValueCodec.Aux[MediaType, Error] = ValueCodec(parse, _.value)

  given ordering: Ordering[MediaType] = Ordering.by(_.value)

  given classified: Classified[MediaType] = Classified(Classification.None)
end MediaType
