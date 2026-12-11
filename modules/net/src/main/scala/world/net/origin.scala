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

import world.Classification
import world.Classified

import boilerplate.TypedError
import boilerplate.ValueCodec

/** An origin: a scheme, a host and a port (RFC 6454 s4; the HTML Standard's tuple origin), what a
  * browser isolates by and what WebAuthn's, CORS's and an issuer's checks compare. The port of a
  * scheme the URL Standard gives a default (`http` 80, `https` 443, `ws` 80, `wss` 443, `ftp` 21) is
  * held only where it differs from that default, so two spellings of one origin are one value and
  * equality is the HTML Standard's "same origin".
  */
final case class Origin private (scheme: String, host: Host, port: Option[Port]) derives CanEqual:
  /** The serialisation the Fetch Standard's `Origin` header carries and [[Origin.parse]] reads back:
    * `https://example.com`, `http://[2001:db8::1]:8080`.
    */
  def value: String = s"$scheme://${host.uri}${port.fold("")(p => ":" + p.value)}"

object Origin:
  /** Why an origin could not be formed or read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals of the origin's own form; a host's or a port's refusal surfaces as theirs. */
  object Error:
    /** A scheme that is not a letter then letters, digits, `+`, `-` or `.` (RFC 3986 s3.1). */
    case object Scheme extends Error("a scheme outside RFC 3986's grammar")
    type Scheme = Scheme.type

    /** Not `scheme://host` with an optional `:port`: a path, a query, user information or a missing
      * part.
      */
    case object Form extends Error("not scheme://host[:port]")
    type Form = Form.type

    /** `null`: an opaque origin, which equals no origin, itself included (HTML s7.1.1). */
    case object Opaque extends Error("an opaque origin, equal to no origin")
    type Opaque = Opaque.type
  end Error

  given codec: ValueCodec.Aux[Origin, Refusal] = ValueCodec(parse, _.value)

  /** Personal, since an origin's host may be an address. */
  given classified: Classified[Origin] = Classified(Classification.personal())

  /** What reading an origin can refuse: its own form, its host's, its port's. */
  type Refusal = Error | Host.Error.Bracket | IP.Error.Zoned | IP.Error.Form | Domain.Error | Port.Error

  // The URL Standard's special schemes that have a default port; -1 for any other scheme.
  private def default(scheme: String): Int = scheme match
    case "http" | "ws"   => 80
    case "https" | "wss" => 443
    case "ftp"           => 21
    case _               => -1

  private def schemeOk(s: String): Boolean =
    s.nonEmpty && s.charAt(0) >= 'a' && s.charAt(0) <= 'z'
      && s.forall(c => (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '+' || c == '-' || c == '.')

  /** The origin of `scheme`, `host` and `port`, the scheme's case folded and a port equal to its
    * default elided.
    */
  def of(scheme: String, host: Host, port: Option[Port]): Either[Error.Scheme, Origin] =
    val s = world.ascii.lower(scheme)
    if !schemeOk(s) then Left(Error.Scheme)
    else Right(Origin(s, host, port.filterNot(_.value == default(s))))

  /** Reads a serialised origin (the Fetch Standard's `serialized-origin`, RFC 6454 s7.1), folding the
    * scheme's and the host's case and eliding a default port.
    */
  def parse(text: String): Either[Refusal, Origin] =
    if text == "null" then Left(Error.Opaque)
    else
      val sep = text.indexOf("://")
      if sep <= 0 then Left(Error.Form)
      else
        val rest = text.substring(sep + 3)
        if rest.isEmpty || rest.exists(c => c == '/' || c == '?' || c == '#' || c == '@') then Left(Error.Form)
        else
          // The port follows the last colon outside an IPv6 literal's brackets.
          val close = rest.lastIndexOf(']')
          val colon = rest.lastIndexOf(':')
          val ported = colon > close && (close >= 0 || rest.indexOf(':') == colon)
          val hostText = if ported then rest.substring(0, colon) else rest
          val portText = if ported then Some(rest.substring(colon + 1)) else None
          if hostText.nonEmpty && !hostText.startsWith("[") && hostText.contains(':') then Left(Error.Form)
          else
            for
              host <- Host.read(hostText).left.map(Host.shifted(_, sep + 3)): Either[Refusal, Host]
              port <- portText.fold(Right(None))(t => Port.parse(t).map(Some(_))): Either[Refusal, Option[Port]]
              o <- of(text.substring(0, sep), host, port): Either[Refusal, Origin]
            yield o
        end if
      end if
  end parse
end Origin
