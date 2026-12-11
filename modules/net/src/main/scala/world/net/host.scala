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

import boilerplate.TypedError

/** A host: a domain name or an address (RFC 3986 s3.2.2), what a URI authority names, a resolver
  * resolves and a connection reaches. Either member passes as a host as it is, with no wrapping, and
  * a match over the two is exhaustive. Its URI form (`uri`), equality and the test that tells the
  * members apart live in [[Domain$ Domain]]'s companion.
  */
type Host = Domain | IP

object Host:
  /** Why a host could not be read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  /** The refusals of the host's own form; a member's refusal surfaces as that member's. */
  object Error:
    /** A bracket that does not hold an IPv6 address: an IPv4 address, an unbalanced bracket, or an
      * `IPvFuture` form (`[v1.x]`), which no resolver reads.
      */
    case object Bracket extends Error("a bracket that does not hold an IPv6 address")
    type Bracket = Bracket.type

    /** A port after the host, at this colon (`example.com:8080`, `[2001:db8::1]:443`): a host is read
      * alone, and [[SocketAddress]] and [[Origin]] read one with its port.
      */
    final case class Port(at: Int) extends Error("a port after the host")

  /** What reading a host can refuse: its own form, an address's, a domain's. */
  type Refusal = Error | IP.Error.Zoned | IP.Error.Form | Domain.Error

  /** Reads a host as RFC 3986 writes it - an IPv6 address in brackets, a dotted IPv4 address, a
    * domain - and an IPv6 address without brackets, as configuration writes it. A zone is not part
    * of a host (RFC 9844); a scoped address is a [[Scoped]].
    */
  def parse(text: String): Either[Refusal, Host] =
    // The colon a port would follow: after a closing bracket, or the only one in the text.
    val colon =
      if text.startsWith("[") then
        val close = text.indexOf(']')
        if close > 0 && close + 1 < text.length && text.charAt(close + 1) == ':' then close + 1 else -1
      else if text.indexOf(':') == text.lastIndexOf(':') then text.indexOf(':')
      else -1
    if colon > 0 then Left(Error.Port(colon))
    else if colon == 0 then Left(Domain.Error.Empty) // a port with no host before it
    else read(text)

  // What reading a host with no port after it can refuse.
  private[net] type Read = Error.Bracket | IP.Error.Zoned | IP.Error.Form | Domain.Error

  // A host with no port after it, as `Origin` hands it on.
  private[net] def read(text: String): Either[Read, Host] =
    if text.startsWith("[") then
      if !text.endsWith("]") || text.length < 3 then Left(Error.Bracket)
      else
        IP.address(text.substring(1, text.length - 1)) match
          case Right(ip) if ip.family == IP.Family.V6 => Right(ip)
          case Right(_)                               => Left(Error.Bracket)
          case Left(e)                                =>
            val refusal: Read = if text.charAt(1) == 'v' || text.charAt(1) == 'V' then Error.Bracket else IP.shifted(e, 1)
            Left(refusal)
    else if text.contains(':') then IP.address(text)
    else if text.nonEmpty && text.forall(c => (c >= '0' && c <= '9') || c == '.') then IP.address(text)
    else Domain.parse(text)

  // A host read from a substring reports its position in the caller's text.
  private[net] def shifted(e: Read, by: Int): Read = e match
    case z: IP.Error.Zoned => IP.Error.Zoned(z.at + by)
    case f: IP.Error.Form  => IP.shifted(f, by)
    case d: Domain.Error   => Domain.shifted(d, by)
    case Error.Bracket     => Error.Bracket
end Host
