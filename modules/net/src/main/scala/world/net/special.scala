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
import world.Vintage
import world.YearMonth

/** A special-purpose address block as IANA's registries record it (RFC 6890, updated by RFC 8190):
  * what the block is for, and whether an address in it is valid as a source or a destination,
  * forwardable, globally reachable, or reserved by the protocol itself. The registries' own answers
  * are kept, `N/A` and a terminated block's unrecorded fields included, with each footnote's text
  * once per row.
  */
final case class Special private (
  block: Network,
  name: String,
  reference: String,
  allocated: YearMonth,
  terminated: Option[YearMonth],
  source: Special.Answer,
  destination: Special.Answer,
  forwardable: Special.Answer,
  reachable: Special.Answer,
  reserved: Special.Answer,
  notes: List[String]
) derives CanEqual

object Special:
  given classified: Classified[Special] = Classified(Classification.None)

  /** A registry's answer for one field. */
  enum Answer derives CanEqual:
    case Yes
    case No

    /** `N/A`: the registry records that the field does not apply. */
    case Inapplicable

    /** Empty: a terminated block whose fields the registry no longer records. */
    case Unrecorded

  /** The registries' releases the rows were taken from: what a support trail cites beside an answer. */
  def vintages: Vector[Vintage] = Vector
    (
      Vintage
        (
          "IPv4 Special-Purpose Address Space",
          "https://www.iana.org/assignments/iana-ipv4-special-registry/iana-ipv4-special-registry.xml",
          "2026-12-08"
        ),
      Vintage
        (
          "IPv6 Special-Purpose Address Space",
          "https://www.iana.org/assignments/iana-ipv6-special-registry/iana-ipv6-special-registry.xml",
          "2025-10-09"
        )
    )

  // Every row's block parses, which the suites check row by row.
  private def row
      (
        block: String,
        name: String,
        reference: String,
        allocated: YearMonth,
        terminated: Option[YearMonth],
        source: Answer,
        destination: Answer,
        forwardable: Answer,
        reachable: Answer,
        reserved: Answer,
        notes: List[String]
      ): Special =
    Special
      (
        Network.parse(block).toOption.get,
        name,
        reference,
        allocated,
        terminated,
        source,
        destination,
        forwardable,
        reachable,
        reserved,
        notes
      )

  /** Every row, IPv4 then IPv6, in the registries' order; a row naming two blocks is two rows. */
  val all: IArray[Special] =
    // Filled by index with footnotes as lists: vectors built from varargs cost every Native
    // program that asks whether an address is special 186 KB.
    val rows = new Array[Special](51)
    rows(0) = row
      ("0.0.0.0/8",
       "\"This network\"",
       "[RFC791], Section 3.2",
       YearMonth("1981-09"),
       None,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.Yes,
       Nil)
    rows(1) = row
      (
        "0.0.0.0/32",
        "\"This host on this network\"",
        "[RFC1122], Section 3.2.1.3",
        YearMonth("1981-09"),
        None,
        Answer.Yes,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.Yes,
        Nil
      )
    rows(2) = row
      ("10.0.0.0/8", "Private-Use", "[RFC1918]", YearMonth("1996-02"), None, Answer.Yes, Answer.Yes, Answer.Yes, Answer.No, Answer.No, Nil)
    rows(3) = row
      ("100.64.0.0/10",
       "Shared Address Space",
       "[RFC6598]",
       YearMonth("2012-04"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Nil)
    rows(4) = row
      (
        "127.0.0.0/8",
        "Loopback",
        "[RFC1122], Section 3.2.1.3",
        YearMonth("1981-09"),
        None,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.Yes,
        "Several protocols have been granted exceptions to this rule. For examples, see RFC8029 and RFC5884." :: Nil
      )
    rows(5) = row
      ("169.254.0.0/16",
       "Link Local",
       "[RFC3927]",
       YearMonth("2005-05"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Answer.Yes,
       Nil)
    rows(6) = row
      ("172.16.0.0/12",
       "Private-Use",
       "[RFC1918]",
       YearMonth("1996-02"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Nil)
    rows(7) = row
      (
        "192.0.0.0/24",
        "IETF Protocol Assignments",
        "[RFC6890], Section 2.1",
        YearMonth("2010-01"),
        None,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.No,
        "Not useable unless by virtue of a more specific reservation." :: Nil
      )
    rows(8) = row
      ("192.0.0.0/29",
       "IPv4 Service Continuity Prefix",
       "[RFC7335]",
       YearMonth("2011-06"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Nil)
    rows(9) = row
      (
        "192.0.0.8/32",
        "IPv4 dummy address",
        "[RFC7600][RFC-ietf-intarea-v4-via-v6-12]",
        YearMonth("2015-03"),
        None,
        Answer.Yes,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.No,
        Nil
      )
    rows(10) = row
      ("192.0.0.9/32",
       "Port Control Protocol Anycast",
       "[RFC7723]",
       YearMonth("2015-10"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Nil)
    rows(11) = row
      (
        "192.0.0.10/32",
        "Traversal Using Relays around NAT Anycast",
        "[RFC8155]",
        YearMonth("2017-02"),
        None,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.No,
        Nil
      )
    rows(12) = row
      (
        "192.0.0.170/32",
        "NAT64/DNS64 Discovery",
        "[RFC8880][RFC7050], Section 2.2",
        YearMonth("2013-02"),
        None,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.Yes,
        Nil
      )
    rows(13) = row
      (
        "192.0.0.171/32",
        "NAT64/DNS64 Discovery",
        "[RFC8880][RFC7050], Section 2.2",
        YearMonth("2013-02"),
        None,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.Yes,
        Nil
      )
    rows(14) = row
      ("192.0.2.0/24",
       "Documentation (TEST-NET-1)",
       "[RFC5737]",
       YearMonth("2010-01"),
       None,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Nil)
    rows(15) = row
      ("192.31.196.0/24",
       "AS112-v4",
       "[RFC7535]",
       YearMonth("2014-12"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Nil)
    rows(16) = row
      ("192.52.193.0/24", "AMT", "[RFC7450]", YearMonth("2014-12"), None, Answer.Yes, Answer.Yes, Answer.Yes, Answer.Yes, Answer.No, Nil)
    rows(17) = row
      (
        "192.88.99.0/24",
        "Deprecated (6to4 Relay Anycast)",
        "[RFC7526]",
        YearMonth("2001-06"),
        Some(YearMonth("2015-03")),
        Answer.Unrecorded,
        Answer.Unrecorded,
        Answer.Unrecorded,
        Answer.Unrecorded,
        Answer.Unrecorded,
        Nil
      )
    rows(18) = row
      ("192.88.99.2/32",
       "6a44-relay anycast address",
       "[RFC6751]",
       YearMonth("2012-10"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Nil)
    rows(19) = row
      ("192.168.0.0/16",
       "Private-Use",
       "[RFC1918]",
       YearMonth("1996-02"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Nil)
    rows(20) = row
      ("192.175.48.0/24",
       "Direct Delegation AS112 Service",
       "[RFC7534]",
       YearMonth("1996-01"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Nil)
    rows(21) = row
      ("198.18.0.0/15",
       "Benchmarking",
       "[RFC2544]",
       YearMonth("1999-03"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Nil)
    rows(22) = row
      ("198.51.100.0/24",
       "Documentation (TEST-NET-2)",
       "[RFC5737]",
       YearMonth("2010-01"),
       None,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Nil)
    rows(23) = row
      ("203.0.113.0/24",
       "Documentation (TEST-NET-3)",
       "[RFC5737]",
       YearMonth("2010-01"),
       None,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Nil)
    rows(24) = row
      ("240.0.0.0/4",
       "Reserved",
       "[RFC1112], Section 4",
       YearMonth("1989-08"),
       None,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.Yes,
       Nil)
    rows(25) = row
      (
        "255.255.255.255/32",
        "Limited Broadcast",
        "[RFC8190] [RFC919], Section 7",
        YearMonth("1984-10"),
        None,
        Answer.No,
        Answer.Yes,
        Answer.No,
        Answer.No,
        Answer.Yes,
        Nil
      )
    rows(26) = row
      ("::1/128", "Loopback Address", "[RFC4291]", YearMonth("2006-02"), None, Answer.No, Answer.No, Answer.No, Answer.No, Answer.Yes, Nil)
    rows(27) = row
      ("::/128",
       "Unspecified Address",
       "[RFC4291]",
       YearMonth("2006-02"),
       None,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.Yes,
       Nil)
    rows(28) = row
      ("::ffff:0:0/96",
       "IPv4-mapped Address",
       "[RFC4291]",
       YearMonth("2006-02"),
       None,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.Yes,
       Nil)
    rows(29) = row
      ("64:ff9b::/96",
       "IPv4-IPv6 Translat.",
       "[RFC6052]",
       YearMonth("2010-10"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Nil)
    rows(30) = row
      ("64:ff9b:1::/48",
       "IPv4-IPv6 Translat.",
       "[RFC8215]",
       YearMonth("2017-06"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Nil)
    rows(31) = row
      ("100::/64",
       "Discard-Only Address Block",
       "[RFC6666]",
       YearMonth("2012-06"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Nil)
    rows(32) = row
      ("100:0:0:1::/64",
       "Dummy IPv6 Prefix",
       "[RFC9780]",
       YearMonth("2025-04"),
       None,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Nil)
    rows(33) = row
      (
        "2001::/23",
        "IETF Protocol Assignments",
        "[RFC2928]",
        YearMonth("2000-09"),
        None,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.No,
        Answer.No,
        "Unless allowed by a more specific allocation." :: Nil
      )
    rows(34) = row
      (
        "2001::/32",
        "TEREDO",
        "[RFC4380] [RFC8190]",
        YearMonth("2006-01"),
        None,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.Inapplicable,
        Answer.No,
        "See Section 5 of RFC4380 for details." :: Nil
      )
    rows(35) = row
      ("2001:1::1/128",
       "Port Control Protocol Anycast",
       "[RFC7723]",
       YearMonth("2015-10"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Nil)
    rows(36) = row
      (
        "2001:1::2/128",
        "Traversal Using Relays around NAT Anycast",
        "[RFC8155]",
        YearMonth("2017-02"),
        None,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.No,
        Nil
      )
    rows(37) = row
      (
        "2001:1::3/128",
        "DNS-SD Service Registration Protocol Anycast",
        "[RFC9665]",
        YearMonth("2024-04"),
        None,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.No,
        Nil
      )
    rows(38) = row
      ("2001:2::/48",
       "Benchmarking",
       "[RFC5180][RFC Errata 1752]",
       YearMonth("2008-04"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Nil)
    rows(39) = row
      ("2001:3::/32", "AMT", "[RFC7450]", YearMonth("2014-12"), None, Answer.Yes, Answer.Yes, Answer.Yes, Answer.Yes, Answer.No, Nil)
    rows(40) = row
      ("2001:4:112::/48",
       "AS112-v6",
       "[RFC7535]",
       YearMonth("2014-12"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Nil)
    rows(41) = row
      (
        "2001:10::/28",
        "Deprecated (previously ORCHID)",
        "[RFC4843]",
        YearMonth("2007-03"),
        Some(YearMonth("2014-03")),
        Answer.Unrecorded,
        Answer.Unrecorded,
        Answer.Unrecorded,
        Answer.Unrecorded,
        Answer.Unrecorded,
        Nil
      )
    rows(42) = row
      ("2001:20::/28", "ORCHIDv2", "[RFC7343]", YearMonth("2014-07"), None, Answer.Yes, Answer.Yes, Answer.Yes, Answer.Yes, Answer.No, Nil)
    rows(43) = row
      (
        "2001:30::/28",
        "Drone Remote ID Protocol Entity Tags (DETs) Prefix",
        "[RFC9374]",
        YearMonth("2022-12"),
        None,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.No,
        Nil
      )
    rows(44) = row
      ("2001:db8::/32",
       "Documentation",
       "[RFC3849]",
       YearMonth("2004-07"),
       None,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Answer.No,
       Nil)
    rows(45) = row
      (
        "2002::/16",
        "6to4",
        "[RFC3056]",
        YearMonth("2001-02"),
        None,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.Inapplicable,
        Answer.No,
        "See RFC3056 for details." :: Nil
      )
    rows(46) = row
      (
        "2620:4f:8000::/48",
        "Direct Delegation AS112 Service",
        "[RFC7534]",
        YearMonth("2011-05"),
        None,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.No,
        Nil
      )
    rows(47) = row
      ("3fff::/20", "Documentation", "[RFC9637]", YearMonth("2024-07"), None, Answer.No, Answer.No, Answer.No, Answer.No, Answer.No, Nil)
    rows(48) = row
      ("5f00::/16",
       "Segment Routing (SRv6) SIDs",
       "[RFC9602]",
       YearMonth("2024-04"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Nil)
    rows(49) = row
      (
        "fc00::/7",
        "Unique-Local",
        "[RFC4193] [RFC8190]",
        YearMonth("2005-10"),
        None,
        Answer.Yes,
        Answer.Yes,
        Answer.Yes,
        Answer.No,
        Answer.No,
        "See RFC4193 for more details on the routability of Unique-Local addresses. The Unique-Local prefix is drawn from the IPv6 Global Unicast Address range, but is specified as not globally routed." :: Nil
      )
    rows(50) = row
      ("fe80::/10",
       "Link-Local Unicast",
       "[RFC4291]",
       YearMonth("2006-02"),
       None,
       Answer.Yes,
       Answer.Yes,
       Answer.No,
       Answer.No,
       Answer.Yes,
       Nil)
    IArray.unsafeFromArray(rows)
  end all

  /** The most specific block holding `ip` (`192.0.0.9/32` inside `192.0.0.0/24`), where a registry
    * lists one. Multicast is in neither registry: [[IP.multicast]] answers it.
    */
  def at(ip: IP): Option[Special] =
    // One pass holding the best row's index, wrapped once: a guard asks this of every address it
    // screens.
    // scalafix:off DisableSyntax.var, DisableSyntax.while
    var best = -1
    var i = 0
    while i < all.length do
      if all(i).block.contains(ip) && (best < 0 || all(best).block.length < all(i).block.length) then best = i
      i += 1
    // scalafix:on DisableSyntax.var, DisableSyntax.while
    if best < 0 then None else Some(all(best))
end Special

extension (ip: IP)
  /** The special-purpose block this address lies in, where one holds it. */
  def special: Option[Special] = Special.at(ip)
