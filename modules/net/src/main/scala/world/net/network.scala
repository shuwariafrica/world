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

/** A network: the addresses that share the leading `length` bits of `address` (RFC 4632's CIDR for
  * IPv4, RFC 4291 s2.3's prefix for IPv6), held with its host bits zero, so two spellings of one
  * network are one value. What a name constraint, an allow list or a special-purpose block denotes;
  * an interface's address on its network is an [[Assignment]].
  */
final class Network private (val address: IP, val length: Int):
  /** Whether `ip` lies in this network: the same family and the same leading bits. An IPv4 address
    * is not in an IPv6 network, its mapped form included (RFC 5280 s4.2.1.10 compares within a
    * family).
    */
  def contains(ip: IP): Boolean =
    val w = Network.width(ip.family)
    ip.family == address.family
    && (ip.high & ~Network.hostHigh(length, w)) == address.high && (ip.low & ~Network.hostLow(length, w)) == address.low

  /** Whether `other` lies wholly inside this network. */
  def contains(other: Network): Boolean = other.length >= length && contains(other.address)

  /** The last address of the network: every host bit set. */
  def last: IP =
    val w = Network.width(address.family)
    if address.family == IP.Family.V4 then IP.v4((address.low | Network.hostLow(length, w)).toInt)
    else IP.v6(address.high | Network.hostHigh(length, w), address.low | Network.hostLow(length, w))

  /** The text [[Network.parse]] reads back: `10.0.0.0/8`, `2001:db8::/32`. */
  def value: String = s"${address.value}/$length"

  override def equals(other: Any): Boolean = other match
    case n: Network => n.address == address && n.length == length
    case _          => false
  override def hashCode: Int = address.hashCode * 31 + length
  override def toString: String = value
end Network

object Network:
  /** Why a network could not be formed or read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** A prefix length outside 0 to 32 for IPv4 or 0 to 128 for IPv6. */
    case object Length extends Error("a prefix length outside the address's width")
    type Length = Length.type

    /** Host bits set: the text names an address on the network, which an [[Assignment]] holds;
      * `ip.network(length)` is the network containing it.
      */
    case object Host extends Error("host bits set below the prefix")
    type Host = Host.type

    /** A mask whose ones are not contiguous from the left (RFC 4632 s5.1; RFC 5280 gives such a mask
      * no meaning).
      */
    case object Mask extends Error("a mask whose ones are not contiguous from the left")
    type Mask = Mask.type

    /** An address and a mask of different families. */
    case object Family extends Error("an address and a mask of different families")
    type Family = Family.type

    /** Not `address/length` with the length one to three ASCII digits; the position is where reading
      * stopped.
      */
    final case class Form(at: Int) extends Error("not address/length")
  end Error

  private[net] def width(f: IP.Family): Int = if f == IP.Family.V4 then 32 else 128

  // The host bits of a prefix `length` in an address of `width` bits, as two functions rather than
  // a pair: a tuple boxes both halves, and `contains` runs for every address an allow list screens.
  // An IPv4 address lives in the low 32 bits of `low`.
  private[net] def hostHigh(length: Int, width: Int): Long =
    val host = width - length
    if host <= 64 then 0L else ones(host - 64)
  private[net] def hostLow(length: Int, width: Int): Long =
    val host = width - length
    if host <= 64 then ones(host) else -1L
  private def ones(n: Int): Long = if n >= 64 then -1L else (1L << n) - 1

  // The network of `length` bits containing `ip`, its host bits cleared; `length` is in range.
  private[net] def containing(ip: IP, length: Int): Network =
    val w = width(ip.family)
    val l = ip.low & ~hostLow(length, w)
    Network(if ip.family == IP.Family.V4 then IP.v4(l.toInt) else IP.v6(ip.high & ~hostHigh(length, w), l), length)

  /** The network of `length` bits at `address`, whose host bits must be zero. */
  def of(address: IP, length: Int): Either[Error.Length | Error.Host, Network] =
    val w = width(address.family)
    if length < 0 || length > w then Left(Error.Length)
    else if (address.high & hostHigh(length, w)) != 0L || (address.low & hostLow(length, w)) != 0L then Left(Error.Host)
    else Right(Network(address, length))

  /** The network a mask states (`255.255.255.0`, or an X.509 name constraint's octets): the length
    * its contiguous ones give, and `base` with its host bits cleared - a constraint whose base keeps
    * host bits denotes the same addresses, as a verifier masking both sides reads it.
    */
  def masked(base: IP, mask: IP): Either[Error.Mask | Error.Family, Network] =
    if base.family != mask.family then Left(Error.Family)
    else prefix(mask).map(containing(base, _))

  /** The prefix length a mask states, where its ones are contiguous from the left. */
  def prefix(mask: IP): Either[Error.Mask, Int] =
    val w = width(mask.family)
    val ones =
      if w == 32 then Integer.numberOfLeadingZeros(~mask.low.toInt)
      else
        val hi = java.lang.Long.numberOfLeadingZeros(~mask.high)
        if hi < 64 then hi else 64 + java.lang.Long.numberOfLeadingZeros(~mask.low)
    val contiguous =
      if w == 32 then mask.high == 0L && mask.low == (~hostLow(ones, w) & 0xffffffffL)
      else mask.high == ~hostHigh(ones, w) && mask.low == ~hostLow(ones, w)
    if contiguous then Right(ones) else Left(Error.Mask)

  /** Reads `address/length` (RFC 4632 s3.1, RFC 4291 s2.3), refusing host bits. */
  def parse(text: String): Either[Error.Form | Error.Length | Error.Host | IP.Error.Text, Network] =
    val slash = text.indexOf('/')
    if slash < 0 then Left(Error.Form(text.length))
    else
      val digits = text.substring(slash + 1)
      if digits.isEmpty || digits.length > 3 || !digits.forall(c => c >= '0' && c <= '9') then Left(Error.Form(slash + 1))
      else
        IP.parse(text.substring(0, slash))
          .flatMap[Error.Form | Error.Length | Error.Host | IP.Error.Text, Network](ip => of(ip, Integer.parseInt(digits)))

  given codec: ValueCodec.Aux[Network, Error.Form | Error.Length | Error.Host | IP.Error.Text] =
    ValueCodec(parse, _.value)

  given equality: CanEqual[Network, Network] = CanEqual.derived

  /** Personal, since a `/32` or `/128` network is one address. */
  given classified: Classified[Network] = Classified(Classification.personal())

  /** By address, then by length: a network before the networks inside it. */
  given ordering: Ordering[Network] = Ordering.by[Network, IP](_.address).orElseBy(_.length)
end Network

/** An address as an interface holds it on its network (`192.168.1.5/24`, RFC 4291 s2.3's "node
  * address and its subnet number"): the host bits are the address's own.
  */
final case class Assignment private (ip: IP, length: Int) derives CanEqual:
  /** The network the address is on. */
  def network: Network = Network.containing(ip, length)

  /** The text [[Assignment.parse]] reads back: `192.168.1.5/24`. */
  def value: String = s"${ip.value}/$length"

object Assignment:
  given classified: Classified[Assignment] = Classified(Classification.personal())

  given codec: ValueCodec.Aux[Assignment, Network.Error.Form | Network.Error.Length | IP.Error.Text] =
    ValueCodec(parse, _.value)

  def of(ip: IP, length: Int): Either[Network.Error.Length, Assignment] =
    if length < 0 || length > Network.width(ip.family) then Left(Network.Error.Length) else Right(Assignment(ip, length))

  /** The address on the network its interface's netmask states. */
  def masked(ip: IP, mask: IP): Either[Network.Error.Mask | Network.Error.Family, Assignment] =
    if ip.family != mask.family then Left(Network.Error.Family) else Network.prefix(mask).map(Assignment(ip, _))

  /** Reads `address/length`, keeping the host bits. */
  def parse(text: String): Either[Network.Error.Form | Network.Error.Length | IP.Error.Text, Assignment] =
    val slash = text.indexOf('/')
    if slash < 0 then Left(Network.Error.Form(text.length))
    else
      val digits = text.substring(slash + 1)
      if digits.isEmpty || digits.length > 3 || !digits.forall(c => c >= '0' && c <= '9') then Left(Network.Error.Form(slash + 1))
      else
        IP.parse(text.substring(0, slash))
          .flatMap[Network.Error.Form | Network.Error.Length | IP.Error.Text, Assignment](ip => of(ip, Integer.parseInt(digits)))
end Assignment

extension (ip: IP)
  /** The network of `length` bits containing this address: its host bits cleared. */
  def network(length: Int): Either[Network.Error.Length, Network] =
    if length < 0 || length > Network.width(ip.family) then Left(Network.Error.Length)
    else Right(Network.containing(ip, length))
