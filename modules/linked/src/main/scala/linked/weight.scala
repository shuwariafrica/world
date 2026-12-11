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
package linked

import world.net.*

// What a consumer's program weighs for each share of world-net it uses. Each program reads its
// values and writes them back, so the linker keeps both paths, and checks them with a Boolean
// alone, so no collection weighs in a part's figure.

// A program whose result is wrong exits non-zero, so a link that kept nothing cannot pass.
def expect(ok: Boolean, what: String): Unit =
  if !ok then
    System.err.println("wrong result: " + what)
    sys.exit(1)

// The size every bound is measured over: a program that prints a line and reaches no world code.
@main def floor(): Unit = println("floor")

// A socket's endpoint: an address with its zone, a port, and the octets a sockaddr takes.
@main def endpoint(): Unit =
  val read = SocketAddress.parse("[fe80::1%eth0]:443")
  expect(read.fold(_ => "", _.value) == "[fe80::1%eth0]:443" && read.fold(_ => 0, _.ip.octets.length) == 16, "endpoint")
  println("endpoint")

@main def mac(): Unit =
  expect(MAC.parse("00:00:5e:00:53:01").fold(_ => "", _.value) == "00-00-5E-00-53-01", "mac")
  println("mac")

// A certificate's or a request's host: a domain name or an address, written for a URI, and a name's
// leftmost label, as a certificate's wildcard match reads it.
@main def host(): Unit =
  expect(Host.parse("XN--BCHER-KVA.example").fold(_ => "", _.uri) == "xn--bcher-kva.example", "host")
  expect(Domain.parse("mail.example.com").exists(_.labels.head == "mail"), "labels")
  println("host")

// A request guard: an allow list, and the special-purpose block an address falls in.
@main def guard(): Unit =
  val ip = IP.parse("10.1.2.3").toOption
  val allowed = Network.parse("10.0.0.0/8").toOption.exists(n => ip.exists(n.contains))
  expect(allowed && ip.flatMap(_.special).fold("")(_.name) == "Private-Use", "guard")
  println("guard")

@main def origin(): Unit =
  expect(Origin.parse("HTTPS://Example.COM:443").fold(_ => "", _.value) == "https://example.com", "origin")
  println("origin")

@main def media(): Unit =
  expect(MediaType.parse("text/html; charset=UTF-8").fold(_ => "", _.value) == "text/html;charset=utf-8", "media")
  println("media")

// Every world-net value read and written in one program.
@main def all(): Unit =
  val written = Vector
    (
      IP.parse("2001:db8::1").fold(_ => "", _.value),
      SocketAddress.parse("[fe80::1%eth0]:443").fold(_ => "", _.value),
      Network.parse("10.0.0.0/8").fold(_ => "", _.value),
      Host.parse("example.com").fold(_ => "", _.uri),
      MAC.parse("00-00-5E-00-53-01").fold(_ => "", _.value),
      Origin.parse("https://example.com").fold(_ => "", _.value),
      MediaType.parse("text/html;charset=utf-8").fold(_ => "", _.value),
      IP.parse("192.0.2.1").fold(_ => "", _.special.fold("none")(_.name))
    )
  val expected = Vector
    (
      "2001:db8::1",
      "[fe80::1%eth0]:443",
      "10.0.0.0/8",
      "example.com",
      "00-00-5E-00-53-01",
      "https://example.com",
      "text/html;charset=utf-8",
      "Documentation (TEST-NET-1)"
    )
  expect(written == expected, written.mkString(", "))
  println("all")
end all
