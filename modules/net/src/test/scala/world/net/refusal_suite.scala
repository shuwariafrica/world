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

import boilerplate.ErrorTest

class RefusalSuite extends FunSuite:

  // One arm of each network concept's refusal root, which a consumer lifts onto a typed channel.
  private val roots: Vector[(String, ErrorTest[?], Throwable)] = Vector
    (
      ("IP", summon[ErrorTest[IP.Error]], IP.Error.Count),
      ("Scope", summon[ErrorTest[Scope.Error]], Scope.Error.Zero),
      ("Scoped", summon[ErrorTest[Scoped.Error]], Scoped.Error.Global),
      ("Port", summon[ErrorTest[Port.Error]], Port.Error.Range),
      ("SocketAddress", summon[ErrorTest[SocketAddress.Error]], SocketAddress.Error.Form),
      ("Network", summon[ErrorTest[Network.Error]], Network.Error.Host),
      ("MAC", summon[ErrorTest[MAC.Error]], MAC.Error.Form(0)),
      ("Domain", summon[ErrorTest[Domain.Error]], Domain.Error.Empty),
      ("Host", summon[ErrorTest[Host.Error]], Host.Error.Bracket),
      ("Origin", summon[ErrorTest[Origin.Error]], Origin.Error.Opaque),
      ("MediaType", summon[ErrorTest[MediaType.Error]], MediaType.Error.Range)
    )

  test("every network concept's root catches its own refusal and no other root's"):
    roots.foreach((name, test, arm) => assert(test.test(arm), name))
    for
      (a, test, _) <- roots
      (b, _, arm) <- roots
      if a != b
    do assert(!test.test(arm), s"$a catches $b's refusal")

  test("an address's text refusals are a family, and its form refusals a family within it, each holding its members alone"):
    val families: Vector[(ErrorTest[?], Throwable, Throwable)] = Vector
      (
        (summon[ErrorTest[IP.Error.Text]], IP.Error.Zoned(0), IP.Error.Length(5)),
        (summon[ErrorTest[IP.Error.Text]], IP.Error.Empty, IP.Error.Length(5)),
        (summon[ErrorTest[IP.Error.Form]], IP.Error.Octet(0), IP.Error.Zoned(0)),
        (summon[ErrorTest[IP.Error.Form]], IP.Error.Count, IP.Error.Empty)
      )
    families.foreach
      ((test, member, outsider) => assert(test.test(member) && !test.test(outsider), s"${member.getMessage} / ${outsider.getMessage}"))
end RefusalSuite
