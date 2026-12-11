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

class SocketSuite extends FunSuite:

  private def port(n: Int): Port = Port.of(n).fold(e => fail(s"$n: ${e.getMessage}"), identity)

  test("every endpoint form reads back to itself"):
    Vector("192.0.2.1:443", "[2001:db8::1]:443", "[fe80::1%eth0]:8080", "[fe80::1%7]:0", "0.0.0.0:0", "[::ffff:192.0.2.1]:80")
      .foreach(text => assertEquals(SocketAddress.parse(text).map(_.value), Right(text), text))

  test("an IPv6 address with a port outside brackets, IPv4 in brackets and a signed port are refused"):
    assertEquals(SocketAddress.parse("2001:db8::1:80"), Left(SocketAddress.Error.Form))
    assertEquals(SocketAddress.parse("[192.0.2.1]:80"), Left(SocketAddress.Error.Form))
    assertEquals(SocketAddress.parse("192.0.2.1:+80"), Left(Port.Error.Form))
    assertEquals(SocketAddress.parse("192.0.2.1:65536"), Left(Port.Error.Range))
    assertEquals(SocketAddress.parse("192.0.2.1"), Left(SocketAddress.Error.Form))

  test("a zone on a global address is refused, from text and from sockaddr's fields alike"):
    assertEquals(SocketAddress.parse("[2001:db8::1%eth0]:80"), Left(Scoped.Error.Global))
    assertEquals(SocketAddress.v6(0x20010db800000000L, 1L, Port.bits(80.toShort), 7), Left(Scoped.Error.Global))
    assertEquals(Scoped.of(IP.v6(0x20010db800000000L, 1L), Scope.Name("eth0")), Left(Scoped.Error.Global))
    assertEquals(Scoped.of(IP.v4(0xc0000201), Scope.Name("eth0")), Left(Scoped.Error.Global))

  test("a link-local peer read from sockaddr_in6 keeps its interface index"):
    val peer = SocketAddress.v6(0xfe80000000000000L, 1L, Port.bits(8080.toShort), 7)
    assertEquals(peer.map(_.value), Right("[fe80::1%7]:8080"))
    assertEquals(SocketAddress.v4(0xc0000201, Port.bits(443.toShort)).value, "192.0.2.1:443")

  test("a port read from a socket's 16 bits is unsigned"):
    assertEquals(Port.bits((-1).toShort).value, 65535)
    assertEquals(Port.bits(443.toShort).value, 443)

  test("multicast scopes below global take a zone, and global multicast takes none"):
    assert(Scoped.takes(IP.v6(0xff02000000000000L, 1L)))
    assert(Scoped.takes(IP.v6(0xff05000000000000L, 1L)))
    assert(!Scoped.takes(IP.v6(0xff0e000000000000L, 1L)))
    assert(!Scoped.takes(IP.v6(0xff00000000000000L, 1L)))

  test("a zone index is unsigned and never zero; a name holds no delimiter"):
    assertEquals(Scope.parse("4294967295").map(_.value), Right("4294967295"))
    assertEquals(Scope.parse("4294967296"), Left(Scope.Error.Range))
    assertEquals(Scope.parse("0"), Left(Scope.Error.Zero))
    assertEquals(Scope.parse("eth0/1"), Left(Scope.Error.Character(4)))
    assertEquals(Scope.parse(""), Left(Scope.Error.Empty))
    assertEquals(Scope.index(0), Left(Scope.Error.Zero))
    assertEquals(Scope.index(-1).map(_.value), Right("4294967295"))

  test("a part's refusal reports its position in the whole endpoint's text"):
    assertEquals(SocketAddress.parse("[fe80::1%et h0]:80"), Left(Scope.Error.Character(11)))
    assertEquals(SocketAddress.parse("[2001:db8::g]:80"), Left(IP.Error.Character(11)))
    assertEquals(Scoped.parse("fe80::1%a b"), Left(Scope.Error.Character(9)))
    assertEquals(SocketAddress.parse("[%eth0]:80"), Left(IP.Error.Empty))
    assertEquals(SocketAddress.parse("[]:80"), Left(SocketAddress.Error.Form))
    assertEquals(SocketAddress.parse(":80"), Left(IP.Error.Empty))
    assertEquals(SocketAddress.parse("1.2.3.4%x:80"), Left(IP.Error.Zoned(7)))

  test("a scoped address needs its zone"):
    assertEquals(Scoped.parse("fe80::1"), Left(Scoped.Error.Unzoned))
    assertEquals(Scoped.parse("fe80::1%eth0").map(_.value), Right("fe80::1%eth0"))

  test("a send reads sockaddr's fields back from the endpoint, and equal endpoints hash equally"):
    val read = SocketAddress.v6(0xfe80000000000000L, 1L, Port.bits(8080.toShort), 7).fold(e => fail(e.toString), identity)
    val parsed = SocketAddress.parse("[fe80::1%7]:8080").fold(e => fail(e.toString), identity)
    val named = SocketAddress.parse("[fe80::1%eth0]:8080").fold(e => fail(e.toString), identity)
    assertEquals(read.family, IP.Family.V6)
    assertEquals(read.high, 0xfe80000000000000L)
    assertEquals(read.low, 1L)
    assertEquals(read.port, port(8080))
    assertEquals(read.scopeIndex, 7)
    assertEquals(read, parsed)
    assertEquals(read.hashCode, parsed.hashCode)
    assertEquals(read.scope, Scope.parse("7").toOption)
    assertEquals(named.scopeIndex, 0)
    assertEquals(named.scope, Scope.parse("eth0").toOption)
    assertNotEquals(named, read)
    assertEquals(SocketAddress.v4(0xc0000201, Port.bits(443.toShort)).scope, None)
    assertEquals(SocketAddress.v6(0x20010db800000000L, 1L, Port.bits(443.toShort)).value, "[2001:db8::1]:443")

  test("an endpoint built from an address and a port holds both"):
    val ip = IP.v6(0x20010db800000000L, 1L)
    val scoped = Scoped.parse("fe80::1%eth0").fold(e => fail(e.toString), identity)
    assertEquals(SocketAddress(ip, port(443)).ip, ip)
    assertEquals(SocketAddress(scoped, port(443)).scope, Some(scoped.scope))
    assertEquals(SocketAddress(IP.v4(0xc0000201), port(80)).family, IP.Family.V4)

  test("ports fall in RFC 6335's three bands at their edges"):
    assertEquals
      (
        Vector(0, 1023, 1024, 49151, 49152, 65535).map(n => port(n).band),
        Vector(Port.Band.System, Port.Band.System, Port.Band.User, Port.Band.User, Port.Band.Dynamic, Port.Band.Dynamic)
      )

  test("a port outside 0 to 65535 or written other than as ASCII digits is refused"):
    assertEquals(Port.of(-1), Left(Port.Error.Range))
    assertEquals(Port.of(65536), Left(Port.Error.Range))
    assertEquals(Port.parse("0080").map(_.value), Right(80))
    assertEquals(Port.parse("080000"), Left(Port.Error.Form))
    assertEquals(Port.parse("٨٠"), Left(Port.Error.Form))
    assertEquals(Port.parse(""), Left(Port.Error.Form))
end SocketSuite
