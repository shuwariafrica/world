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

import world.ip4s.*
import world.net.*

// A program whose result is wrong exits non-zero, so a link that kept nothing cannot pass.
def expect(ok: Boolean, what: String): Unit =
  if !ok then
    System.err.println("wrong result: " + what)
    sys.exit(1)

// The size the conversion is measured over: a program that prints a line and reaches no world code,
// linked from the same classpath, which ip4s's dependencies widen.
@main def floor(): Unit = println("floor")

// Every door of world-ip4s's that carries an IPv6 address, called both ways where it goes both ways: addresses,
// scoped addresses, socket addresses over a plain and a scoped address, a host, and a network and an assignment
// read back from ip4s's CIDRs. Native links only what a program reaches, so each door is called, and each result
// is checked, so a link that kept nothing cannot pass.
@main def conversion(): Unit =
  def same(text: String): Boolean =
    IP.parse(text).exists(a => a.toIp4s.toWorld.exists { case b: IP => b == a; case _: Scoped => false })
  val addresses = same("192.0.2.1") && same("2001:db8::8000:0:0:1") && same("::ffff:192.0.2.1")
  val scoped = Scoped.parse("fe80::1%eth0").exists(s => s.toIp4s.toWorld.exists { case z: Scoped => z == s; case _: IP => false })
  val endpoint = SocketAddress.parse("[fe80::1%eth0]:443").exists(s => s.toIp4s.toWorld.exists(_ == s))
  val plainEndpoint = SocketAddress.parse("[2001:db8::1]:443").exists(s => s.toIp4s.toWorld.exists(_ == s))
  val network = Network.parse("2001:db8::/32").exists(n => n.toIp4s.toNetwork.exists(_ == n))
  val assignment = Assignment.parse("2001:db8::5/64").exists(a => a.toIp4s.toAssignment.exists(_ == a))
  val host = Host.parse("2001:db8::1").exists(h => h.toIp4s.flatMap(_.toWorld).exists(_.uri == h.uri))
  expect(addresses && scoped && endpoint && plainEndpoint && network && assignment && host, "conversion")
  println("conversion")
end conversion
