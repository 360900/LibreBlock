#  LibreBlock
#  Copyright (C) 2026 LibreBlock contributors
#
#  This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
#  This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
#
#  You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
#
#  This software is not affiliated with Mojang AB, the original developer of Minecraft.

import io
import os
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path
from typing import Optional, Sequence, Tuple

sys.path.insert(0, str(Path(__file__).parent))
import check_spec

DRAFT = """\
---
id: protocol/example-behavior
title: Example behavior
area: protocol
source: decompiled
game-version: "1.20.4"
status: draft
author: spec author
reviewer: ""
evidence: []
implemented-in: []
---

## Summary

Something happens.

## Behavior

1. Nothing happens.

## Constants and formulas

| Name | Value | Unit | Notes |
|------|-------|------|-------|

## Data and identifiers

None.

## Edge cases

None.

## Test vectors

| Given | When | Then |
|-------|-------|------|
| stone | mined | drops cobblestone |

## Open questions

None.
"""


class CheckSpecTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.dir = Path(self.temp.name)

    def tearDown(self) -> None:
        self.temp.cleanup()

    def write(self, text: str, name: str = "spec.md") -> Path:
        path = self.dir / name
        path.write_text(text, encoding="utf-8")
        return path

    def run_check(self, paths: Sequence[Path], args: Sequence[str] = (), cwd: Optional[Path] = None) -> Tuple[int, str, str]:
        output = io.StringIO()
        errors = io.StringIO()
        previous = os.getcwd()
        if cwd is not None:
            os.chdir(cwd)
        try:
            with redirect_stdout(output), redirect_stderr(errors):
                code = check_spec.main(list(args) + [str(path) for path in paths])
        finally:
            os.chdir(previous)
        return code, output.getvalue(), errors.getvalue()

    def approved(self) -> str:
        return (
            DRAFT.replace("source: decompiled", "source: test")
            .replace("status: draft", "status: approved")
            .replace('reviewer: ""', "reviewer: A reviewer")
            .replace("evidence: []", "evidence: [ExampleParityTest#checksStone]")
        )

    def test_valid_draft_passes(self) -> None:
        code, output, errors = self.run_check([self.write(DRAFT)])
        self.assertEqual(code, 0)
        self.assertEqual(output, "")
        self.assertEqual(errors, "")

    def test_valid_approved_public_test_passes(self) -> None:
        spec = self.write(self.approved())
        test_file = self.dir / "src/parity-test/example/ExampleParityTest.kt"
        test_file.parent.mkdir(parents=True)
        test_file.write_text("class ExampleParityTest\n", encoding="utf-8")
        code, output, _ = self.run_check([spec], ["--public"], cwd=self.dir)
        self.assertEqual(code, 0)
        self.assertEqual(output, "")

    def test_front_matter_errors(self) -> None:
        cases = [
            ("unknown-key", [("implemented-in: []\n", "implemented-in: []\nfoo: bar\n")], "unknown key"),
            ("missing-key", [("title: Example behavior\n", "")], "missing key"),
            ("invalid-area", [("area: protocol", "area: nonsense")], "invalid area"),
            ("invalid-id", [("id: protocol/example-behavior", "id: example")], "id must look like"),
            ("id-prefix", [("id: protocol/example-behavior", "id: physics/example-behavior")], "id prefix must match area"),
            ("invalid-source", [("source: decompiled", "source: guess")], "source must be test or decompiled"),
            ("invalid-status", [("status: draft", "status: done")], "status must be draft"),
            ("empty-title", [("title: Example behavior", 'title: ""')], "title is required"),
            ("empty-author", [("author: spec author", 'author: ""')], "author is required"),
            ("empty-version", [('game-version: "1.20.4"', 'game-version: ""')], "game-version is required"),
            ("no-reviewer", [("status: draft", "status: approved")], "reviewer is required"),
            ("no-commits", [
                ("status: draft", "status: implemented"),
                ('reviewer: ""', "reviewer: A reviewer"),
            ], "implemented-in is required"),
            ("bad-commit", [
                ("status: draft", "status: implemented"),
                ('reviewer: ""', "reviewer: A reviewer"),
                ("implemented-in: []", "implemented-in: [abc123]"),
            ], "hex commits"),
            ("empty-evidence", [("source: decompiled", "source: test")], "evidence is required"),
            ("bad-evidence", [
                ("source: decompiled", "source: test"),
                ("evidence: []", "evidence: [ExampleParityTest#BadMethod]"),
            ], "evidence must be ClassName#method"),
            ("decompiled-evidence", [
                ("evidence: []", "evidence: [ExampleParityTest#checksStone]"),
            ], "decompiled specs must not have evidence"),
        ]
        for name, changes, expected in cases:
            with self.subTest(name):
                text = DRAFT
                for old, new in changes:
                    self.assertIn(old, text)
                    text = text.replace(old, new)
                path = self.write(text, name + ".md")
                code, output, _ = self.run_check([path])
                self.assertEqual(code, 1)
                self.assertIn("error:", output)
                self.assertIn(expected, output)

    def test_wrong_heading_order(self) -> None:
        text = DRAFT.replace("## Summary", "## TEMP").replace("## Behavior", "## Summary").replace("## TEMP", "## Behavior")
        code, output, _ = self.run_check([self.write(text)])
        self.assertEqual(code, 1)
        self.assertIn("expected heading", output)

    def test_fenced_code(self) -> None:
        text = DRAFT.replace("1. Nothing happens.\n", "1. Nothing happens.\n\n```\ncode\n```\n")
        code, output, _ = self.run_check([self.write(text)])
        self.assertEqual(code, 1)
        self.assertIn("fenced code", output)

    def test_code_like_patterns(self) -> None:
        patterns = [
            "stop;", "{", "}", "Thing.run(", "return (x)", "if (x)",
            "new Thing", "a == b", "a != b", "a && b", "a || b", "a -> b",
            "a => b", "a++", "a += b", "a -= b", "a *= b", "a /= b",
        ]
        for index, pattern in enumerate(patterns):
            with self.subTest(pattern):
                text = DRAFT.replace("1. Nothing happens.\n", "1. Nothing happens.\n\n" + pattern + "\n")
                path = self.write(text, "pattern%d.md" % index)
                code, output, _ = self.run_check([path])
                self.assertEqual(code, 1)
                self.assertIn("code-like syntax", output)

    def test_symbols_and_warnings(self) -> None:
        text = DRAFT.replace("1. Nothing happens.\n", "1. Nothing happens.\n\nThe playerHealth value is visible.\n")
        path = self.write(text)
        code, output, _ = self.run_check([path])
        self.assertEqual(code, 0)
        self.assertIn("warning:", output)
        self.assertIn("looks like a code identifier", output)

        symbols = self.write("# names\nplayerHealth\n", "symbols.txt")
        code, output, _ = self.run_check([path], ["--symbols", str(symbols)])
        self.assertEqual(code, 1)
        self.assertIn("error:", output)
        self.assertIn("is a name from the game's code", output)

        snake = self.write(DRAFT.replace("1. Nothing happens.\n", "1. Nothing happens.\n\nThe tick_count value is visible.\n"), "snake.md")
        code, output, _ = self.run_check([snake])
        self.assertEqual(code, 0)
        self.assertEqual(output, "")

    def test_namespaced_ids_and_urls_not_flagged(self) -> None:
        text = DRAFT.replace(
            "1. Nothing happens.\n",
            "1. Nothing happens.\n\nUse minecraft:stone from https://example.com/playerHealth and acme:gear/iron_sword in the wire format.\n",
        )
        code, output, _ = self.run_check([self.write(text)])
        self.assertEqual(code, 0)
        self.assertEqual(output, "")

    def test_public_rejects_decompiled(self) -> None:
        code, output, _ = self.run_check([self.write(DRAFT)], ["--public"])
        self.assertEqual(code, 1)
        self.assertIn("public specs must use source: test", output)

    def test_strict_turns_warnings_into_failure(self) -> None:
        text = DRAFT.replace("1. Nothing happens.\n", "1. Nothing happens.\n\nThe playerHealth value is visible.\n")
        path = self.write(text)
        code, _, _ = self.run_check([path])
        self.assertEqual(code, 0)
        code, output, _ = self.run_check([path], ["--strict"])
        self.assertEqual(code, 1)
        self.assertIn("warning:", output)

    def test_template_skipped(self) -> None:
        template = self.dir / "nested/TEMPLATE.md"
        template.parent.mkdir()
        template.write_text("not a spec\n", encoding="utf-8")
        code, output, _ = self.run_check([template])
        self.assertEqual(code, 0)
        self.assertEqual(output, "")
        code, output, _ = self.run_check([self.dir])
        self.assertEqual(code, 0)
        self.assertEqual(output, "")

    def test_html_comments_ignored(self) -> None:
        comment = "<!--\n## Bogus\n```\ncode;\n```\nplayerHealth == other\n-->\n"
        text = DRAFT.replace("1. Nothing happens.\n", "1. Nothing happens.\n\n" + comment)
        code, output, _ = self.run_check([self.write(text)])
        self.assertEqual(code, 0)
        self.assertEqual(output, "")

    def test_block_lists(self) -> None:
        text = (
            self.approved()
            .replace("status: approved", "status: implemented")
            .replace("evidence: [ExampleParityTest#checksStone]", "evidence:\n  - ExampleParityTest#checksStone")
            .replace("implemented-in: []", "implemented-in:\n  - abcdef1")
        )
        spec = self.write(text)
        test_file = self.dir / "src/parity-test/example/ExampleParityTest.kt"
        test_file.parent.mkdir(parents=True)
        test_file.write_text("class ExampleParityTest\n", encoding="utf-8")
        code, output, _ = self.run_check([spec], ["--public"], cwd=self.dir)
        self.assertEqual(code, 0)
        self.assertEqual(output, "")


if __name__ == "__main__":
    unittest.main()
