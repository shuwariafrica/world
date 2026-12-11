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

class NetworkSuite extends FunSuite:

  private def ip(text: String): IP = IP.parse(text).fold(e => fail(s"$text: ${e.getMessage}"), identity)
  private def net(text: String): Network = Network.parse(text).fold(e => fail(s"$text: ${e.getMessage}"), identity)

  // Every prefix length's mask, both families: the space is small, so it is walked whole.
  private def mask4(n: Int): IP = IP.v4(if n == 0 then 0 else -1 << (32 - n))
  private def mask6(n: Int): IP =
    def ones(k: Int): Long = if k <= 0 then 0L else if k >= 64 then -1L else -1L << (64 - k)
    IP.v6(ones(n), ones(n - 64))

  test("every contiguous netmask states its prefix length, in both families"):
    (0 to 32).foreach(n => assertEquals(Network.prefix(mask4(n)), Right(n), s"/$n"))
    (0 to 128).foreach(n => assertEquals(Network.prefix(mask6(n)), Right(n), s"/$n"))

  test("a mask whose ones are not contiguous from the left is refused"):
    Vector("255.0.255.0", "0.0.0.1", "255.255.255.253", "128.128.0.0", "ffff::ff", "::1", "fffd::", "ffff:ffff:ffff:ffff:0:ffff::")
      .foreach(m => assertEquals(Network.prefix(ip(m)), Left(Network.Error.Mask), m))

  test("every length's network holds its first and last address and nothing past the last"):
    (0 to 32).foreach { n =>
      val nw = ip("192.168.100.200").network(n).fold(e => fail(e.toString), identity)
      assert(nw.contains(nw.address) && nw.contains(nw.last), s"/$n")
      assertEquals(Network.masked(nw.last, mask4(n)), Right(nw))
      if nw.last.low != 0xffffffffL then assert(!nw.contains(IP.v4((nw.last.low + 1).toInt)), s"/$n")
    }
    (0 to 128).foreach { n =>
      val nw = ip("2001:db8:1234:5678:9abc:def0:1234:5678").network(n).fold(e => fail(e.toString), identity)
      assert(nw.contains(nw.address) && nw.contains(nw.last), s"/$n")
      assertEquals(Network.masked(nw.last, mask6(n)), Right(nw))
    }

  test("a network's text reads back to itself"):
    Vector("10.0.0.0/8", "192.0.2.0/24", "0.0.0.0/0", "255.255.255.255/32", "2001:db8::/32", "::/0", "fe80::/10")
      .foreach(text => assertEquals(Network.parse(text).map(_.value), Right(text), text))

  test("a configured network with host bits set, an over-long prefix or a malformed length is refused"):
    assertEquals(Network.parse("10.1.2.3/8"), Left(Network.Error.Host))
    assertEquals(Network.parse("10.0.0.0/33"), Left(Network.Error.Length))
    assertEquals(Network.parse("2001:db8::/129"), Left(Network.Error.Length))
    assertEquals(Network.parse("10.0.0.0"), Left(Network.Error.Form(8)))
    assertEquals(Network.parse("10.0.0.0/+8"), Left(Network.Error.Form(9)))
    assertEquals(Network.parse("10.0.0.0/8 "), Left(Network.Error.Form(9)))
    assertEquals(Network.of(ip("10.1.2.3"), 8), Left(Network.Error.Host))

  test("the network containing an address clears its host bits"):
    assertEquals(ip("10.1.2.3").network(8).map(_.value), Right("10.0.0.0/8"))
    assertEquals(ip("10.1.2.3").network(33), Left(Network.Error.Length))

  test("an allow list's IPv4 network holds no IPv6 address, the mapped form included"):
    val doc = net("192.0.2.0/24")
    assert(doc.contains(ip("192.0.2.255")))
    assert(!doc.contains(ip("192.0.3.0")))
    assert(!doc.contains(ip("::ffff:192.0.2.1")))
    assert(net("0.0.0.0/0").contains(ip("255.255.255.255")))
    assert(!net("::/0").contains(ip("1.2.3.4")))
    assert(doc.contains(net("192.0.2.128/25")))
    assert(!net("192.0.2.128/25").contains(doc))

  test("an X.509 name constraint's base and mask: host bits in the base cleared, a gap or mixed families refused"):
    assertEquals(Network.masked(ip("192.0.2.7"), ip("255.255.255.0")).map(_.value), Right("192.0.2.0/24"))
    assertEquals(Network.masked(ip("192.0.2.7"), ip("255.0.255.0")), Left(Network.Error.Mask))
    assertEquals(Network.masked(ip("192.0.2.7"), ip("ffff::")), Left(Network.Error.Family))

  test("an interface's address keeps its host bits and names its network; a netmask gives its length"):
    val a = Assignment.parse("192.168.1.5/24")
    assertEquals(a.map(_.value), Right("192.168.1.5/24"))
    assertEquals(a.map(_.network.value), Right("192.168.1.0/24"))
    assertEquals(Assignment.masked(ip("192.168.1.5"), ip("255.255.255.0")).map(_.value), Right("192.168.1.5/24"))
    assertEquals(Assignment.masked(ip("192.168.1.5"), ip("ffff::")), Left(Network.Error.Family))
    assertEquals(Assignment.parse("2001:db8::5/64").map(_.network.value), Right("2001:db8::/64"))
    assertEquals(Assignment.parse("192.168.1.5/33"), Left(Network.Error.Length))
    assertEquals(Assignment.parse("192.168.1.5"), Left(Network.Error.Form(11)))

  test("networks order by address, then by length: a network before the networks inside it"):
    assertEquals
      (
        Vector("10.0.0.0/16", "10.0.0.0/8", "9.0.0.0/8", "::/0").map(net).sorted.map(_.value),
        Vector("9.0.0.0/8", "10.0.0.0/8", "10.0.0.0/16", "::/0")
      )
end NetworkSuite
