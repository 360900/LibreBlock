---
id: protocol/short-name
title: One line naming the behavior
area: protocol
source: test
game-version: "1.20.4"
status: draft
author: model and session that wrote this
reviewer: ""
evidence: []
implemented-in: []
---

<!--
Rules for whoever fills this in, human or agent. `util/cleanroom/check_spec.py` enforces them.

- Describe what the game does, never how its code does it: no code, no pseudocode that mirrors its structure, no names of its classes, methods, fields or source files.
- Allowed names: namespaced ids (`minecraft:stone`), data and wire format keys needed to read or write the format, and words from this document.
- Numbers are facts: give every constant with its unit and precision.
- Each statement must be checkable. Put the inputs and expected outputs that prove it under Test vectors.
- Unknown is fine; guessing is not. Put doubts under Open questions.
- `source: test`: the behavior was observed through the parity tests, `evidence` lists them (`ClassName#method` in src/parity-test). These specs are public, in doc/specs/.
- `source: decompiled`: written in the dirty room. These never enter the repository; `evidence` stays empty.
- `area`: one of protocol, physics, world, worldgen, block, item, entity, ai, combat, inventory, crafting, redstone, fluid, light, sound, rendering, ui, data, command, other.
- `status`: draft, approved (needs `reviewer`), implemented (needs `implemented-in` commits).
-->

## Summary

What the behavior is and when it applies, in two or three sentences.

## Behavior

Numbered, precise statements, in the order things happen.

## Constants and formulas

| Name | Value | Unit | Notes |
|------|-------|------|-------|

Formulas in plain math, for example `speed = base × (1 + 0.2 × level)`.

## Data and identifiers

Ids, data format keys and wire fields involved, with their types and ranges.

## Edge cases

Limits, ordering, rounding, overflow, interaction with other behaviors.

## Test vectors

| Given | When | Then |
|-------|------|------|

## Open questions
