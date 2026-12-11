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

import munit.FunSuite

import boilerplate.Bytes
import boilerplate.Slice

class MACSuite extends FunSuite:

  test("the IEEE, colon and bare forms read in either case; the IEEE form is the value"):
    Vector("00-00-5E-00-53-01", "00:00:5e:00:53:01", "00005E005301", "00-00-5e-00-53-01")
      .foreach(text => assertEquals(MAC.parse(text).map(_.value), Right("00-00-5E-00-53-01"), text))
    assertEquals(MAC.parse("00-00-5E-00-53-01").flatMap(m => MAC.parse(m.value)), MAC.parse("00-00-5E-00-53-01"))

  test("a mixed separator, a non-hex digit, a short form and a dotted form are refused at their place"):
    assertEquals(MAC.parse("00-00-5E:00-53-01"), Left(MAC.Error.Form(8)))
    assertEquals(MAC.parse("00-00-5G-00-53-01"), Left(MAC.Error.Form(7)))
    assertEquals(MAC.parse("00-00-5E-00-53"), Left(MAC.Error.Form(0)))
    assertEquals(MAC.parse("0000.5e00.5301"), Left(MAC.Error.Form(0)))
    assertEquals(MAC.parse("00.00.5E.00.53.01"), Left(MAC.Error.Form(2)))

  test("RFC 9542's documentation values: the unicast block individual, the multicast block a group"):
    assertEquals(MAC.parse("00-00-5E-00-53-FF").map(m => (m.group, m.local)), Right((false, false)))
    assertEquals(MAC.parse("01-00-5E-90-10-00").map(m => (m.group, m.local)), Right((true, false)))
    assertEquals(MAC.parse("02-00-00-00-00-01").map(m => (m.group, m.local)), Right((false, true)))

  test("an interface's six octets read and write first octet first; another length is refused"):
    val bytes = Array[Byte](0, 0, 0x5e, 0, 0x53, 1)
    assertEquals(MAC.of(Slice.of(bytes)).map(_.value), Right("00-00-5E-00-53-01"))
    assertEquals(MAC.of(Slice.of(bytes)).map(_.octets), Right(Bytes(bytes)))

  test("an address read from a lent buffer keeps none of it: the buffer overwritten afterwards changes nothing"):
    val bytes = Array[Byte](0, 0, 0x5e, 0, 0x53, 1)
    val sent = Bytes(bytes.clone())
    val read = MAC.of(Slice.of(bytes))
    java.util.Arrays.fill(bytes, 0xff.toByte)
    assertEquals(read.map(_.value), Right("00-00-5E-00-53-01"))
    assertEquals(read.map(_.octets), Right(sent))

  test("an interface's octets read back as the address, and one address read twice gives equal octets"):
    Vector("00-00-5E-00-53-01", "FF-FF-FF-FF-FF-FF", "00-00-00-00-00-00", "01-00-5E-90-10-00").foreach { text =>
      val m = MAC.parse(text).fold(e => fail(e.getMessage), identity)
      assertEquals(MAC.of(m.octets.toSlice), Right(m), text)
      assertEquals(m.octets, MAC.parse(text).fold(e => fail(e.getMessage), identity).octets, text)
    }
    assertEquals(MAC.of(Slice.of(new Array[Byte](8))), Left(MAC.Error.Length(8)))

  test("addresses order by their 48 bits"):
    val sorted = Vector("FF-FF-FF-FF-FF-FF", "00-00-5E-00-53-01", "01-00-5E-90-10-00")
      .map(t => MAC.parse(t).fold(e => fail(e.toString), identity))
      .sorted
      .map(_.value)
    assertEquals(sorted, Vector("00-00-5E-00-53-01", "01-00-5E-90-10-00", "FF-FF-FF-FF-FF-FF"))
end MACSuite
