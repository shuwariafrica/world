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

import scala.collection.immutable.ListSet

import world.*
import world.net.Assignment
import world.net.Domain
import world.net.IP
import world.net.Network
import world.net.Scope
import world.net.Scoped
import world.net.SocketAddress

// Every text world-core reads field by field, a place found by its spelling in another case, a
// domain's labels, and the addresses world-ip4s's conversions read and build through world-net: none
// may reach the regular-expression engine on Scala Native.
@main def reads(): Unit =
  def built[A](a: Option[A], text: A => String): String = a.fold("refused")(text)
  val address = IP.parse("2001:db8::5").toOption
  val zanzibar = ISO3166.Codes("subdivision", "TZ-15")
  val places = Places.of(Placement(zanzibar, "Region", ListSet("Zanzibar"), None, Effective(Date(2020, 1, 1))))
  val read = Vector
    (
      Date.parse("2026-02-08").fold(_ => "refused", _.value),
      Time.parse("09:05:07").fold(_ => "refused", _.value),
      DateTime.parse("2026-02-08T09:05:07").fold(_ => "refused", _.value),
      YearMonth.parse("2026-07").fold(_ => "refused", _.value),
      Interval.parse("2026-01-01/2026-12-31").fold(_ => "refused", _.value),
      places.fold(_ => "refused", _.named("ZANZIBAR", Date(2026, 7, 1)).map(_.code).mkString("|")),
      Domain.parse("mail.example.com").fold(_ => "refused", _.labels.mkString("|")),
      Scope.parse("eth0").fold(_ => "refused", _.value),
      Scoped.parse("fe80::1%eth0").fold(_ => "refused", _.value),
      built(IP.parse("fe80::1").toOption.zip(Scope.parse("eth0").toOption).flatMap((ip, s) => Scoped.of(ip, s).toOption), _.value),
      SocketAddress.parse("[fe80::1%eth0]:443").fold(_ => "refused", _.value),
      Network.parse("2001:db8::/32").fold(_ => "refused", _.value),
      built(IP.parse("2001:db8::").toOption.flatMap(ip => Network.of(ip, 32).toOption), _.value),
      Assignment.parse("2001:db8::5/64").fold(_ => "refused", _.value),
      built(address.flatMap(ip => Assignment.of(ip, 64).toOption), _.value)
    )
  val expected = Vector
    (
      "2026-02-08",
      "09:05:07",
      "2026-02-08T09:05:07",
      "2026-07",
      "2026-01-01/2026-12-31",
      "TZ-15",
      "mail|example|com",
      "eth0",
      "fe80::1%eth0",
      "fe80::1%eth0",
      "[fe80::1%eth0]:443",
      "2001:db8::/32",
      "2001:db8::/32",
      "2001:db8::5/64",
      "2001:db8::5/64"
    )
  expect(read == expected, read.mkString(", "))
  read.foreach(println)
end reads

// A zone's rules written to TZif and to their wire form, and read back from each.
@main def zones(): Unit =
  val rules =
    Zone.Rules.of
      (0,
       Vector((Instant.seconds(1774746000L), 3600), (Instant.seconds(1792890000L), 0)),
       Some(Zone.Tail("<+00>0<+01>-1,M3.5.0/1,M10.5.0")))
  val read = rules.flatMap(r => Zone.Rules.parse(r.value).flatMap(p => Zone.Rules.tzif(p.tzif.toSlice)).map(_ == r))
  expect(read.contains(true), "zones")
  println(rules.fold(_ => "refused", _.value))
