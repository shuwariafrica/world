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

import world.net.generators.given

import munit.ScalaCheckSuite

import boilerplate.ValueCodec
import boilerplate.testkit.ValueCodecLaws
import org.scalacheck.Gen

class CodecLawsSuite extends ScalaCheckSuite, ValueCodecLaws:

  valueCodecLaws[IP]("IP")
  valueCodecLaws[Scope]("Scope")
  valueCodecLaws[Scoped]("Scoped")
  valueCodecLaws[Port]("Port")
  valueCodecLaws[SocketAddress]("SocketAddress")
  valueCodecLaws[Network]("Network")
  valueCodecLaws[Assignment]("Assignment")
  valueCodecLaws[MAC]("MAC")
  valueCodecLaws[Domain]("Domain")
  valueCodecLaws[Host]("Host")
  valueCodecLaws[Origin]("Origin")
  valueCodecLaws[MediaType]("MediaType")

  // Each text's neighbours a lax reader would admit: libc's IPv4 forms, a zone, brackets, a sign,
  // a range, a U-label.
  valueCodecRefuses[IP]("IP", Gen.oneOf("127.1", "017.0.0.1", "0x7f.0.0.1", "fe80::1%eth0", "[2001:db8::1]", " ::1", "1::2::3"))
  valueCodecRefuses[Scope]("Scope", Gen.oneOf("", "0", "4294967296", "eth0%1", "eth 0"))
  valueCodecRefuses[Scoped]("Scoped", Gen.oneOf("fe80::1", "2001:db8::1%eth0", "192.0.2.1%eth0", "%eth0"))
  valueCodecRefuses[Port]("Port", Gen.oneOf("", "+80", "-1", "65536", "08 0", "٨٠"))
  valueCodecRefuses[SocketAddress]("SocketAddress", Gen.oneOf("2001:db8::1:80", "[192.0.2.1]:80", "192.0.2.1", "192.0.2.1:+80"))
  valueCodecRefuses[Network]("Network", Gen.oneOf("10.1.2.3/8", "10.0.0.0/33", "10.0.0.0", "10.0.0.0/+8"))
  valueCodecRefuses[Assignment]("Assignment", Gen.oneOf("192.168.1.5", "192.168.1.5/33", "fe80::1%eth0/64"))
  valueCodecRefuses[MAC]("MAC", Gen.oneOf("00-00-5E:00-53-01", "0000.5e00.5301", "00-00-5E-00-53", "00-00-5G-00-53-01"))
  valueCodecRefuses[Domain]("Domain", Gen.oneOf("bücher.example", "-bad.com", "10.0.0.1", "xn---tda.example", "a_b.com"))
  valueCodecRefuses[Host]("Host", Gen.oneOf("example.com:8080", "[192.0.2.1]", "[fe80::1%eth0]", "1.2.3"))
  valueCodecRefuses[Origin]("Origin", Gen.oneOf("null", "https://example.com/", "https://user@example.com", "https://2001:db8::1"))
  valueCodecRefuses[MediaType]("MediaType", Gen.oneOf("*/*", "text/*", "text/plain;a=1;A=2", "text/plain;x=\"a\r\nb\""))

  // Accepted spellings other than the canonical one: case, compression, separators, quoting and a
  // default port each normalise to a fixed point.
  valueCodecNormalisation[IP]("IP", Gen.oneOf("2001:DB8:0:0:0:0:0:1", "0:0:0:0:0:ffff:102:304", "::FFFF:1.2.3.4", "192.0.2.1"))
  valueCodecNormalisation[MAC]("MAC", Gen.oneOf("00:00:5e:00:53:01", "00005e005301", "00-00-5e-00-53-01"))
  valueCodecNormalisation[Domain]("Domain", Gen.oneOf("Example.COM", "XN--BCHER-KVA.example", "MAIL.Example.co.ke."))
  valueCodecNormalisation[Origin]("Origin", Gen.oneOf("HTTPS://Example.COM:443", "http://example.com:80", "wss://[2001:DB8::1]:443"))
  valueCodecNormalisation[MediaType]("MediaType", Gen.oneOf("Text/HTML; Charset=\"UTF-8\"", "application/x; b=2; a=\"one two\""))
  valueCodecNormalisation[Port]("Port", Gen.oneOf("0080", "00000", "443"))

  test("the host codec writes an IPv6 host in brackets, the form a URI authority carries"):
    val codec = summon[ValueCodec[Host]]
    assertEquals(codec.decode("2001:db8::1").map(codec.encode), Right("[2001:db8::1]"))
    assertEquals(codec.decode("[2001:db8::1]").map(codec.encode), Right("[2001:db8::1]"))
end CodecLawsSuite
