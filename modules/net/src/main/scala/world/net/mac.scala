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

/** A MAC address: an IEEE EUI-48, the six octets an IEEE 802 interface is addressed by (RFC 9542
  * s2.1). Its text is the IEEE RA hexadecimal form, `AC-DE-48-23-45-67`, which RFC 9542 writes too.
  */
opaque type MAC = Long

object MAC:
  /** Why a MAC address could not be read. */
  sealed abstract class Error(message: String) extends TypedError(message, None)

  object Error:
    /** Octets that are not six. */
    final case class Length(octets: Int) extends Error("an EUI-48 is six octets")

    /** Text that is not six octets of two hexadecimal digits joined by one separator (`-` or `:`)
      * or written without one; the position is where reading stopped.
      */
    final case class Form(at: Int) extends Error("not six two-digit hexadecimal octets")

  /** The address whose six octets these are, first octet first. */
  def of(octets: Slice[Read]^): Either[Error.Length, MAC] =
    if octets.length != 6 then Left(Error.Length(octets.length))
    else
      // scalafix:off DisableSyntax.var, DisableSyntax.while
      var v = 0L
      var i = 0
      while i < 6 do
        v = (v << 8) | (octets(i) & 0xffL)
        i += 1
      // scalafix:on DisableSyntax.var, DisableSyntax.while
      Right(v)

  /** Reads the IEEE RA form (`AC-DE-48-23-45-67`), the colon form socket tools print
    * (`ac:de:48:23:45:67`) or the bare twelve digits, in either case.
    */
  def parse(text: String): Either[Error.Form, MAC] =
    def digit(c: Char): Int =
      if c >= '0' && c <= '9' then c - '0'
      else if c >= 'a' && c <= 'f' then c - 'a' + 10
      else if c >= 'A' && c <= 'F' then c - 'A' + 10
      else -1
    val step = if text.length == 17 then 3 else if text.length == 12 then 2 else 0
    if step == 0 then Left(Error.Form(0))
    else
      val separator = if step == 3 then text.charAt(2) else ' '
      if step == 3 && separator != '-' && separator != ':' then Left(Error.Form(2))
      else
        // scalafix:off DisableSyntax.var, DisableSyntax.while
        var v = 0L
        var i = 0
        var bad = -1
        while bad < 0 && i < 6 do
          val at = i * step
          val h = digit(text.charAt(at))
          val l = digit(text.charAt(at + 1))
          if h < 0 then bad = at
          else if l < 0 then bad = at + 1
          else if step == 3 && i < 5 && text.charAt(at + 2) != separator then bad = at + 2
          else v = (v << 8) | (h << 4 | l)
          i += 1
        // scalafix:on DisableSyntax.var, DisableSyntax.while
        if bad >= 0 then Left(Error.Form(bad)) else Right(v)
      end if
    end if
  end parse

  extension (m: MAC)
    /** The text [[MAC.parse]] reads back: the IEEE RA form, `AC-DE-48-23-45-67`. */
    def value: String =
      // A digit table over a StringBuilder: the `f` interpolator links java.util.Formatter, 682 KB
      // in every Native program that prints an interface's address.
      val text = new java.lang.StringBuilder(17)
      // scalafix:off DisableSyntax.var, DisableSyntax.while
      var i = 0
      while i < 6 do
        val octet = ((m >>> (40 - 8 * i)) & 0xff).toInt
        if i > 0 then
          val _ = text.append('-')
        val _ = text.append(MAC.hex.charAt(octet >>> 4)).append(MAC.hex.charAt(octet & 0xf))
        i += 1
      // scalafix:on DisableSyntax.var, DisableSyntax.while
      text.toString
    end value

    /** The six octets, first octet first. */
    def octets: Bytes =
      Bytes.fill(6) { out =>
        out.writeBE[Int](0, (m >>> 16).toInt)
        out.writeBE[Short](4, m.toShort)
      }

    /** Whether the address names a group (multicast or broadcast) rather than one interface: the I/G
      * bit, RFC 9542's M bit.
      */
    def group: Boolean = ((m >>> 40) & 0x01L) != 0

    /** Whether the address is locally administered rather than assigned under an IEEE registry: the
      * U/L bit, RFC 9542's X bit.
      */
    def local: Boolean = ((m >>> 40) & 0x02L) != 0
  end extension

  private val hex = "0123456789ABCDEF"

  given codec: ValueCodec.Aux[MAC, Error.Form] = ValueCodec(parse, m => value(m))

  given equality: CanEqual[MAC, MAC] = CanEqual.derived

  /** Personal: an identifier a person's device carries (GDPR recital 30). */
  given classified: Classified[MAC] = Classified(Classification.personal())

  given ordering: Ordering[MAC] = Ordering.Long
end MAC
