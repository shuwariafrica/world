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

import world.Classification
import world.Classified
import world.YearMonth

import munit.FunSuite

class SpecialSuite extends FunSuite:

  private def at(text: String): Option[Special] = IP.parse(text).toOption.flatMap(_.special)

  test("every registry row is held in the registries' order, a row naming two blocks as two"):
    assertEquals(Special.all.size, 51)
    assertEquals(Special.all.count(_.block.address.family == IP.Family.V4), 26)
    assertEquals(Special.all.head.block.value, "0.0.0.0/8")
    assertEquals(Special.all.last.block.value, "fe80::/10")

  test("every row's block reads back to itself"):
    Special.all.foreach(s => assertEquals(Network.parse(s.block.value), Right(s.block)))

  test("the most specific block answers: 192.0.0.9/32 is reachable inside 192.0.0.0/24, which is not"):
    assertEquals(at("192.0.0.9").map(s => (s.block.value, s.reachable)), Some(("192.0.0.9/32", Special.Answer.Yes)))
    assertEquals(at("192.0.0.200").map(s => (s.block.value, s.reachable)), Some(("192.0.0.0/24", Special.Answer.No)))
    assertEquals(at("192.0.0.200").map(_.notes), Some(List("Not useable unless by virtue of a more specific reservation.")))
    assertEquals(at("192.88.99.2").map(_.block.value), Some("192.88.99.2/32"))

  test("the registries' answers are kept as given: N/A, a terminated block's empty fields, a footnoted exception"):
    assertEquals(at("2001::1").map(s => (s.name, s.reachable)), Some(("TEREDO", Special.Answer.Inapplicable)))
    assertEquals
      (
        at("192.88.99.1").map(s => (s.terminated, s.reachable)),
        Some((Some(YearMonth("2015-03")), Special.Answer.Unrecorded))
      )
    assertEquals(at("127.0.0.1").map(s => (s.reachable, s.notes.size)), Some((Special.Answer.No, 1)))

  test("a guard finds documentation, private use and the mapped block, and an ordinary address in none"):
    Vector("192.0.2.1", "198.51.100.7", "203.0.113.9", "2001:db8::1", "3fff::1")
      .foreach(a => assert(at(a).exists(_.name.startsWith("Documentation")), a))
    assertEquals(at("10.1.2.3").map(_.name), Some("Private-Use"))
    assertEquals(at("::ffff:127.0.0.1").map(_.reachable), Some(Special.Answer.No))
    assertEquals(at("8.8.8.8"), None)
    assertEquals(at("2606:4700::1111"), None)

  test("each registry is cited at the update its rows were taken from, IPv4's carrying the dummy address's references"):
    assertEquals
      (
        Special.vintages.map(v => (v.dataset, v.pinned)),
        Vector(("IPv4 Special-Purpose Address Space", "2026-12-08"), ("IPv6 Special-Purpose Address Space", "2025-10-09"))
      )
    assertEquals(at("192.0.0.8").map(_.reference), Some("[RFC7600][RFC-ietf-intarea-v4-via-v6-12]"))

  test("addresses and what can be one are personal; a domain, a media type, a port, a zone and a row are not"):
    val personal = Vector
      (
        summon[Classified[IP]],
        summon[Classified[Scoped]],
        summon[Classified[SocketAddress]],
        summon[Classified[Assignment]],
        summon[Classified[MAC]],
        summon[Classified[Host]],
        summon[Classified[Origin]],
        summon[Classified[Network]]
      )
    personal.foreach(c => assertEquals(c.classification, Classification.personal()))
    val none = Vector
      (
        summon[Classified[Domain]],
        summon[Classified[MediaType]],
        summon[Classified[Port]],
        summon[Classified[Scope]],
        summon[Classified[Special]]
      )
    none.foreach(c => assertEquals(c.classification, Classification.None))
end SpecialSuite
