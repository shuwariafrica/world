# world

Civil time and zones, calendars and deadlines, identifiers, places and jurisdictions, statutory rules,
personal-data classification, quantities, and network names, as Scala 3 types for the JVM, Scala.js
and Scala Native.

`world` holds the concepts in `world-core`; `world.quantity` and `world.net` are `world-quantity` and
`world-net`, each over `world-core` alone, and `world.ip4s` converts `world-net`'s values to and from
ip4s. Every refusal is a value of its concept's sealed `Error` family.

The guides are on the [documentation site](https://dev.shuwari.africa/world/).
