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

class OriginSuite extends FunSuite:

  test("serialised origins read back; case folds and a scheme's default port is elided"):
    Vector("https://example.com", "http://example.com:8080", "https://[2001:db8::1]:8443", "https://192.0.2.1", "custom+x://example.com:1")
      .foreach(text => assertEquals(Origin.parse(text).map(_.value), Right(text), text))
    assertEquals(Origin.parse("HTTPS://Example.COM:443").map(_.value), Right("https://example.com"))
    assertEquals(Origin.parse("http://example.com:80"), Origin.parse("http://example.com"))
    assertEquals(Origin.parse("wss://chat.example:443"), Origin.parse("wss://chat.example"))
    assertEquals(Origin.parse("ftp://files.example:21").map(_.port), Right(None))

  test("same origin is equality: scheme, host and port all count"):
    assertNotEquals(Origin.parse("https://example.com"), Origin.parse("http://example.com"))
    assertNotEquals(Origin.parse("https://example.com"), Origin.parse("https://www.example.com"))
    assertNotEquals(Origin.parse("https://example.com:8443"), Origin.parse("https://example.com"))
    assertNotEquals(Origin.parse("https://example.com."), Origin.parse("https://example.com"))

  test("null, a path, user information, a missing scheme and an unbracketed IPv6 host are refused"):
    assertEquals(Origin.parse("null"), Left(Origin.Error.Opaque))
    assertEquals(Origin.parse("https://example.com/"), Left(Origin.Error.Form))
    assertEquals(Origin.parse("https://user@example.com"), Left(Origin.Error.Form))
    assertEquals(Origin.parse("example.com"), Left(Origin.Error.Form))
    assertEquals(Origin.parse("https://2001:db8::1"), Left(Origin.Error.Form))
    assertEquals(Origin.parse("1https://example.com"), Left(Origin.Error.Scheme))

  test("a host's or a port's refusal surfaces as theirs, at its place in the whole origin"):
    assertEquals(Origin.parse("https://example.com:99999"), Left(Port.Error.Range))
    assertEquals(Origin.parse("https://bad_host"), Left(Domain.Error.Character(11)))
    assertEquals(Origin.parse("https://[192.0.2.1]"), Left(Host.Error.Bracket))

  test("an origin built from parts folds the scheme and elides its default port"):
    val host: Host = Domain.parse("example.com").fold(e => fail(e.toString), identity)
    assertEquals(Origin.of("HTTPS", host, Port.of(443).toOption).map(_.value), Right("https://example.com"))
    assertEquals(Origin.of("https", host, Port.of(8443).toOption).map(_.value), Right("https://example.com:8443"))
    assertEquals(Origin.of("ht tp", host, None), Left(Origin.Error.Scheme))

  test("a relying party matches its accepted origins and tests its id's suffix without a public-suffix list"):
    val rp = Domain.parse("example.com").fold(e => fail(e.toString), identity)
    val accepted = Vector("https://example.com", "https://login.example.com").flatMap(t => Origin.parse(t).toOption)
    assert(Origin.parse("https://LOGIN.example.com").exists(accepted.contains))
    assert(!Origin.parse("https://login.example.com:8443").exists(accepted.contains))
    val within = Origin
      .parse("https://login.example.com")
      .map
        (_.host match
          case d: Domain => d.within(rp)
          case _: IP     => false)
    assertEquals(within, Right(true))
end OriginSuite
