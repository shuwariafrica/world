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

/** The zone that qualifies a non-global IPv6 address on one node (RFC 4007 s6), as the socket API
  * carries it in `sin6_scope_id`. Read from a socket it is an interface index; written by a person it
  * is an index or an interface name (RFC 4007 s11.2), and turning a name into an index is the
  * platform's `if_nametoindex`.
  */
enum Scope derives CanEqual:
  /** An interface index: unsigned, and never zero, which the socket API reads as no zone. */
  case Index private[net] (bits: Int)

  /** An interface name, as a person writes it (`eth0`). */
  case Name private[net] (text: String)

  /** The text [[Scope.parse]] reads back: the index in decimal, or the name. */
  def value: String = this match
    case Index(bits) => java.lang.Integer.toUnsignedString(bits)
    case Name(text)  => text

object Scope:
  /** Why a zone could not be read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    case object Empty extends Error("no zone")
    type Empty = Empty.type

    /** Index zero, which the socket API reads as no zone. */
    case object Zero extends Error("zone index zero is no zone")
    type Zero = Zero.type

    /** A decimal index past the 32 bits `sin6_scope_id` holds. */
    case object Range extends Error("a zone index past 32 bits")
    type Range = Range.type

    /** A character a zone cannot hold, at this position: a delimiter of the forms it appears in
      * (`%`, `/`, `[`, `]`), a space or an ASCII control character.
      */
    final case class Character(at: Int) extends Error("a character a zone name cannot hold")
  end Error

  // A zone read from a substring reports its position in the caller's text.
  private[net] def shifted(e: Error, by: Int): Error = e match
    case Error.Character(at) => Error.Character(at + by)
    case other               => other

  given codec: ValueCodec.Aux[Scope, Error] = ValueCodec(parse, _.value)

  /** None: an interface on one node identifies no one. */
  given classified: Classified[Scope] = Classified(Classification.None)

  /** The zone a socket reports: `sin6_scope_id`'s 32 bits, read unsigned. */
  def index(bits: Int): Either[Error.Zero, Scope] = if bits == 0 then Left(Error.Zero) else Right(Index(bits))

  /** Reads a zone as RFC 4007 s11.2 writes it: decimal digits are an index, anything else a name. */
  def parse(text: String): Either[Error, Scope] =
    if text.isEmpty then Left(Error.Empty)
    else if text.forall(c => c >= '0' && c <= '9') then
      val n = if text.length > 10 then -1L else java.lang.Long.parseLong(text)
      if n == 0L then Left(Error.Zero)
      else if n < 0L || n > 0xffffffffL then Left(Error.Range)
      else Right(Index(n.toInt))
    else
      val bad = text.indexWhere(c => c == '%' || c == '/' || c == ']' || c == '[' || c <= ' ' || c == '\u007f')
      if bad >= 0 then Left(Error.Character(bad)) else Right(Name(text))
end Scope

/** An IPv6 address with the zone that qualifies it (RFC 4007 s11: `fe80::1%eth0`). Only a non-global
  * address takes a zone: link-local unicast (`fe80::/10`) and multicast below global scope.
  */
final case class Scoped private (ip: IP, scope: Scope) derives CanEqual:
  /** The text [[Scoped.parse]] reads back: `<address>%<zone>`. */
  def value: String = s"${ip.value}%${scope.value}"

object Scoped:
  /** Why a scoped address could not be formed or read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** The address takes no zone: IPv4, or IPv6 of global scope (RFC 4007 s11.1). */
    case object Global extends Error("a zone on an address of global scope")
    type Global = Global.type

    /** No `%` and zone after the address. */
    case object Unzoned extends Error("no zone after the address")
    type Unzoned = Unzoned.type

  /** Whether a zone qualifies `ip`: IPv6 of a scope below global (RFC 4007 s11.1). */
  def takes(ip: IP): Boolean = ip.family == IP.Family.V6 && takes(ip.high)

  // The test on an IPv6 address's high bits, so a socket's read builds no address to ask it.
  private[net] def takes(high: Long): Boolean =
    (high >>> 54) == 0x3faL // fe80::/10, link-local unicast
      || ((high >>> 56) == 0xffL && { val s = (high >>> 48) & 0xf; s != 0xe && s != 0xf && s != 0 })

  /** The address with its zone, where the address takes one. */
  def of(ip: IP, scope: Scope): Either[Error.Global, Scoped] =
    if takes(ip) then Right(Scoped(ip, scope)) else Left(Error.Global)

  /** What reading a scoped address can refuse: its own form, the address's grammar, the zone's. */
  type Refusal = Error | IP.Error.Empty | IP.Error.Form | Scope.Error

  /** Reads `<address>%<zone>`, the zone after the first `%`. */
  def parse(text: String): Either[Refusal, Scoped] =
    val sign = text.indexOf('%')
    if sign < 0 then Left(Error.Unzoned) else zoned(text, sign)

  // What reading text with its `%` at `sign` can refuse: no `Unzoned`.
  private[net] type Zoned = Error.Global | IP.Error.Empty | IP.Error.Form | Scope.Error

  private[net] def zoned(text: String, sign: Int): Either[Zoned, Scoped] =
    val address: Either[Zoned, IP] = if sign == 0 then Left(IP.Error.Empty) else IP.grammar(text.substring(0, sign))
    for
      ip <- address
      scope <- Scope.parse(text.substring(sign + 1)).left.map(Scope.shifted(_, sign + 1)): Either[Zoned, Scope]
      s <- of(ip, scope): Either[Zoned, Scoped]
    yield s

  // A scoped address read from a substring reports its position in the caller's text.
  private[net] def shifted(e: Zoned, by: Int): Zoned = e match
    case f: IP.Error.Form => IP.shifted(f, by)
    case s: Scope.Error   => Scope.shifted(s, by)
    case other            => other

  given codec: ValueCodec.Aux[Scoped, Refusal] = ValueCodec(parse, _.value)

  given classified: Classified[Scoped] = Classified(Classification.personal())
end Scoped
