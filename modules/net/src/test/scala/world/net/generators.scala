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

import boilerplate.Slice
import org.scalacheck.Arbitrary
import org.scalacheck.Gen

// Values as their own doors build them, so each is canonical for the codec laws.
object generators:

  private def right[E, A](e: Either[E, A]): A = e.fold(error => sys.error(error.toString), identity)

  // A group is zero a third of the time, so runs of zero groups and their compression are common.
  private val group: Gen[Long] = Gen.frequency(1 -> Gen.const(0L), 2 -> Gen.choose(0L, 0xffffL))
  private val half: Gen[Long] = Gen.listOfN(4, group).map(_.foldLeft(0L)((acc, g) => (acc << 16) | g))

  val v4: Gen[IP] = Gen.choose(Int.MinValue, Int.MaxValue).map(IP.v4)
  val v6: Gen[IP] = for h <- half; l <- half yield IP.v6(h, l)
  val mapped: Gen[IP] = v4.map(_.mapped)

  given ip: Arbitrary[IP] = Arbitrary(Gen.frequency(2 -> v4, 3 -> v6, 1 -> mapped))

  given port: Arbitrary[Port] = Arbitrary(Gen.choose(0, 65535).map(n => right(Port.of(n))))

  private val name: Gen[String] =
    for
      head <- Gen.alphaChar
      rest <- Gen.listOfN(7, Gen.oneOf(Gen.alphaNumChar, Gen.const('-'), Gen.const('.')))
      size <- Gen.choose(0, 7)
    yield (head +: rest.take(size)).mkString

  given scope: Arbitrary[Scope] = Arbitrary
    (
      Gen.oneOf
        (
          Gen.choose(Int.MinValue, Int.MaxValue).suchThat(_ != 0).map(n => right(Scope.index(n))),
          name.map(n => right(Scope.parse(n)))
        )
    )

  // Link-local unicast and multicast below global scope, the addresses a zone qualifies.
  private val zonable: Gen[IP] = for
    low <- Gen.choose(Long.MinValue, Long.MaxValue)
    scope <- Gen.oneOf(1, 2, 4, 5, 8)
    multicast <- Gen.oneOf(true, false)
  yield IP.v6(if multicast then 0xff00000000000000L | (scope.toLong << 48) else 0xfe80000000000000L, low)

  given scoped: Arbitrary[Scoped] = Arbitrary
    (
      for
        a <- zonable
        s <- scope.arbitrary
      yield right(Scoped.of(a, s))
    )

  given socket: Arbitrary[SocketAddress] = Arbitrary
    (
      Gen.oneOf
        (
          for a <- ip.arbitrary; p <- port.arbitrary yield SocketAddress(a, p),
          for s <- scoped.arbitrary; p <- port.arbitrary yield SocketAddress(s, p)
        )
    )

  given network: Arbitrary[Network] = Arbitrary
    (
      for
        a <- ip.arbitrary
        n <- Gen.choose(0, if a.family == IP.Family.V4 then 32 else 128)
      yield right(a.network(n))
    )

  given assignment: Arbitrary[Assignment] = Arbitrary
    (
      for
        a <- ip.arbitrary
        n <- Gen.choose(0, if a.family == IP.Family.V4 then 32 else 128)
      yield right(Assignment.of(a, n))
    )

  given mac: Arbitrary[MAC] = Arbitrary
    (
      Gen.listOfN(6, Gen.choose(Byte.MinValue, Byte.MaxValue)).map(bytes => right(MAC.of(Slice.of(bytes.toArray))))
    )

  // Hyphens in the third and fourth places mark a reserved label (RFC 5891 s4.2.3.1), `xn--` among
  // them, which a random label must not stumble into.
  private val label: Gen[String] =
    val drawn =
      for
        size <- Gen.choose(1, 40)
        inner <- Gen.listOfN(size, Gen.oneOf(Gen.alphaNumChar, Gen.const('-')))
        edge <- Gen.alphaNumChar
      yield
        val l = inner.mkString
        if l.length == 1 then edge.toString else s"$edge${l.substring(1, l.length - 1)}$edge"
    drawn.suchThat(l => !(l.length >= 4 && l.charAt(2) == '-' && l.charAt(3) == '-'))

  // Published A-labels, so internationalised names take part.
  private val alabel: Gen[String] = Gen.oneOf("xn--bcher-kva", "xn--mgbh0fb", "xn--fiqs8s", "xn--p1ai")

  given domain: Arbitrary[Domain] = Arbitrary
    (
      for
        count <- Gen.choose(1, 3)
        labels <- Gen.listOfN(count, Gen.frequency(9 -> label, 1 -> alabel))
        top <- Gen.alphaLowerStr.suchThat(_.nonEmpty).map(_.take(10))
        absolute <- Gen.oneOf(true, false)
      yield right(Domain.parse((labels :+ top).mkString(".") + (if absolute then "." else "")))
    )

  given host: Arbitrary[Host] = Arbitrary(Gen.oneOf[Host](domain.arbitrary, ip.arbitrary))

  given origin: Arbitrary[Origin] = Arbitrary
    (
      for
        scheme <- Gen.oneOf("http", "https", "ws", "wss", "ftp", "custom+x", "app.v2")
        h <- host.arbitrary
        p <- Gen.option(port.arbitrary)
      yield right(Origin.of(scheme, h, p))
    )

  private val token: Gen[String] =
    Gen.nonEmptyListOf(Gen.oneOf(Gen.alphaNumChar, Gen.oneOf('!', '#', '$', '&', '-', '.', '^', '_', '+'))).map(_.take(12).mkString)
  private val quoted: Gen[String] =
    Gen.listOf(Gen.oneOf(Gen.alphaNumChar, Gen.oneOf(' ', '"', '\\', ';', '=', '\t', 'é'))).map(_.take(12).mkString)

  given media: Arbitrary[MediaType] = Arbitrary
    (
      for
        top <- token.suchThat(_ != "*")
        sub <- token.suchThat(_ != "*")
        count <- Gen.choose(0, 3)
        names <- Gen.listOfN(count, token)
        values <- Gen.listOfN(count, Gen.oneOf(token, quoted))
      yield
        val params =
          names.distinctBy(world.ascii.lower).zip(values).map((n, v) => s";$n=${if MediaType.token(v) then v else MediaType.quote(v)}")
        right(MediaType.parse(s"$top/$sub${params.mkString}"))
    )
end generators
