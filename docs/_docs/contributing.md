---
title: Contributing
---

## Prerequisites

- JDK 25
- Node.js 24 or newer, for the Scala.js rows
- An LLVM toolchain providing `clang`, for the Scala Native rows
- Heap for the build JVM: `SBT_OPTS="-Xmx7G -Xms2G -Xss4M"`, and `-Xmx12G` for the Scala Native rows,
  whose linker exhausts a smaller heap on the larger test binaries. A run that fails out of memory
  leaves the incremental compiler's state inconsistent in a way `clean` does not recover.

## Layout

```text
modules/
  core/          world-core          civil time, zones, calendars, identifiers, places, statutory rules
  net/           world-net           network names and addresses
  ip4s/          world-ip4s          conversions to and from ip4s
  quantity/      world-quantity      kinds, measures and quantities
  linked/        world-linked        programs linked as a consumer's release build links world, unpublished
  linked-ip4s/   world-linked-ip4s   the same for world-ip4s's conversions, unpublished
data/            the pinned upstream sources world's artefacts embed
docs/            these guides, compiled by mdoc
project/         build logic: size budgets, the linked checks, the compatibility report, the site
```

## Commands

| Command | Purpose |
|---|---|
| `sbt format` | apply scalafix, scalafmt and source headers |
| `sbt check` | verify them |
| `sbt "world-jvm/testOnly *"` | test every JVM row |
| `sbt "world-js/testOnly *"` | test every Scala.js row, fully optimised |
| `sbt "world-native/testOnly *"` | test every Scala Native row, linked in release-full mode |
| `sbt world-jvm/budgets` | measure each module's class files against its size budget |
| `sbt world-native/budgets` | the same, with the NIR budgets the Native rows produce |
| `sbt world-linked/linked` | link each program in release-full mode on Linux x86_64, run it, and check its output, that it links no `java.util.Formatter`, `java.math.BigInteger` or `java.util.regex`, and that it stays within its size bound |
| `sbt world-linked-ip4s/linked` | the same for world-ip4s's conversions, measured over a floor linked from ip4s's classpath |
| `sbt world-site/mdoc` | compile and run the guides' examples |
| `sbt world-jvm/compatReport` | print the MiMa and TASTy-MiMa report against the published baselines |

Use `testOnly *`, not `test`: `test` selects against the previous run's analysis and can report a
passing row that executed nothing. Read the executed count in every row's output. The suites test the
linked program as a consumer's release build links it, so the Scala.js and Scala Native rows take longer
than a debug link would.

A change is ready when `check`, the three test commands, the two linked checks and `world-site/mdoc`
pass. The compatibility report informs and never declines a change before 1.0.0. A size budget or a
linked program's bound is raised only with the reason for the growth.

## Code

Modules compile under `-Yexplicit-nulls -Wunused:all -Wall -Wsafe-init -Werror
-language:strictEquality`, on the main and test configurations alike. Scalafix also rejects `var`,
`null`, `throw`, `return`, `while`, `asInstanceOf`, `isInstanceOf`, default arguments, pattern `val`
bindings, `.nn`, and the regular-expression calls (`split`, `matches`, `replaceAll`, `replaceFirst`,
`java.util.regex`, `scala.util.matching`, a string literal's `.r`); a site that needs one for a measured reason carries a
`scalafix:off`/`scalafix:on` pair or `scalafix:ok` beside its reason. A Java result its specification
never makes null needs no `.nn`, and one that can be null goes through `boilerplate.nullable`. Scala
Native's `split` links its regular-expression engine whatever the separator; `world.ascii.fields` cuts
text at a character the same way.

An invisible character - a no-break space, a format control - enters a source file as a `\uXXXX`
escape, never as a literal, since it is indistinguishable from an ordinary space on screen. Visible
non-ASCII text stays literal.

A type's doors (`apply`, `of`, `parse`, `from`) and its givens, `CanEqual` among them, live in its
companion. Refusals are values of a concept's sealed `Error` family on `boilerplate.TypedError`; a
refusal's message names the constraint the input broke and never repeats the input.

## Data

Each upstream source whose data an artefact embeds is pinned in `data/upstream-pins.json`, with the
version taken and where a newer one is published. A scheduled workflow compares each pin with its
published latest and opens an issue when a source moves; a pin moves only through a reviewed change
that regenerates the data and updates its vintage.

## Pull requests

Branch, make the change with its tests, bring the guides and the Scaladoc to current, run `sbt format`,
and open the pull request once the change is ready as above.
