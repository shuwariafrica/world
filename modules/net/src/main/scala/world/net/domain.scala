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

import scala.reflect.TypeTest

import world.Classification
import world.Classified

import boilerplate.TypedError
import boilerplate.ValueCodec

/** A domain name as hosts, resolvers and certificates write it: dot-separated LDH labels (RFC 1123
  * s2.1), internationalised labels in their A-label form (RFC 5890 s2.3.2.1), held in ASCII lower
  * case so one name is one value. A trailing root dot is kept - in a URI host it makes another host,
  * and to a resolver an absolute name - and [[Domain.relative]] drops it.
  *
  * A U-label, a label with at least one non-ASCII character, is refused: this form holds an internationalised label as
  * its A-label, such as `xn--bcher-kva`.
  */
opaque type Domain = String

object Domain:
  /** Why a domain could not be read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** No name: empty, or the root alone. */
    case object Empty extends Error("no domain name")
    type Empty = Empty.type

    /** A label, starting here, that is empty, longer than 63 octets, or begins or ends with a
      * hyphen.
      */
    final case class Label(at: Int) extends Error("a label outside one to 63 letters, digits and inner hyphens")

    /** A character outside letters, digits, hyphen and dot, here. */
    final case class Character(at: Int) extends Error("a character outside the host-name alphabet")

    /** A non-ASCII character, here: this form holds a U-label as its A-label. */
    final case class Unicode(at: Int) extends Error("a U-label, which this form holds as its A-label")

    /** An `xn--` label, starting here, that is not an A-label: its Punycode does not decode to
      * non-ASCII text that encodes back to the same label (RFC 5890 s2.3.2.1).
      */
    final case class Punycode(at: Int) extends Error("an xn-- label that is not an A-label")

    /** The name exceeds 253 octets, its root dot apart (RFC 1035 s2.3.4 in presentation form). */
    case object Length extends Error("a name over 253 octets")
    type Length = Length.type

    /** The last label is all digits: the text is an IPv4 literal or neither, never a host name
      * (RFC 1123 s2.1).
      */
    case object Numeric extends Error("a last label of digits alone")
    type Numeric = Numeric.type
  end Error

  /** Reads a domain name, folding ASCII case; a trailing root dot is kept. */
  def parse(text: String): Either[Error, Domain] =
    val body = if text.endsWith(".") then text.substring(0, text.length - 1) else text
    if body.isEmpty then Left(Error.Empty)
    else if body.length > 253 then Left(Error.Length)
    else
      val lowered = new java.lang.StringBuilder(text.length)
      // scalafix:off DisableSyntax.var, DisableSyntax.while
      var i = 0
      var bad: Option[Error] = None
      while bad.isEmpty && i < text.length do
        val c = text.charAt(i)
        if c > 127 then bad = Some(Error.Unicode(i))
        else if (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '.' then
          val _ = lowered.append(c)
        else if c >= 'A' && c <= 'Z' then
          val _ = lowered.append((c + 32).toChar)
        else bad = Some(Error.Character(i))
        i += 1
      // scalafix:on DisableSyntax.var, DisableSyntax.while
      bad match
        case Some(e) => Left(e)
        case None    =>
          val name = lowered.toString
          val lower = if text.endsWith(".") then name.substring(0, name.length - 1) else name
          // scalafix:off DisableSyntax.var, DisableSyntax.while
          var start = 0
          var labelBad: Option[Error] = None
          var last = ""
          while labelBad.isEmpty && start <= lower.length do
            val end =
              val k = lower.indexOf('.', start); if k < 0 then lower.length else k
            val label = lower.substring(start, end)
            if label.isEmpty || label.length > 63 || label.startsWith("-") || label.endsWith("-") then labelBad = Some(Error.Label(start))
            else if label.startsWith("xn--") && !punycode.alabel(label.substring(4)) then labelBad = Some(Error.Punycode(start))
            last = label
            start = end + 1
          // scalafix:on DisableSyntax.var, DisableSyntax.while
          labelBad match
            case Some(e) => Left(e)
            case None    => if last.forall(c => c >= '0' && c <= '9') then Left(Error.Numeric) else Right(name)
      end match
    end if
  end parse

  // A name read from a substring reports its position in the caller's text.
  private[net] def shifted(e: Error, by: Int): Error = e match
    case Error.Label(at)     => Error.Label(at + by)
    case Error.Character(at) => Error.Character(at + by)
    case Error.Unicode(at)   => Error.Unicode(at + by)
    case Error.Punycode(at)  => Error.Punycode(at + by)
    case other               => other

  extension (d: Domain)
    /** The text [[Domain.parse]] reads back: lower case, A-labels, any root dot kept. */
    def value: String = d

    /** Whether the name ends in the root dot. */
    def absolute: Boolean = d.endsWith(".")

    /** The name without a root dot. */
    def relative: Domain = if d.endsWith(".") then d.substring(0, d.length - 1) else d

    /** The labels, left to right, the root dot apart. */
    def labels: ::[String] = world.ascii.fields(d.relative, '.')

    /** Whether any label is an A-label, so a person reads the name through its U-labels. */
    def internationalised: Boolean = d.startsWith("xn--") || d.contains(".xn--")

    /** Whether this name is `parent` or lies under it, label for label (`mail.example.com` within
      * `example.com`, never `badexample.com`), root dots apart and with no public-suffix list.
      */
    def within(parent: Domain): Boolean =
      val n = d.relative
      val p = parent.relative
      n == p || (n.length > p.length && n.endsWith(p) && n.charAt(n.length - p.length - 1) == '.')
  end extension

  given codec: ValueCodec.Aux[Domain, Error] = ValueCodec(parse, d => d)

  /** A host's text both ways: its URI form, which [[Host.parse]] reads back. */
  given hostCodec: ValueCodec.Aux[Host, Host.Refusal] = ValueCodec(Host.parse, h => uri(h))

  given equality: CanEqual[Domain, Domain] = CanEqual.derived

  given ordering: Ordering[Domain] = Ordering.String

  // A host's members live here because an alias has no companion of its own: a host's implicit
  // scope is its members' companions.

  /** A domain is every host that is not an address, so the test is exact. */
  given test: TypeTest[Host, Domain] = new TypeTest[Host, Domain]:
    def unapply(h: Host): Option[h.type & Domain] = h match
      case _: IP => None
      case d     => Some(d.asInstanceOf[h.type & Domain]) // scalafix:ok DisableSyntax.asInstanceOf

  given hostEquality: CanEqual[Host, Host] = CanEqual.derived

  given classified: Classified[Domain] = Classified(Classification.None)

  /** Personal, since a host may be an address. */
  given hostClassified: Classified[Host] = Classified(Classification.personal())

  extension (h: Host)
    /** The host as a URI writes it (RFC 3986 s3.2.2): an IPv6 address in brackets, anything else as
      * its value.
      */
    def uri: String = h match
      case ip: IP    => if ip.family == IP.Family.V6 then s"[${ip.value}]" else ip.value
      case d: Domain => d.value
end Domain

// RFC 3492 Bootstring with the Punycode parameters: an `xn--` label is accepted only when it decodes
// and re-encodes to itself (RFC 5890's symmetry). Code points live in an `Array[Int]` and text in a
// StringBuilder: `Domain.parse` reaches this for every name it reads, and the generic collections
// would link into every Native program that reads a host.
// scalafix:off DisableSyntax.var, DisableSyntax.while
private object punycode:
  private val base = 36
  private val tmin = 1
  private val tmax = 26
  private val skew = 38
  private val damp = 700
  private val initialBias = 72
  private val initialN = 128

  private def adapt(delta0: Int, points: Int, first: Boolean): Int =
    var delta = if first then delta0 / damp else delta0 / 2
    delta += delta / points
    var k = 0
    while delta > (base - tmin) * tmax / 2 do
      delta /= base - tmin
      k += base
    k + (base - tmin + 1) * delta / (delta + skew)

  private def digitOf(c: Char): Int =
    if c >= 'a' && c <= 'z' then c - 'a' else if c >= '0' && c <= '9' then c - '0' + 26 else -1
  private def digit(d: Int): Char = if d < 26 then ('a' + d).toChar else ('0' + d - 26).toChar

  // The code points `encoded` decodes to, or None where it is not valid Punycode.
  def decode(encoded: String): Option[Array[Int]] =
    val delim = encoded.lastIndexOf('-')
    // Each code point takes at least one character: the basic ones before the delimiter, and each
    // inserted one at least one digit after it.
    val out = new Array[Int](encoded.length)
    var len = 0
    var ok = true
    var pos = 0
    while ok && pos < delim do
      val c = encoded.charAt(pos)
      if c > 127 then ok = false
      else
        out(len) = c.toInt; len += 1
      pos += 1
    var n = initialN
    var i = 0
    var bias = initialBias
    pos = if delim < 0 then 0 else delim + 1
    while ok && pos < encoded.length do
      val oldi = i
      var w = 1
      var k = base
      var done = false
      while ok && !done do
        if pos >= encoded.length then ok = false
        else
          val dgt = digitOf(encoded.charAt(pos))
          pos += 1
          if dgt < 0 || dgt > (Int.MaxValue - i) / w then ok = false
          else
            i += dgt * w
            val t = if k <= bias then tmin else if k >= bias + tmax then tmax else k - bias
            if dgt < t then done = true
            else if w > Int.MaxValue / (base - t) then ok = false
            else
              w *= base - t
              k += base
      end while
      if ok then
        bias = adapt(i - oldi, len + 1, oldi == 0)
        if i / (len + 1) > Int.MaxValue - n then ok = false
        else
          n += i / (len + 1)
          i %= len + 1
          if n > 0x10ffff || (n >= 0xd800 && n <= 0xdfff) || len >= out.length then ok = false
          else
            System.arraycopy(out, i, out, i + 1, len - i)
            out(i) = n
            len += 1
            i += 1
      end if
    end while
    if ok then Some(java.util.Arrays.copyOf(out, len)) else None
  end decode

  def encode(points: Array[Int]): String =
    val out = new java.lang.StringBuilder
    var b = 0
    var p = 0
    while p < points.length do
      if points(p) < initialN then
        val _ = out.append(points(p).toChar)
        b += 1
      p += 1
    if b > 0 then
      val _ = out.append('-')
    var n = initialN
    var delta = 0
    var bias = initialBias
    var h = b
    while h < points.length do
      var m = Int.MaxValue
      p = 0
      while p < points.length do
        if points(p) >= n && points(p) < m then m = points(p)
        p += 1
      delta += (m - n) * (h + 1)
      n = m
      p = 0
      while p < points.length do
        val cp = points(p)
        if cp < n then delta += 1
        else if cp == n then
          var q = delta
          var k = base
          var done = false
          while !done do
            val t = if k <= bias then tmin else if k >= bias + tmax then tmax else k - bias
            if q < t then done = true
            else
              val _ = out.append(digit(t + (q - t) % (base - t)))
              q = (q - t) / (base - t)
              k += base
          val _ = out.append(digit(q))
          bias = adapt(delta, h + 1, h == b)
          delta = 0
          h += 1
        end if
        p += 1
      end while
      delta += 1
      n += 1
    end while
    out.toString
  end encode

  // Whether `rest`, the label after `xn--`, is an A-label's Punycode: it decodes to text with a
  // non-ASCII code point, and that text encodes back to `rest`.
  def alabel(rest: String): Boolean =
    decode(rest).exists(points => points.exists(_ > 127) && encode(points) == rest)
end punycode
// scalafix:on DisableSyntax.var, DisableSyntax.while
