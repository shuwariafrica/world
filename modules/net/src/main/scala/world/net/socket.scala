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

/** A transport port: the 16-bit number TCP, UDP, SCTP and DCCP name an endpoint by (RFC 6335 s6).
  * Port 0 is a value: reserved for assignment, and what a bind asks for when any free port will do.
  */
opaque type Port = Int

object Port:
  /** Why a port could not be read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** A number outside 0 to 65535. */
    case object Range extends Error("a port outside 0 to 65535")
    type Range = Range.type

    /** Text that is not one to five ASCII decimal digits: no sign, space or other digit set. */
    case object Form extends Error("a port is one to five ASCII decimal digits")
    type Form = Form.type

  /** RFC 6335 s6's three ranges: how IANA assigns a port, never whether one is in use. */
  enum Band derives CanEqual:
    /** 0 to 1023, assigned by IANA under IETF Review or IESG Approval. */
    case System

    /** 1024 to 49151, assigned by IANA. */
    case User

    /** 49152 to 65535, never assigned: local and dynamic use. */
    case Dynamic

  def of(n: Int): Either[Error.Range, Port] = if n >= 0 && n <= 65535 then Right(n) else Left(Error.Range)

  /** Reads a port as RFC 3986 and RFC 6335 write it: ASCII decimal digits, leading zeros read. */
  def parse(text: String): Either[Error, Port] =
    if text.isEmpty || text.length > 5 || !text.forall(c => c >= '0' && c <= '9') then Left(Error.Form)
    else of(Integer.parseInt(text))

  /** The port in a socket's 16 bits after `ntohs`, read unsigned. */
  def bits(n: Short): Port = n & 0xffff

  private[net] def unsafe(n: Int): Port = n

  extension (p: Port)
    /** The number, which [[Port.of]] reads back. */
    def value: Int = p

    def band: Band = if p < 1024 then Band.System else if p < 49152 then Band.User else Band.Dynamic

  given codec: ValueCodec.Aux[Port, Error] = ValueCodec(parse, p => Integer.toString(p))

  given equality: CanEqual[Port, Port] = CanEqual.derived

  given classified: Classified[Port] = Classified(Classification.None)

  given ordering: Ordering[Port] = Ordering.Int
end Port

/** A transport endpoint: an IP address, a port, and for a non-global IPv6 address its zone - what a
  * socket binds, connects to, and reports for a peer (`sockaddr_in`, `sockaddr_in6`). It holds the
  * address's bits and the zone's index itself, so a socket reading a peer per datagram allocates
  * once, and one writing a `sockaddr` reads [[high]], [[low]], [[port]] and [[scopeIndex]] without
  * building an [[IP]].
  */
final class SocketAddress private (
  /** The high 64 bits of an IPv6 address; zero for IPv4. */
  val high: Long,
  /** The low 64 bits of an IPv6 address, or the IPv4 address in the low 32 bits. */
  val low: Long,
  // The port in the low 16 bits and bit 16 set for IPv6: one field keeps the endpoint at 48 bytes on
  // Native with its zone's index beside it.
  private val bits: Int,
  // The zone: its index as `sin6_scope_id` holds it (0 for none), or the name a person wrote.
  private val index: Int,
  private val name: String
):

  private def v6: Boolean = (bits & 0x10000) != 0
  private def number: Int = bits & 0xffff

  def family: IP.Family = if v6 then IP.Family.V6 else IP.Family.V4

  def ip: IP = if v6 then IP.v6(high, low) else IP.v4(low.toInt)

  def port: Port = Port.unsafe(number)

  /** The zone, for a non-global IPv6 address that has one. */
  def scope: Option[Scope] =
    if index != 0 then Some(Scope.Index(index)) else if name.nonEmpty then Some(Scope.Name(name)) else None

  /** The zone's index as `sin6_scope_id` takes it: zero where the endpoint has no zone, or where its
    * zone is a name, which the platform's `if_nametoindex` turns into an index.
    */
  def scopeIndex: Int = index

  /** The text [[SocketAddress.parse]] reads back: `192.0.2.1:443`, `[2001:db8::1]:443`,
    * `[fe80::1%eth0]:443` (RFC 5952 s6's brackets, the zone inside them as RFC 9844 s5 writes it).
    */
  def value: String =
    val zone =
      if index != 0 then "%" + java.lang.Integer.toUnsignedString(index) else if name.nonEmpty then "%" + name else ""
    if v6 then s"[${IP.rfc5952(high, low)}$zone]:$number" else s"${IP.dotted(low.toInt)}:$number"

  override def equals(other: Any): Boolean = other match
    case o: SocketAddress => o.bits == bits && o.high == high && o.low == low && o.index == index && o.name == name
    case _                => false

  // From the fields, as IP's own: a peer table hashes an endpoint per datagram.
  override def hashCode: Int =
    ((java.lang.Long.hashCode(high) * 31 + java.lang.Long.hashCode(low)) * 31 + bits) * 31 + index + 31 * name.hashCode

  override def toString: String = value
end SocketAddress

object SocketAddress:
  /** Why a socket address could not be read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** Not `address:port`, or an IPv6 address outside brackets. */
    case object Form extends Error("not address:port, with IPv6 in brackets")
    type Form = Form.type

  def apply(ip: IP, port: Port): SocketAddress =
    new SocketAddress(ip.high, ip.low, packed(ip.family == IP.Family.V6, port), 0, "")

  private def packed(v6: Boolean, port: Port): Int = port.value | (if v6 then 0x10000 else 0)

  def apply(scoped: Scoped, port: Port): SocketAddress = scoped.scope match
    case Scope.Index(bits) => new SocketAddress(scoped.ip.high, scoped.ip.low, packed(true, port), bits, "")
    case Scope.Name(text)  => new SocketAddress(scoped.ip.high, scoped.ip.low, packed(true, port), 0, text)

  /** The IPv4 endpoint `sockaddr_in` holds: its address's 32 bits and its port, each after the
    * caller's byte-order conversion. Allocates the endpoint alone.
    */
  def v4(bits: Int, port: Port): SocketAddress =
    new SocketAddress(0L, bits.toLong & 0xffffffffL, packed(false, port), 0, "")

  /** The IPv6 endpoint `sockaddr_in6` holds where its `sin6_scope_id` is zero. Allocates the endpoint
    * alone.
    */
  def v6(high: Long, low: Long, port: Port): SocketAddress = new SocketAddress(high, low, packed(true, port), 0, "")

  /** The IPv6 endpoint `sockaddr_in6` holds, with its `sin6_scope_id` (zero for none). A zone on an
    * address that takes none is refused.
    */
  def v6(high: Long, low: Long, port: Port, scope: Int): Either[Scoped.Error.Global, SocketAddress] =
    if scope == 0 || Scoped.takes(high) then Right(new SocketAddress(high, low, packed(true, port), scope, ""))
    else Left(Scoped.Error.Global)

  /** What reading a socket address's text can refuse: its own form, and each part's refusal. */
  type Refusal = Error | IP.Error.Text | Scope.Error | Scoped.Error.Global | Port.Error

  /** Reads `address:port`, IPv6 in brackets with any zone inside them. */
  def parse(text: String): Either[Refusal, SocketAddress] =
    val colon = text.lastIndexOf(':')
    if colon < 0 then Left(Error.Form)
    else
      val host = text.substring(0, colon)
      val port: Either[Refusal, Port] = Port.parse(text.substring(colon + 1))
      if host.startsWith("[") && host.endsWith("]") && host.length > 2 then
        val inside = host.substring(1, host.length - 1)
        val sign = inside.indexOf('%')
        if sign >= 0 then
          for
            s <- Scoped.zoned(inside, sign).left.map(Scoped.shifted(_, 1)): Either[Refusal, Scoped]
            p <- port
          yield SocketAddress(s, p)
        else
          for
            ip <- IP.grammar(inside).left.map(IP.shifted(_, 1)): Either[Refusal, IP]
            _ <- (if ip.family == IP.Family.V6 then Right(()) else Left(Error.Form)): Either[Refusal, Unit]
            p <- port
          yield SocketAddress(ip, p)
      else if host.contains(':') || host.contains('[') || host.contains(']') then Left(Error.Form)
      else
        for
          ip <- IP.parse(host): Either[Refusal, IP]
          p <- port
        yield SocketAddress(ip, p)
      end if
    end if
  end parse

  given codec: ValueCodec.Aux[SocketAddress, Refusal] = ValueCodec(parse, _.value)

  given equality: CanEqual[SocketAddress, SocketAddress] = CanEqual.derived

  given classified: Classified[SocketAddress] = Classified(Classification.personal())
end SocketAddress
