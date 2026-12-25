---
id: data/pack-format-numbers
title: Number forms of the format keys in pack.mcmeta
area: data
source: test
game-version: "26.4"
status: draft
author: clean room session impl-gaps-34
reviewer: ""
evidence: ["PackFormatParityTest#numberFormsEqualServer"]
implemented-in: []
---

## Summary

How a 26.4 server reads a number in the format keys `min_format`, `max_format` and `formats` of an overlay entry of a data pack. An entry it can not read hides the whole pack, so `datapack list` shows the outcome. The client reads `pack_format`, `supported_formats` and the format keys of resource packs the same way.

## Behavior

1. A number is cut to its whole part, towards zero. It is not rounded, and the fraction is not a minor version.
2. An exponent is applied first: `1.29e2` and `129e0` are 129.
3. Of a whole part outside of 32 bits only the low 32 bits count, read as a signed integer. It is neither refused nor capped.
4. A number whose decimal exponent, after counting the digits behind the point, is 10000 or more in size is refused.
5. A string, a boolean, an empty list or an object without the right keys is refused, also a string that holds a number.
6. A key with the value `null` counts as absent. `null` inside a list or an integer range is refused.
7. Whether a value is negative is tested on the result of 1 to 3: `-0.5` is 0 and allowed.

## Constants and formulas

| Name | Value | Unit | Notes |
|------|-------|------|-------|
| Largest exponent | 9999 | | in size, both signs |

Result = whole part modulo 2^32, moved into −2147483648 to 2147483647.

## Data and identifiers

- `pack.mcmeta`: `overlays`, `entries`, `min_format`, `max_format`, `formats`, `min_inclusive`, `max_inclusive`.

## Edge cases

- `0129`, `+129`, `.5`, `0x81` and the bare not-a-number literal are not valid JSON: the pack is not listed.

## Test vectors

Overlay entry of a data pack, the other end being 129 or [129, 0]:

| Given | When | Then |
|-------|------|------|
| min\_format 129.0, 129.5, 129.9, 1.29e2, 129e0 | list | listed |
| min\_format "129" | list | not listed |
| min\_format 4294967425, 4294967425.5, 18446744073709551745, −4294967167 | list | listed, read as 129 |
| min\_format 9999999999999 | list | not listed, read as 1316134911 |
| min\_format [129, 1e30] | list | not listed, the minor is 1073741824 |
| min\_format [129, 1e64], [129, 1e9999], [129, −0.5] | list | listed, the minor is 0 |
| min\_format [129, 1e10000], [129, 1e-10000], [129, null] | list | not listed |
| formats null | list | listed |
| formats [80, null] | list | not listed |

## Open questions

- `pack_format` and the keys of the section `pack` itself were not observed: an error there does not hide the pack.
- Resource packs were not observed, only data packs.
