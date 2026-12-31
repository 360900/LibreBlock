---
id: command/argument-errors
title: Where a 26.4 server reports errors and completions of unfinished command arguments
area: command
source: test
game-version: "26.4"
status: draft
author: clean room session impl-fx-sweep-commands
reviewer: ""
evidence: ["CommandSuggestionParityTest#completionsEqualServer", "CommandSuggestionParityTest#errorsEqualServer", "CommandSuggestionParityTest#acceptedLikeServer", "CommandSuggestionParityTest#usageEqualsHelp"]
implemented-in: ["0e43728609"]
---

## Summary

What a 26.4 server answers to command arguments that are wrong or not finished: the error, its position and the completions. The client reads commands the same way, so its own error line and list have to agree.

## Behavior

Positions count characters from the start of the argument.

1. A command word is completed only if it starts with the typed text, ignoring case. A match behind `_`, `.` or `/` inside of the word does not count, unlike for ids.
2. Item stack: an empty component list `[]` right after the item is accepted and equals no list. With a space or a `!` inside, an empty component id is read and reported as unknown.
3. Item stack: where a component is expected and the input ends (after `[` and whitespace, after `,`, after `!`), the error is `arguments.item.component.expected` at the end. Directly after `[` it is `parsing.expected` with `]`.
4. Item predicate: an unknown item, item tag or component is reported at the position after the id, a wrong component value after the value. The completions still replace the id from its start.
5. Item predicate: where a test is expected and none starts, the error is `argument.id.invalid`, not the missing `!`. An unknown component is `arguments.item.component.unknown`, also when `~` follows.
6. An unknown id of an argument that takes an id or an inline value (such as a dialog) is reported after the id.
7. An unknown block tag is reported at the `#`.
8. In a data value, a word followed by `(` is a call, also when its `)` is missing. The call then runs with the arguments read up to there. If it fails, the error furthest to the right is reported. If it succeeds, the call's result is the value and reading goes on directly behind the word. It is never read as the plain word. This differs from command/arguments rule 69, which lets a call end with `)` only.
9. In a quoted string of a data value, a wrong escape is reported with the single letter `b`; the completions hold all escapes. The position is that of command/arguments rule 68.
10. A decimal number that is not finite is tried as a word only when no integer literal starts it: `1e999` is the integer `1`. An integer that does not fit its type (`2147483648`) fails, with `snbt.parser.infinity_not_allowed` when a non-finite decimal starts with it. A word may be followed by `(`; this agrees with command/arguments rule 65.
11. If a quoted block property name, block property value or selector option name is not closed, all its completions are offered at the end of the input, without filtering by the typed part. For the value of a block tag's property that name does not count as used yet, so `,` is offered too. command/arguments rules 59 and 77 do not cover unfinished quotes.
12. Item predicate: `~` on a component that has no predicate of its own takes any compound, also one with keys. Other values are malformed (`Not a map: ` and the value as SNBT text, such as `1b` or `[1,"b"]`). This also holds for components that can not be given to an item, such as `creative_slot_lock`. It differs from command/arguments rule 79, which calls this existence test an empty compound. An unknown name before `~` is `arguments.item.component.unknown`; the `arguments.item.predicate.unknown` of rule 79 was not seen.
13. A usage line, as the help command prints it, follows a part with a single child on to that child, and so on, until a part has several children or the command could already run. Several children are listed once as `(a|b)`, or `[a|b]` where the command could already run; a single child after such a part is written in `[]` and nothing follows it. command/arguments leaves this open (its open question 2).

## Constants and formulas

| Name | Value | Unit | Notes |
|------|-------|------|-------|

## Data and identifiers

Error keys: `arguments.item.component.expected`, `arguments.item.component.unknown`, `arguments.item.component.malformed`, `arguments.item.predicate.malformed`, `arguments.item.tag.unknown`, `argument.item.id.invalid`, `argument.id.invalid`, `argument.resource_or_id.no_such_element`, `arguments.block.tag.unknown`, `argument.literal.incorrect`, `parsing.expected`.

## Edge cases

- A space may stand between the word and `(` of a call.

## Test vectors

| Given | When | Then |
|-------|------|------|
| `gamerule respawn` | complete | `respawn_radius`, not `immediate_respawn` |
| item stack `stone[]` | read | accepted |
| item stack `stone[ ]` | read | component unknown (`minecraft:`) at 7 |
| item stack `stone[!]` | read | component unknown (`minecraft:`) at 7 |
| item stack `stone[!` | read | component expected at 7 |
| item predicate `nope` | read | item unknown at 4 |
| item predicate `*[` | read | invalid id at 2 |
| item predicate `*[foo ~1]` | read | component unknown (`minecraft:foo`) at 5 |
| item predicate `stone[damage=a]` | read | component malformed at 14 |
| item predicate `*[lore~{a:1}]` | read | accepted |
| item predicate `*[creative_slot_lock~{a:1}]` | read | accepted |
| item predicate `*[lore~1b]` | read | predicate malformed (`Not a map: 1b`) at 9 |
| block predicate `#nope` | read | tag unknown at 0 |
| data value `bool(` | read | `snbt.parser.expected_unquoted_string` at 5 |
| data value `bool("x"` | read | expected `,` at 8 |
| data value `bool(1` | read | the value of `bool(1)`, stops at 4 |
| data value `foo(1` | read | expected `.` at 5 |
| data value `"\q"` | read | expected `b` at 2 |
| data value `.5e999d x` | read | expected `(` at 8 |
| data value `2147483648e999d x` | read | non-finite at 15 |
| block `oak_log["ax` | complete | `]` and `axis=` at 11 |
| block predicate `#logs["axis"="y` | complete | `,`, `]`, `x`, `y`, `z` at 15 |
| `clone ` | usage | `<begin> <end> <destination> [filtered|masked|replace|strict]` as the server's help prints it |
| selector `@e["li` | complete | all option names at 6 |

## Open questions
