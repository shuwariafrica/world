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

class IPSuite extends FunSuite:

  private def ip(text: String): IP = IP.parse(text).fold(e => fail(s"$text: ${e.getMessage}"), identity)

  test("an IPv6 address is written in RFC 5952's canonical form, as inet_ntop writes it"):
    val written = Vector
      (
        "2001:db8:0:0:1:0:0:1" -> "2001:db8::1:0:0:1",
        "2001:0:0:1:0:0:0:1" -> "2001:0:0:1::1",
        "2001:db8:0:1:1:1:1:1" -> "2001:db8:0:1:1:1:1:1",
        "0:0:0:0:0:0:0:0" -> "::",
        "1:0:0:0:0:0:0:0" -> "1::",
        "2001:DB8::0:1" -> "2001:db8::1",
        "::102:304" -> "::102:304"
      )
    written.foreach((in, out) => assertEquals(IP.parse(in).map(_.value), Right(out), in))

  test("an IPv4-mapped address is written in its mixed form, however it was read"):
    assertEquals(IP.parse("0:0:0:0:0:ffff:102:304").map(_.value), Right("::ffff:1.2.3.4"))
    assertEquals(IP.parse("::ffff:192.0.2.1").map(_.value), Right("::ffff:192.0.2.1"))

  test("every written address reads back to itself"):
    Vector("192.0.2.1", "0.0.0.0", "255.255.255.255", "::", "::1", "2001:db8::1", "fe80::1:2", "::ffff:10.0.0.1")
      .foreach(text => assertEquals(IP.parse(ip(text).value), Right(ip(text)), text))

  test("the loose IPv4 forms libc reads are refused, each at its position"):
    assertEquals(IP.parse("1.2.3"), Left(IP.Error.Count))
    assertEquals(IP.parse("127.1"), Left(IP.Error.Count))
    assertEquals(IP.parse("017.0.0.1"), Left(IP.Error.Octet(0)))
    assertEquals(IP.parse("1.2.3.256"), Left(IP.Error.Octet(6)))
    assertEquals(IP.parse("1.2.3.4."), Left(IP.Error.Count))
    assertEquals(IP.parse("+1.2.3.4"), Left(IP.Error.Character(0)))
    assertEquals(IP.parse(" 1.2.3.4"), Left(IP.Error.Character(0)))
    assertEquals(IP.parse("2130706433"), Left(IP.Error.Octet(0)))
    assertEquals(IP.parse("0x7f.0.0.1"), Left(IP.Error.Character(1)))
    assertEquals(IP.parse(""), Left(IP.Error.Empty))

  test("malformed IPv6 text is refused at its position: an edge colon, two ::, an embedded octet, a zone"):
    assertEquals(IP.parse(":1:2:3:4:5:6:7:8"), Left(IP.Error.Group(0)))
    assertEquals(IP.parse("1::2::3"), Left(IP.Error.Compression(4)))
    assertEquals(IP.parse("::1.2.3.04"), Left(IP.Error.Octet(8)))
    assertEquals(IP.parse("fe80::1%eth0"), Left(IP.Error.Zoned(7)))
    assertEquals(IP.parse("1:2:3:4:5:6:7:8:9"), Left(IP.Error.Count))
    assertEquals(IP.parse("1.2.3.4::"), Left(IP.Error.Embedded(0)))
    assertEquals(IP.parse("12345::"), Left(IP.Error.Group(0)))
    assertEquals(IP.parse("1:2:3:4:5:6:7::8"), Left(IP.Error.Count))

  test("octets read from a received buffer and written for a sockaddr are in network order"):
    val v4 = IP.of(Slice.of(Array[Byte](192.toByte, 0, 2, 1)))
    val bytes = new Array[Byte](16)
    bytes(0) = 0x20
    bytes(15) = 1
    val v6 = IP.of(Slice.of(bytes))
    assertEquals(v4.map(_.value), Right("192.0.2.1"))
    assertEquals(v6.map(_.value), Right("2000::1"))
    assertEquals(v4.map(_.octets), Right(Bytes(Array[Byte](192.toByte, 0, 2, 1))))
    assertEquals(v6.map(_.octets), Right(Bytes(bytes)))
    assertEquals(IP.of(Slice.of(new Array[Byte](5))), Left(IP.Error.Length(5)))

  test("an address read from a lent buffer keeps none of it: the buffer overwritten afterwards changes nothing"):
    val bytes = Array[Byte](0x20, 0x01, 0x0d, 0xb8.toByte, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)
    val sent = Bytes(bytes.clone())
    val read = IP.of(Slice.of(bytes))
    java.util.Arrays.fill(bytes, 0xff.toByte)
    assertEquals(read.map(_.value), Right("2001:db8::1"))
    assertEquals(read.map(_.octets), Right(sent))

  test("an address's octets read back as the address, and one address read twice gives equal octets"):
    val texts = Vector
      ("0.0.0.0",
       "255.255.255.255",
       "192.0.2.1",
       "::",
       "ffff:ffff:ffff:ffff:ffff:ffff:ffff:ffff",
       "2001:db8::1",
       "::ffff:192.0.2.1",
       "fe80::8000:0:0:1")
    texts.foreach { text =>
      val a = IP.parse(text).fold(e => fail(e.getMessage), identity)
      assertEquals(IP.of(a.octets.toSlice), Right(a), text)
      assertEquals(a.octets, IP.parse(text).fold(e => fail(e.getMessage), identity).octets, text)
    }

  test("sockaddr's fields build the address they hold"):
    assertEquals(IP.v4(0xc0000201).value, "192.0.2.1")
    assertEquals(IP.v6(0x20010db800000000L, 1L).value, "2001:db8::1")

  test("an IPv4 address and its mapped form are different values, one step apart"):
    val a = ip("192.0.2.1")
    val m = ip("::ffff:192.0.2.1")
    assertNotEquals(a, m)
    assertEquals(a.mapped, m)
    assertEquals(m.unmapped, a)
    assertEquals(a.unmapped, a)
    assertEquals(m.mapped, m)

  private def holds(test: IP => Boolean, texts: String*): Unit = texts.foreach(t => assert(test(ip(t)), t))
  private def lacks(test: IP => Boolean, texts: String*): Unit = texts.foreach(t => assert(!test(ip(t)), t))

  test("the unspecified and loopback classes hold at their blocks' edges, in both families"):
    holds(_.unspecified, "0.0.0.0", "::")
    lacks(_.unspecified, "0.0.0.1", "::1")
    holds(_.loopback, "127.0.0.0", "127.255.255.255", "::1")
    lacks(_.loopback, "126.255.255.255", "128.0.0.0", "::2")

  test("the multicast class holds over 224.0.0.0/4 and ff00::/8"):
    holds(_.multicast, "224.0.0.0", "239.255.255.255", "ff00::", "ff02::1")
    lacks(_.multicast, "223.255.255.255", "240.0.0.0", "fe80::1")

  test("the link-local class holds over 169.254.0.0/16 and fe80::/10"):
    holds(_.linkLocal, "169.254.0.0", "169.254.255.255", "fe80::", "febf:ffff::1")
    lacks(_.linkLocal, "169.253.255.255", "fec0::1")

  test("the private-use class holds over RFC 1918's three blocks and fc00::/7"):
    holds(_.privateUse, "10.0.0.0", "10.255.255.255", "172.16.0.0", "172.31.255.255", "192.168.0.0", "192.168.255.255")
    holds(_.privateUse, "fc00::", "fdff::1")
    lacks(_.privateUse, "9.255.255.255", "172.15.255.255", "172.32.0.0", "192.169.0.0", "fe00::")

  test("the documentation class holds over RFC 5737's, RFC 3849's and RFC 9637's blocks"):
    holds(_.documentation, "192.0.2.0", "198.51.100.255", "203.0.113.7", "2001:db8::", "2001:db8:ffff::1", "3fff::", "3fff:fff::1")
    lacks(_.documentation, "192.0.3.0", "198.51.101.0", "2001:db9::", "3fff:1000::")

  test("an SSRF guard sees a mapped address as the IPv4 address it connects to"):
    holds(_.loopback, "::ffff:127.0.0.1")
    holds(_.linkLocal, "::ffff:169.254.169.254")
    holds(_.privateUse, "::ffff:10.0.0.1")
    holds(_.multicast, "::ffff:224.0.0.1")
    holds(_.unspecified, "::ffff:0.0.0.0")
    lacks(_.privateUse, "::ffff:11.0.0.1")
    lacks(_.loopback, "::ffff:128.0.0.1", "::1:ffff:7f00:1")

  test("IPv4 addresses order before IPv6, each family by unsigned value"):
    val sorted = Vector("::1", "255.255.255.255", "ffff::", "0.0.0.1", "8000::").map(ip).sorted.map(_.value)
    assertEquals(sorted, Vector("0.0.0.1", "255.255.255.255", "::1", "8000::", "ffff::"))
end IPSuite
