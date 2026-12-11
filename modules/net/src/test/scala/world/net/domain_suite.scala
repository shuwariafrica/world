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

import scala.compiletime.testing.typeCheckErrors

import munit.FunSuite

class DomainSuite extends FunSuite:

  private def domain(text: String): Domain = Domain.parse(text).fold(e => fail(s"$text: ${e.getMessage}"), identity)

  test("a name folds its case, holds A-labels, keeps a root dot and reads back"):
    Vector("example.com", "mail.example.co.ke", "xn--bcher-kva.example", "example.com.", "a")
      .foreach(text => assertEquals(Domain.parse(text).map(_.value), Right(text), text))
    assertEquals(Domain.parse("Example.COM").map(_.value), Right("example.com"))
    assertEquals(Domain.parse("XN--BCHER-KVA.example").map(_.value), Right("xn--bcher-kva.example"))

  test("each label refusal is at its place: an edge hyphen, an empty label, a long label, a foreign character"):
    assertEquals(Domain.parse("-bad.com"), Left(Domain.Error.Label(0)))
    assertEquals(Domain.parse("a..b.com"), Left(Domain.Error.Label(2)))
    assertEquals(Domain.parse("good.bad-.com"), Left(Domain.Error.Label(5)))
    assertEquals(Domain.parse(("a" * 64) + ".com"), Left(Domain.Error.Label(0)))
    assertEquals(Domain.parse("a_b.com"), Left(Domain.Error.Character(1)))
    assertEquals(Domain.parse("a b.com"), Left(Domain.Error.Character(1)))
    assertEquals(Domain.parse(""), Left(Domain.Error.Empty))
    assertEquals(Domain.parse("."), Left(Domain.Error.Empty))

  test("a U-label is refused, and an xn-- label that is not an A-label is refused"):
    assertEquals(Domain.parse("bücher.example"), Left(Domain.Error.Unicode(1)))
    assertEquals(Domain.parse("xn--zzzzzzzz.example"), Left(Domain.Error.Punycode(0)))
    assertEquals(Domain.parse("xn--bcher-kva9.example"), Left(Domain.Error.Punycode(0)))
    assertEquals(Domain.parse("xn--example-.com"), Left(Domain.Error.Label(0)))
    assert(Domain.parse("xn--bcher-kva.example").exists(_.internationalised))
    assert(Domain.parse("example.com").exists(!_.internationalised))

  test("an xn-- label must re-encode to itself: a delimiter before an encoding of only non-ASCII text is refused"):
    // Both decode to U+00FC; only the second is Punycode's own encoding of it.
    assertEquals(Domain.parse("xn---tda.example"), Left(Domain.Error.Punycode(0)))
    assert(Domain.parse("xn--tda.example").isRight)

  test("a last label of digits is no host name, so a dotted literal reads one way only"):
    assertEquals(Domain.parse("1.2.3"), Left(Domain.Error.Numeric))
    assertEquals(Domain.parse("1.2.3.256"), Left(Domain.Error.Numeric))
    assertEquals(Domain.parse("10.0.0.1"), Left(Domain.Error.Numeric))
    assert(Domain.parse("1a.2.3x").isRight)
    assert(Domain.parse("123.example").isRight)

  test("253 octets is a name's bound, its root dot apart"):
    val most = Vector("a" * 63, "a" * 63, "a" * 63, "a" * 61).mkString(".")
    assert(Domain.parse(most).isRight)
    assert(Domain.parse(most + ".").isRight)
    assertEquals(Domain.parse(most + "a"), Left(Domain.Error.Length))

  test("within is the label-boundary suffix relation a name constraint tests, root dots apart"):
    val example = domain("example.com")
    assert(domain("mail.example.com").within(example))
    assert(domain("example.com.").within(example))
    assert(!domain("badexample.com").within(example))
    assert(!domain("com").within(example))
    assert(example.within(example))

  test("a name's labels are a non-empty list, so its first label needs no guard"):
    assertEquals(typeCheckErrors("val l: ::[String] = world.net.Domain.parse(\"example.com\").toOption.get.labels").map(_.message), Nil)

  test("labels read left to right without the root dot; relative drops it"):
    assertEquals(domain("a.b.example.com.").labels: List[String], List("a", "b", "example", "com"))
    assertEquals(domain("example").labels: List[String], List("example"))
    assertEquals(domain("example.com.").relative, domain("example.com"))
    assert(domain("example.com.").absolute && !domain("example.com").absolute)
end DomainSuite

class HostSuite extends FunSuite:

  // A match over a host is exhaustive and tells the two members apart exactly.
  private def kind(host: Host): String = host match
    case _: IP     => "address"
    case _: Domain => "name"

  test("a URI's three host forms and a bare IPv6 address read; the URI form brackets IPv6 alone"):
    Vector
      (
        "example.com" -> "example.com",
        "192.0.2.1" -> "192.0.2.1",
        "[2001:db8::1]" -> "[2001:db8::1]",
        "2001:db8::1" -> "[2001:db8::1]",
        "Example.COM." -> "example.com."
      ).foreach((in, out) => assertEquals(Host.parse(in).map(_.uri), Right(out), in))

  test("a domain or an address is a host as it is, and a match tells them apart"):
    val name: Host = Domain.parse("example.com").fold(e => fail(e.toString), identity)
    val address: Host = IP.parse("192.0.2.1").fold(e => fail(e.toString), identity)
    assertEquals(kind(name), "name")
    assertEquals(kind(address), "address")
    assertEquals(Host.parse("example.com"), Right(name))
    assertEquals(Host.parse("192.0.2.1"), Right(address))

  test("IPv4 or IPvFuture in brackets, an unbalanced bracket and a zone are refused, each by its owner"):
    assertEquals(Host.parse("[192.0.2.1]"), Left(Host.Error.Bracket))
    assertEquals(Host.parse("[v1.fe80::a]"), Left(Host.Error.Bracket))
    assertEquals(Host.parse("[2001:db8::1"), Left(Host.Error.Bracket))
    assertEquals(Host.parse("[fe80::1%eth0]"), Left(IP.Error.Zoned(8)))
    assertEquals(Host.parse("[2001:db8::g]"), Left(IP.Error.Character(11)))

  test("a short dotted literal and a foreign character are refused by the member that reads them"):
    assertEquals(Host.parse("1.2.3"), Left(IP.Error.Count))
    assertEquals(Host.parse("1.2.3.256"), Left(IP.Error.Octet(6)))
    assertEquals(Host.parse("bad_host.example"), Left(Domain.Error.Character(3)))

  test("a host followed by a port is refused at the port's colon"):
    assertEquals(Host.parse("example.com:8080"), Left(Host.Error.Port(11)))
    assertEquals(Host.parse("192.0.2.1:80"), Left(Host.Error.Port(9)))
    assertEquals(Host.parse("[2001:db8::1]:443"), Left(Host.Error.Port(13)))

  test("a port with no host before it is an empty name"):
    assertEquals(Host.parse(":80"), Left(Domain.Error.Empty))
    assertEquals(Host.parse(":"), Left(Domain.Error.Empty))
end HostSuite
