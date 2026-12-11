---
title: Network names and addresses
---

`world-net` holds the values a network program names things by: addresses and their zones,
ports and endpoints, networks, MAC addresses, domain names and hosts, origins and media types.
It depends on `world-core` alone, and holds no data but IANA's special-purpose address table.

```scala mdoc:silent
import world.net.*
```

## Reading addresses from configuration

`IP.parse` reads RFC 3986's dotted IPv4 and every RFC 4291 IPv6 form, and nothing looser: the
octal, hexadecimal and short forms libc accepts are refused, so `127.1` never quietly means
loopback. A refusal says where reading stopped and never repeats the input:

```scala mdoc
IP.parse("2001:DB8:0:0:0:0:0:1").map(_.value)
IP.parse("127.1")
IP.parse("017.0.0.1")
```

`value` is RFC 5952's canonical text, which `parse` reads back. An IPv4 address and its
IPv4-mapped IPv6 form are different values, as they are on the wire; `mapped` and `unmapped`
move between them.

A zone (`fe80::1%eth0`) is not part of an address: `Scoped` holds an address with its zone, and
only an address below global scope takes one.

```scala mdoc
Scoped.parse("fe80::1%eth0").map(_.scope)
Scoped.parse("2001:db8::1%eth0")
```

## Addresses from a socket

The doors a runtime calls per datagram take `sockaddr`'s own fields, after byte-order
conversion, and build one object:

```scala mdoc
val peer = SocketAddress.v4(0xc0000201, Port.bits(443.toShort))
peer.value
```

A send reads `family`, `high`, `low`, `port` and `scopeIndex` back without building an `IP`.
`SocketAddress.v6(high, low, port, scope)` refuses a zone on a global address. `IP.of` and
`MAC.of` copy their octets out of a lent `boilerplate.Slice[Read]` and keep no reference to it.

`SocketAddress.parse` reads `address:port`, with IPv6 in brackets and any zone inside them, and
reports a part's refusal at its position in the whole text:

```scala mdoc
SocketAddress.parse("[fe80::1%7]:8080").map(_.scopeIndex)
SocketAddress.parse("2001:db8::1:80")
```

## Guarding what an address reaches

The protocol's own classes are bit tests, each answering an IPv4-mapped address as the IPv4
address it connects to:

```scala mdoc
IP.parse("::ffff:169.254.169.254").map(_.linkLocal)
IP.parse("10.1.2.3").map(a => (a.privateUse, a.loopback, a.documentation))
```

`special` finds the most specific block of IANA's special-purpose registries holding an
address, with the registries' own answers kept as given:

```scala mdoc
IP.parse("192.0.0.9").map(_.special.map(s => (s.block.value, s.reachable)))
IP.parse("8.8.8.8").map(_.special)
```

A `Network` holds its host bits zero, so `10.1.2.3/8` in configuration is refused rather than
read as `10.0.0.0/8`; `ip.network(length)` is the explicit door. Containment holds within a
family: an IPv4 network holds no IPv6 address, its mapped form included.

```scala mdoc
Network.parse("10.1.2.3/8")
for
  allowed <- Network.parse("192.0.2.0/24")
  ip      <- IP.parse("192.0.2.200")
yield allowed.contains(ip)
```

`Network.masked(base, mask)` reads an X.509 name constraint's base and mask, refusing a mask
whose ones are not contiguous.

## Interfaces

An interface's address keeps its host bits, as an `Assignment`, and names its network.
`Assignment.masked(ip, netmask)` reads what an interface table reports.

```scala mdoc
Assignment.parse("192.168.1.5/24").map(a => (a.value, a.network.value))
```

A `MAC` reads the IEEE form, the colon form socket tools print and the bare twelve digits, and
writes the IEEE form:

```scala mdoc
MAC.parse("ac:de:48:23:45:67").map(m => (m.value, m.group, m.local))
```

## Hosts and domain names

A `Domain` holds ASCII lower-case LDH labels, an internationalised label as its A-label, and a
root dot where one was written. A last label of digits alone is refused, so a dotted literal is
an address or nothing; a U-label is refused too.

`Host` is `Domain | IP`: either passes as a host with no wrapping, and a match over the two is
exhaustive. `Host.parse` reads a URI's three host forms and a bare IPv6 address, and `uri`
brackets IPv6 alone:

```scala mdoc
Host.parse("2001:db8::1").map(_.uri)
Host.parse("example.com:8080")
```

`within` is the label-boundary suffix relation, with no public-suffix list:

```scala mdoc
for
  parent <- Domain.parse("example.com")
  name   <- Domain.parse("mail.example.com")
yield name.within(parent)
```

## Origins

`Origin` is the HTML Standard's tuple origin, its default port elided, so `==` is "same
origin":

```scala mdoc
Origin.parse("HTTPS://Login.Example.com:443") == Origin.parse("https://login.example.com")
Origin.parse("null")
```

## Media types

A `MediaType` folds names and a `charset`'s value to lower case and holds parameters by name.
A quoted value refuses control characters, so `value` is always safe on a header line. A range
such as `*/*` belongs to `Accept` and is refused.

```scala mdoc
MediaType.parse("Text/HTML; Charset=\"UTF-8\"").map(_.value)
MediaType.parse("text/*")
```

A type known in source is a literal, read while compiling by the same reader:

```scala mdoc
MediaType("text/event-stream").essence
```

## Text and personal data

Every type with a text form has a named `boilerplate.ValueCodec` in its companion, reading
with its `parse` and writing its `value`. Each type has a `world.Classified` instance:
addresses, scoped addresses, endpoints, interface addresses, MAC addresses, hosts, origins and
networks are personal data; domains, media types, ports, zones and special-purpose rows are not.

## Converting to and from ip4s

`world-ip4s` converts world-net's values to ip4s's and back. World to ip4s is total wherever
ip4s holds the value, and world to ip4s and back is the identity. Reading from ip4s refuses what
world does not admit, each refusal its owner's: a zone's by `Scope`, an all-numeric host name's
by `Domain`.

```scala mdoc:silent
import world.ip4s.*
```

```scala mdoc
IP.parse("2001:db8::1").map(_.toIp4s)
```

ip4s holds a network and an interface's address alike as a `Cidr`, so the caller names which it
reads: `toNetwork` refuses host bits, `toAssignment` keeps them.
