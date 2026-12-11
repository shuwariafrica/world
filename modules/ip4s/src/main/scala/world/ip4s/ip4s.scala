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
package world.ip4s

import world.net.Assignment
import world.net.Domain
import world.net.Host
import world.net.IP
import world.net.MAC
import world.net.Network
import world.net.Port
import world.net.Scope
import world.net.Scoped
import world.net.SocketAddress

import boilerplate.Slice
import boilerplate.TypedError
import com.comcast.ip4s as i4

// World to ip4s is total wherever ip4s holds the value; ip4s to world refuses what world does not
// admit, each refusal its owner's. World to ip4s and back is the identity.

/** world-ip4s's refusals, held here so the module's wildcard import leaves `java.lang.Error` as it is. */
object IP4S:
  /** Why a value has no counterpart on the other side. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** An absolute domain (`example.com.`): ip4s's `Hostname` holds no root dot. */
    case object Absolute extends Error("an absolute domain, which ip4s's Hostname does not hold")
    type Absolute = Absolute.type

    /** A zone where a host or a network is read: neither carries one (RFC 9844). */
    case object Zoned extends Error("a zone where a host or a network is read")
    type Zoned = Zoned.type
end IP4S

/** What reading an ip4s address can refuse: its zone's form, or a zone on an address that takes
  * none.
  */
type AddressRefusal = Scope.Error | Scoped.Error.Global

private def v6(ip: IP): i4.Ipv6Address =
  val h = ip.high
  val l = ip.low
  // `fromBytes` keeps each argument's low eight bits.
  i4.Ipv6Address.fromBytes
    (
      (h >>> 56).toInt,
      (h >>> 48).toInt,
      (h >>> 40).toInt,
      (h >>> 32).toInt,
      (h >>> 24).toInt,
      (h >>> 16).toInt,
      (h >>> 8).toInt,
      h.toInt,
      (l >>> 56).toInt,
      (l >>> 48).toInt,
      (l >>> 40).toInt,
      (l >>> 32).toInt,
      (l >>> 24).toInt,
      (l >>> 16).toInt,
      (l >>> 8).toInt,
      l.toInt
    )
end v6

// One copy of ip4s's sixteen octets, read into the address's two halves, each octet unsigned.
private def bits(v6: i4.Ipv6Address): IP =
  val octets = v6.toBytes
  @scala.annotation.tailrec
  def half(i: Int, end: Int, acc: Long): Long = if i == end then acc else half(i + 1, end, acc << 8 | (octets(i) & 0xffL))
  IP.v6(half(0, 8, 0L), half(8, 16, 0L))

extension (ip: IP) def toIp4s: i4.IpAddress = if ip.family == IP.Family.V4 then i4.Ipv4Address.fromLong(ip.low) else v6(ip)

extension (s: Scoped)
  /** The ip4s IPv6 address carrying the zone as its scope id. */
  def toIp4s: i4.Ipv6Address = v6(s.ip).withScopeId(s.scope.value)

extension (a: i4.IpAddress)
  /** The world address, or the scoped address where ip4s carries a zone. */
  def toWorld: Either[AddressRefusal, IP | Scoped] = a match
    case v6: i4.Ipv6Address =>
      v6.scopeId match
        case Some(zone) => Scope.parse(zone).flatMap[AddressRefusal, IP | Scoped](z => Scoped.of(bits(v6), z))
        case None       => Right(bits(v6))
    case v4: i4.Ipv4Address => Right(IP.v4(v4.toLong.toInt))

extension (p: Port)
  // Both sides hold 0 to 65535, so ip4s's door cannot refuse a world port.
  def toIp4s: i4.Port = i4.Port.fromInt(p.value).get

extension (p: i4.Port) def toWorld: Port = Port.bits(p.value.toShort)

extension (m: MAC)
  def toIp4s: i4.MacAddress =
    val o = m.octets
    // `fromBytes` keeps each argument's low eight bits.
    i4.MacAddress.fromBytes(o(0), o(1), o(2), o(3), o(4), o(5))

extension (m: i4.MacAddress)
  // ip4s holds six octets, which `MAC.of` takes.
  def toWorld: MAC = MAC.of(Slice.of(m.toBytes)).toOption.get

extension (s: SocketAddress)
  /** The ip4s socket address, its zone as the address's scope id. */
  def toIp4s: i4.SocketAddress[i4.IpAddress] =
    val host: i4.IpAddress = s.scope.fold(s.ip.toIp4s)(z => v6(s.ip).withScopeId(z.value))
    i4.SocketAddress(host, s.port.toIp4s)

extension (s: i4.SocketAddress[i4.IpAddress])
  def toWorld: Either[AddressRefusal, SocketAddress] =
    s.host.toWorld.map {
      case scoped: Scoped => SocketAddress(scoped, s.port.toWorld)
      case ip: IP         => SocketAddress(ip, s.port.toWorld)
    }

extension (h: Host)
  /** The ip4s host: an address, or a hostname in its A-label form, as ip4s resolves an IDN. World's
    * domain grammar is ip4s's `Hostname` grammar less the root dot, which is refused here.
    */
  def toIp4s: Either[IP4S.Error.Absolute, i4.Host] = h match
    case ip: IP    => Right(ip.toIp4s)
    case d: Domain => if d.absolute then Left(IP4S.Error.Absolute) else Right(i4.Hostname.fromString(d.value).get)

// The address an ip4s value holds, where it carries no zone: a host and a CIDR carry none.
private def plain(a: i4.IpAddress): Either[IP4S.Error.Zoned, IP] = a match
  case v6: i4.Ipv6Address if v6.scopeId.isDefined => Left(IP4S.Error.Zoned)
  case v6: i4.Ipv6Address                         => Right(bits(v6))
  case v4: i4.Ipv4Address                         => Right(IP.v4(v4.toLong.toInt))

extension (h: i4.Host)
  /** The world host; an IDN arrives as its A-labels, its case folded. */
  def toWorld: Either[Domain.Error | IP4S.Error.Zoned, Host] = h match
    case ip: i4.IpAddress => plain(ip)
    case n: i4.Hostname   => Domain.parse(n.toString)
    case n: i4.IDN        => Domain.parse(n.hostname.toString)

extension (n: Network) def toIp4s: i4.Cidr[i4.IpAddress] = i4.Cidr(n.address.toIp4s, n.length)

extension (a: Assignment)
  /** The ip4s CIDR an interface's address is, its host bits kept as ip4s keeps them. */
  def toIp4s: i4.Cidr[i4.IpAddress] = i4.Cidr(a.ip.toIp4s, a.length)

extension (c: i4.Cidr[i4.IpAddress])
  /** The network this CIDR names, its host bits refused: a route, a name constraint, an allow list.
    * ip4s holds a network and an interface's address alike, so the caller names which it reads.
    */
  def toNetwork: Either[IP4S.Error.Zoned | Network.Error.Length | Network.Error.Host, Network] =
    plain(c.address).flatMap[IP4S.Error.Zoned | Network.Error.Length | Network.Error.Host, Network](ip => Network.of(ip, c.prefixBits))

  /** The interface address this CIDR is, its host bits kept whether or not any is set
    * (`2001:db8::1/128`, `10.0.0.0/31`).
    */
  def toAssignment: Either[IP4S.Error.Zoned | Network.Error.Length, Assignment] =
    plain(c.address).flatMap[IP4S.Error.Zoned | Network.Error.Length, Assignment](ip => Assignment.of(ip, c.prefixBits))
end extension
