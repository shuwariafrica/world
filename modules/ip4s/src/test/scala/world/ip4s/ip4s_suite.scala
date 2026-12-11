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

import scala.compiletime.testing.typeChecks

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
import world.net.network

import munit.FunSuite

import boilerplate.Bytes
import boilerplate.ErrorTest
import boilerplate.Slice
import com.comcast.ip4s as i4

class IP4sSuite extends FunSuite:

  private def ok[E, A](e: Either[E, A]): A = e.fold(error => fail(error.toString), identity)
  private def ip(text: String): IP = ok(IP.parse(text))

  test("every port, all 65536, goes to ip4s and back unchanged"):
    (0 to 65535).foreach { n =>
      val p = ok(Port.of(n))
      assertEquals(p.toIp4s.toWorld, p)
      assertEquals(p.toIp4s.value, n)
    }

  test("addresses of both families and the mapped form go to ip4s and back unchanged, octets equal"):
    Vector
      (
        "0.0.0.0",
        "192.0.2.1",
        "255.255.255.255",
        "::",
        "::1",
        "2001:db8::1",
        "::ffff:192.0.2.1",
        "ffff:ffff:ffff:ffff:ffff:ffff:ffff:ffff",
        "8000::1",
        "::8000:0:0:1",
        "2001:db8::8000:0:0:1"
      ).foreach { text =>
      assertEquals(ip(text).toIp4s.toWorld, Right(ip(text)), text)
      assertEquals(Bytes(ip(text).toIp4s.toBytes), ip(text).octets, text)
    }

  test("a scoped address keeps its zone both ways, as an index or a name, and so does an endpoint"):
    Vector("fe80::1%eth0", "fe80::1%7", "ff02::1%2").map(t => ok(Scoped.parse(t))).foreach { s =>
      assertEquals((s.toIp4s: i4.IpAddress).toWorld, Right(s))
      assertEquals(s.toIp4s.scopeId, Some(s.scope.value))
    }
    Vector("[fe80::1%eth0]:443", "192.0.2.1:80", "[2001:db8::1]:8443").map(t => ok(SocketAddress.parse(t))).foreach { s =>
      assertEquals(s.toIp4s.toWorld, Right(s))
    }

  test("hosts, networks, interface addresses and MACs go to ip4s and back unchanged"):
    val hosts = Vector[Host](ok(Domain.parse("example.com")), ok(Domain.parse("xn--bcher-kva.example")), ip("192.0.2.1"), ip("2001:db8::1"))
    hosts.foreach(h => assertEquals(h.toIp4s.flatMap(_.toWorld), Right(h)))
    Vector("10.0.0.0/8", "2001:db8::/32", "0.0.0.0/0")
      .map(t => ok(Network.parse(t)))
      .foreach(n => assertEquals(n.toIp4s.toNetwork, Right(n)))
    Vector("192.168.1.5/24", "2001:db8::5/64").map(t => ok(Assignment.parse(t))).foreach(a => assertEquals(a.toIp4s.toAssignment, Right(a)))
    Vector("00-00-5E-00-53-01", "FF-FF-FF-FF-FF-FF", "01-00-5E-90-10-00")
      .map(t => ok(MAC.parse(t)))
      .foreach(m => assertEquals(m.toIp4s.toWorld, m))

  test("an absolute domain has no ip4s hostname, refused by its own arm"):
    assertEquals((ok(Domain.parse("example.com.")): Host).toIp4s, Left(IP4S.Error.Absolute))

  test("what ip4s holds and world does not admit is refused, each by the concept whose rule it breaks"):
    val linkLocal = i4.Ipv6Address.fromString("fe80::1").get
    val global = i4.Ipv6Address.fromString("2001:db8::1").get
    assertEquals(linkLocal.withScopeId("").toWorld, Left(Scope.Error.Empty))
    assertEquals(linkLocal.withScopeId("0").toWorld, Left(Scope.Error.Zero))
    assertEquals(linkLocal.withScopeId("a b").toWorld, Left(Scope.Error.Character(1)))
    assertEquals(global.withScopeId("eth0").toWorld, Left(Scoped.Error.Global))
    assertEquals((i4.Hostname.fromString("1.2.3.256").get: i4.Host).toWorld, Left(Domain.Error.Numeric))

  test("a zone on a host or a network is refused: neither carries one"):
    val zoned = i4.Ipv6Address.fromString("fe80::1").get.withScopeId("eth0")
    assertEquals((zoned: i4.Host).toWorld, Left(IP4S.Error.Zoned))
    assertEquals(i4.Cidr[i4.IpAddress](zoned, 64).toNetwork, Left(IP4S.Error.Zoned))
    assertEquals(i4.Cidr[i4.IpAddress](zoned, 64).toAssignment, Left(IP4S.Error.Zoned))

  test("an IDN arrives as its A-labels, its case folded"):
    assertEquals((i4.IDN.fromString("Bücher.de").get: i4.Host).toWorld.map(_.uri), Right("xn--bcher-kva.de"))

  test("a CIDR is read as the concept its caller names: an interface's address with or without host bits, a network refusing them"):
    Vector("10.1.2.3/8", "2001:db8::1/128", "10.0.0.2/32", "10.0.0.0/31", "192.168.1.0/24")
      .map(t => ok(Assignment.parse(t)))
      .foreach(a => assertEquals(a.toIp4s.toAssignment, Right(a)))
    assertEquals(i4.Cidr.fromString("10.1.2.3/8").map(_.toNetwork), Some(Left(Network.Error.Host)))
    assertEquals(i4.Cidr.fromString("10.0.0.0/8").map(_.toNetwork.map(_.value)), Some(Right("10.0.0.0/8")))

  // Seeded addresses of both families, the mapped block and runs of zero groups among them: each
  // library reads the other's text to the same address.
  test("20,000 seeded addresses read the same in each library from the other's text"):
    val rng = scala.util.Random(20261205L)
    def group(): Long = if rng.nextInt(3) == 0 then 0L else rng.nextInt(0x10000).toLong
    def half(): Long = (0 until 4).foldLeft(0L)((acc, _) => (acc << 16) | group())
    (0 until 20000).foreach { _ =>
      val a = rng.nextInt(4) match
        case 0 => IP.v4(rng.nextInt())
        case 1 => IP.v6(0L, 0xffff00000000L | (rng.nextInt().toLong & 0xffffffffL))
        case _ => IP.v6(half(), half())
      assertEquals(i4.IpAddress.fromString(a.value).map(_.toWorld), Some(Right(a)), a.value)
      assertEquals(IP.parse(a.toIp4s.toString), Right(a), a.value)
    }

  // ip4s reads a MAC only in its colon form, so MACs are compared one way: world reads ip4s's text.
  test("5,000 seeded networks read the same in each library, and world reads ip4s's MAC text"):
    val rng = scala.util.Random(20261206L)
    (0 until 5000).foreach { _ =>
      val a = if rng.nextBoolean() then IP.v4(rng.nextInt()) else IP.v6(rng.nextLong(), rng.nextLong())
      val n = ok(a.network(rng.nextInt(if a.family == IP.Family.V4 then 33 else 129)))
      assertEquals(i4.Cidr.fromString(n.value).map(_.toNetwork), Some(Right(n)), n.value)
      assertEquals(Network.parse(n.toIp4s.toString), Right(n), n.value)
      val m = ok(MAC.of(Slice.of(Array.fill[Byte](6)(rng.nextInt(256).toByte))))
      assertEquals(MAC.parse(m.toIp4s.toString), Right(m), m.value)
    }

  test("the conversions' refusals are one root of their own, catching neither world-net's refusals nor caught by them"):
    val own = summon[ErrorTest[IP4S.Error]]
    val nets: Vector[(ErrorTest[?], Throwable)] = Vector
      (
        (summon[ErrorTest[IP.Error]], IP.Error.Zoned(0)),
        (summon[ErrorTest[Scope.Error]], Scope.Error.Zero),
        (summon[ErrorTest[Scoped.Error]], Scoped.Error.Global),
        (summon[ErrorTest[Domain.Error]], Domain.Error.Empty),
        (summon[ErrorTest[Network.Error]], Network.Error.Length)
      )
    Vector(IP4S.Error.Absolute, IP4S.Error.Zoned).foreach { arm =>
      assert(own.test(arm), arm.getMessage)
      nets.foreach((test, _) => assert(!test.test(arm), arm.getMessage))
    }
    nets.foreach((_, arm) => assert(!own.test(arm), arm.getMessage))

  test("the module's refusals sit under IP4S, so its members leave java.lang.Error unshadowed"):
    // This suite's package is world.ip4s, so every member is in scope as under `import world.ip4s.*`.
    assert(typeChecks("val e: Error = new OutOfMemoryError()"))
    assert(typeChecks("val z: IP4S.Error = IP4S.Error.Zoned"))
end IP4sSuite
