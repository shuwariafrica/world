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

// The byte door takes a lent view (`Slice[Read]^`) and keeps no reference to it once it returns. Capture
// checking refuses a field typed to hold the view; it does not see one kept in a Java container or an
// effect value, and the door keeps it in neither.
import scala.language.experimental.captureChecking

import world.Classification
import world.Classified

import boilerplate.Bytes
import boilerplate.Read
import boilerplate.Slice
import boilerplate.TypedError
import boilerplate.ValueCodec

/** An Internet Protocol address: the 32 bits of RFC 791 or the 128 bits of RFC 4291, compared by
  * value. An IPv4 address and its IPv4-mapped IPv6 form are different values, as they are on the
  * wire and in a certificate; [[mapped]] and [[unmapped]] move between them.
  *
  * The zone that qualifies a link-local IPv6 address on one node (RFC 4007) is not part of the
  * address: a [[Scoped]] address carries it, and so does a [[SocketAddress]].
  */
final class IP private (
  /** The high 64 bits of an IPv6 address; zero for IPv4. */
  val high: Long,
  /** The low 64 bits of an IPv6 address, or the IPv4 address in the low 32 bits. */
  val low: Long,
  private val v6: Boolean
):

  def family: IP.Family = if v6 then IP.Family.V6 else IP.Family.V4

  /** The address in network order: 4 octets for IPv4, 16 for IPv6. */
  def octets: Bytes =
    if v6 then
      Bytes.fill(16) { out =>
        out.writeBE[Long](0, high)
        out.writeBE[Long](8, low)
      }
    else Bytes.fill(4)(_.writeBE[Int](0, low.toInt))

  /** The text [[IP.parse]] reads back: dotted decimal for IPv4, RFC 5952's canonical form for IPv6,
    * with an IPv4-mapped address in its mixed form (`::ffff:192.0.2.1`).
    */
  def value: String = if !v6 then IP.dotted(low.toInt) else IP.rfc5952(high, low)

  // The class tests read an IPv4-mapped address as the IPv4 address it reaches: a guard asks where
  // `::ffff:127.0.0.1` connects, and it connects to loopback.
  private def four: Boolean = !v6 || (high == 0L && (low >>> 32) == 0xffffL)
  private def bits4: Long = low & 0xffffffffL

  /** Whether this is the unspecified address, `0.0.0.0` or `::` (RFC 1122 s3.2.1.3, RFC 4291
    * s2.5.2). Like every class test here, it answers an IPv4-mapped address (`::ffff:0.0.0.0`) as
    * the IPv4 address it reaches; equality still holds the two forms apart.
    */
  def unspecified: Boolean = if four then bits4 == 0L else high == 0L && low == 0L

  /** Whether this is a loopback address: `127.0.0.0/8` (RFC 1122 s3.2.1.3) or `::1` (RFC 4291
    * s2.5.3).
    */
  def loopback: Boolean = if four then (bits4 >>> 24) == 127L else high == 0L && low == 1L

  /** Whether this is a multicast group: `224.0.0.0/4` (RFC 5771) or `ff00::/8` (RFC 4291 s2.7). */
  def multicast: Boolean = if four then (bits4 >>> 28) == 0xeL else (high >>> 56) == 0xffL

  /** Whether this is a link-local unicast address: `169.254.0.0/16` (RFC 3927) or `fe80::/10` (RFC
    * 4291 s2.5.6).
    */
  def linkLocal: Boolean = if four then (bits4 >>> 16) == 0xa9feL else (high >>> 54) == 0x3faL

  /** Whether this address is for use within a site and never routed globally: RFC 1918's three
    * private-use blocks, or RFC 4193's unique-local `fc00::/7`.
    */
  def privateUse: Boolean =
    if four then (bits4 >>> 24) == 10L || (bits4 >>> 20) == 0xac1L || (bits4 >>> 16) == 0xc0a8L
    else (high >>> 57) == 0x7eL

  /** Whether this address is reserved for documentation: `192.0.2.0/24`, `198.51.100.0/24` and
    * `203.0.113.0/24` (RFC 5737), `2001:db8::/32` (RFC 3849) or `3fff::/20` (RFC 9637).
    */
  def documentation: Boolean =
    if four then
      val net = bits4 >>> 8
      net == 0xc00002L || net == 0xc63364L || net == 0xcb0071L
    else (high >>> 32) == 0x20010db8L || (high >>> 44) == 0x3fff0L

  /** This address as IPv6: an IPv4 address becomes its IPv4-mapped form (`::ffff:0:0/96`). */
  def mapped: IP = if v6 then this else IP(0L, 0xffff00000000L | low, true)

  /** This address as IPv4 where it is IPv4-mapped; any other address is returned as it is. */
  def unmapped: IP = if v6 && high == 0L && (low >>> 32) == 0xffffL then IP(0L, low & 0xffffffffL, false) else this

  override def equals(other: Any): Boolean = other match
    case o: IP => o.v6 == v6 && o.high == high && o.low == low
    case _     => false
  override def hashCode: Int =
    (java.lang.Long.hashCode(high) * 31 + java.lang.Long.hashCode(low)) * 31 + (if v6 then 1 else 0)
  override def toString: String = value
end IP

object IP:
  enum Family derives CanEqual:
    case V4, V6

  /** Why an address could not be read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** What reading an address's text can refuse. */
    sealed trait Text extends Error

    /** What the address grammar itself refuses, wherever the text came from. */
    sealed trait Form extends Text

    case object Empty extends Error("no address"), Text
    type Empty = Empty.type

    /** A character the address grammar does not admit, at this position. */
    final case class Character(at: Int) extends Error("a character outside the address grammar"), Form

    /** A zone (`%`), at this position, where a plain address is read: [[Scoped.parse]] reads an
      * address with its zone.
      */
    final case class Zoned(at: Int) extends Error("a zone where a plain address is read"), Text

    /** An IPv4 octet, starting here, that is empty, over 255 or written with a leading zero. */
    final case class Octet(at: Int) extends Error("a decimal octet outside 0 to 255 or with a leading zero"), Form

    /** An IPv6 group, starting here, that is empty or longer than four hexadecimal digits. */
    final case class Group(at: Int) extends Error("a group outside one to four hexadecimal digits"), Form

    /** A second `::`, here. */
    final case class Compression(at: Int) extends Error("more than one ::"), Form

    /** An embedded IPv4 address, here, anywhere but the end of an IPv6 address. */
    final case class Embedded(at: Int) extends Error("an embedded IPv4 address before the last group"), Form

    /** Not four octets, or not eight groups once `::` is expanded. */
    case object Count extends Error("not four octets or eight groups"), Form
    type Count = Count.type

    /** Octets that are neither 4 nor 16. */
    final case class Length(octets: Int) extends Error("an address is 4 or 16 octets")
  end Error

  /** The IPv4 address whose 32 bits are `bits`, as `sin_addr` holds them after `ntohl`. */
  def v4(bits: Int): IP = IP(0L, bits.toLong & 0xffffffffL, false)

  /** The IPv6 address whose high and low 64 bits these are, most significant first. */
  def v6(high: Long, low: Long): IP = IP(high, low, true)

  /** The address whose octets these are, in network order: 4 for IPv4, 16 for IPv6. */
  def of(octets: Slice[Read]^): Either[Error.Length, IP] =
    def long(at: Int): Long =
      // scalafix:off DisableSyntax.var, DisableSyntax.while
      var v = 0L
      var i = 0
      while i < 8 do
        v = (v << 8) | (octets(at + i) & 0xffL)
        i += 1
      // scalafix:on DisableSyntax.var, DisableSyntax.while
      v
    if octets.length == 4 then
      Right(v4(((octets(0) & 0xff) << 24) | ((octets(1) & 0xff) << 16) | ((octets(2) & 0xff) << 8) | (octets(3) & 0xff)))
    else if octets.length == 16 then Right(v6(long(0), long(8)))
    else Left(Error.Length(octets.length))
  end of

  /** Reads an address strictly: IPv4 as RFC 3986's four decimal octets with no leading zero (never
    * the octal, hexadecimal or short forms libc admits, RFC 6943 s3.1.1), IPv6 as RFC 4291 s2.2 in
    * any of its forms. No surrounding space, sign, bracket or zone is read.
    */
  def parse(text: String): Either[Error.Text, IP] =
    if text.isEmpty then Left(Error.Empty) else address(text)

  // A non-empty text, as a host or an endpoint hands it on: the first fault is refused, a zone by
  // its own arm.
  private[net] def address(text: String): Either[Error.Zoned | Error.Form, IP] =
    // scalafix:off DisableSyntax.var, DisableSyntax.while
    var i = 0
    var colon = false
    var bad = -1
    var zone = -1
    while i < text.length && bad < 0 && zone < 0 do
      val c = text.charAt(i)
      if c == '%' then zone = i
      else if c == ':' then colon = true
      else if !(c == '.' || hex(c)) then bad = i
      i += 1
    // scalafix:on DisableSyntax.var, DisableSyntax.while
    if zone >= 0 then Left(Error.Zoned(zone))
    else if bad >= 0 then Left(Error.Character(bad))
    else if colon then parse6(text, 0, text.length)
    else parse4(text, 0, text.length).map(v4)
  end address

  // A non-empty text with its zone split off, as `Scoped.parse` hands it on: a `%` left in it is
  // outside the grammar.
  private[net] def grammar(text: String): Either[Error.Form, IP] =
    address(text) match
      case Left(Error.Zoned(at)) => Left(Error.Character(at))
      case Left(f: Error.Form)   => Left(f)
      case Right(ip)             => Right(ip)

  // A member read from a substring reports its position in the caller's text.
  private[net] def shifted(e: Error.Form, by: Int): Error.Form = e match
    case Error.Character(at)   => Error.Character(at + by)
    case Error.Octet(at)       => Error.Octet(at + by)
    case Error.Group(at)       => Error.Group(at + by)
    case Error.Compression(at) => Error.Compression(at + by)
    case Error.Embedded(at)    => Error.Embedded(at + by)
    case Error.Count           => Error.Count

  @scala.annotation.targetName("shiftedZoned")
  private[net] def shifted(e: Error.Zoned | Error.Form, by: Int): Error.Zoned | Error.Form = e match
    case Error.Zoned(at) => Error.Zoned(at + by)
    case f: Error.Form   => shifted(f, by)

  private[net] def hex(c: Char): Boolean = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F')
  private def hexValue(c: Char): Int = if c <= '9' then c - '0' else (c | 0x20) - 'a' + 10

  // RFC 3986's IPv4address over [from, until): four dec-octets, no leading zero.
  private[net] def parse4(s: String, from: Int, until: Int): Either[Error.Form, Int] =
    // scalafix:off DisableSyntax.var, DisableSyntax.while
    var i = from
    var part = 0
    var bits = 0
    var refusal: Option[Error.Form] = None
    while refusal.isEmpty && part < 4 do
      val start = i
      var v = 0
      while i < until && s.charAt(i) >= '0' && s.charAt(i) <= '9' do
        v = if v > 255 then v else v * 10 + (s.charAt(i) - '0')
        i += 1
      val n = i - start
      if n == 0 then refusal = Some(if i < until && s.charAt(i) != '.' then Error.Character(i) else Error.Octet(start))
      else if n > 3 || v > 255 || (n > 1 && s.charAt(start) == '0') then refusal = Some(Error.Octet(start))
      else
        bits = (bits << 8) | v
        part += 1
        if part < 4 then
          if i >= until then refusal = Some(Error.Count)
          else if s.charAt(i) == '.' then i += 1
          else refusal = Some(Error.Character(i))
    end while
    // scalafix:on DisableSyntax.var, DisableSyntax.while
    refusal match
      case Some(r)           => Left(r)
      case None if i < until => Left(if s.charAt(i) == '.' then Error.Count else Error.Character(i))
      case None              => Right(bits)
  end parse4

  // RFC 4291 s2.2 over [from, until): each side of a `::` read into eight groups, with positions.
  private[net] def parse6(s: String, from: Int, until: Int): Either[Error.Form, IP] =
    val first = s.indexOf("::", from)
    val compressed = first >= 0 && first < until
    val second = if compressed then s.indexOf("::", first + 1) else -1
    if second >= 0 && second < until then Left(Error.Compression(second))
    else
      val groups = new Array[Int](8)
      // Reads one side into `groups` from `slot`, returning the count read or a refusal.
      def side(a: Int, b: Int, slot: Int, last: Boolean): Either[Error.Form, Int] =
        if a == b then Right(0)
        else
          // scalafix:off DisableSyntax.var, DisableSyntax.while
          var i = a
          var n = 0
          var refusal: Option[Error.Form] = None
          while refusal.isEmpty && i <= b do
            var j = i
            while j < b && s.charAt(j) != ':' do j += 1
            val item = j - i
            var dot = i
            while dot < j && s.charAt(dot) != '.' do dot += 1
            if dot < j then
              if !(last && j == b) then refusal = Some(Error.Embedded(i))
              else if slot + n + 2 > 8 then refusal = Some(Error.Count)
              else
                parse4(s, i, j) match
                  case Left(r)     => refusal = Some(r)
                  case Right(bits) =>
                    groups(slot + n) = bits >>> 16
                    groups(slot + n + 1) = bits & 0xffff
                    n += 2
            else if item == 0 || item > 4 then refusal = Some(Error.Group(i))
            else if slot + n >= 8 then refusal = Some(Error.Count)
            else
              var v = 0
              var k = i
              while k < j do
                v = (v << 4) | hexValue(s.charAt(k))
                k += 1
              groups(slot + n) = v
              n += 1
            end if
            i = j + 1
          end while
          // scalafix:on DisableSyntax.var, DisableSyntax.while
          refusal.toLeft(n)
      val read: Either[Error.Form, Unit] =
        if !compressed then side(from, until, 0, last = true).flatMap(n => if n == 8 then Right(()) else Left(Error.Count))
        else
          val head = new Array[Int](8)
          for
            h <- side(from, first, 0, last = false)
            _ = System.arraycopy(groups, 0, head, 0, h)
            _ = java.util.Arrays.fill(groups, 0)
            t <- side(first + 2, until, 0, last = true)
            _ <- if h + t <= 7 then Right(()) else Left(Error.Count)
          yield
            val tail = java.util.Arrays.copyOf(groups, t)
            java.util.Arrays.fill(groups, 0)
            System.arraycopy(head, 0, groups, 0, h)
            System.arraycopy(tail, 0, groups, 8 - t, t)
      read.map { _ =>
        // scalafix:off DisableSyntax.var, DisableSyntax.while
        var hi = 0L
        var lo = 0L
        var g = 0
        while g < 4 do
          hi = (hi << 16) | groups(g).toLong
          lo = (lo << 16) | groups(g + 4).toLong
          g += 1
        // scalafix:on DisableSyntax.var, DisableSyntax.while
        v6(hi, lo)
      }
    end if
  end parse6

  private[net] def dotted(bits: Int): String =
    s"${(bits >>> 24) & 0xff}.${(bits >>> 16) & 0xff}.${(bits >>> 8) & 0xff}.${bits & 0xff}"

  // RFC 5952 s4, with s5's mixed form for the IPv4-mapped block. Over a StringBuilder: the generic
  // collections' text path (`map`, `mkString`) cost every Native program rendering an address 728 KB.
  private[net] def rfc5952(high: Long, low: Long): String =
    if high == 0L && (low >>> 32) == 0xffffL then "::ffff:" + dotted(low.toInt)
    else
      def group(i: Int): Int = (((if i < 4 then high else low) >>> (48 - 16 * (i % 4))) & 0xffff).toInt
      // scalafix:off DisableSyntax.var, DisableSyntax.while
      var best = -1
      var bestLen = 0
      var i = 0
      while i < 8 do
        if group(i) == 0 then
          var j = i
          while j < 8 && group(j) == 0 do j += 1
          if j - i > bestLen then
            best = i; bestLen = j - i
          i = j
        else i += 1
      if bestLen < 2 then
        best = -1; bestLen = 0
      val text = new java.lang.StringBuilder(39)
      i = 0
      while i < 8 do
        if i == best then
          val _ = text.append("::")
          i += bestLen
        else
          if i > 0 && i != best + bestLen then
            val _ = text.append(':')
          val _ = text.append(Integer.toHexString(group(i)))
          i += 1
      // scalafix:on DisableSyntax.var, DisableSyntax.while
      text.toString

  given codec: ValueCodec.Aux[IP, Error.Text] = ValueCodec(parse, _.value)

  given equality: CanEqual[IP, IP] = CanEqual.derived

  /** Personal: an address is an online identifier (GDPR recital 30), personal data to a holder
    * with the means to identify the person behind it (CJEU C-582/14 Breyer).
    */
  given classified: Classified[IP] = Classified(Classification.personal())

  /** IPv4 before IPv6, then by value as an unsigned number. */
  given ordering: Ordering[IP] = (a, b) =>
    if a.family == b.family then
      val h = java.lang.Long.compareUnsigned(a.high, b.high)
      if h != 0 then h else java.lang.Long.compareUnsigned(a.low, b.low)
    else if a.family == Family.V4 then -1
    else 1
end IP
