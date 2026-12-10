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

import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).parent))
import dirtyroom
import rounds


class RoundsTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.dirty = Path(temp.name)
        self.enterContext(mock.patch.object(dirtyroom, "DIRTY", self.dirty))
        self.enterContext(mock.patch.object(rounds, "briefs", self.dirty / "briefs"))
        for folder in ("drafts/world", "reviews/world", "logs", "briefs"):
            (self.dirty / folder).mkdir(parents=True)
        self.draft, self.review = self.dirty / "drafts/world/x.md", self.dirty / "reviews/world/x.md"

    def write(self, path, text, time):
        path.write_text(text)
        os.utime(path, (time, time))

    def test_verdict(self):
        for text, expected in [("rejected\n1. a", "rejected"), ("# Review: x\n\nVerdict: rejected\n1. a", "rejected"),
                               ("Review\n\n**Verdict:** Approved", "Approved"), ("# Review\nnothing", "Review")]:
            self.review.write_text(text)
            self.assertEqual(rounds.verdict(self.review), expected)
        self.assertEqual(rounds.verdict(self.dirty / "missing.md"), "")

    def test_next_role(self):
        self.write(self.draft, "draft", 100)
        self.assertEqual(rounds.next_role("world/x"), "review")  # no review yet
        self.write(self.review, "rejected\n1. a", 200)
        self.assertEqual(rounds.next_role("world/x"), "review")  # not this driver's review
        rounds.last_review("world/x").parent.mkdir(parents=True)
        rounds.last_review("world/x").write_text("rejected\n1. a")
        self.assertEqual(rounds.next_role("world/x"), "dirty")
        self.write(self.draft, "revised", 300)
        self.assertEqual(rounds.next_role("world/x"), "review")
        self.write(self.review, "approved", 400)
        rounds.last_review("world/x").write_text("approved")
        self.assertEqual(rounds.next_role("world/x"), "stuck")

    def test_questions(self):
        log = self.dirty / "logs/dirty-a-s1.log"
        log.write_text("work\n\x1b[1mFor you to decide:\x1b[0m whether beds are in scope.")
        self.assertEqual(rounds.questions("dirty", "a-s1"), "whether beds are in scope")
        log.write_text("Nothing for you to decide.")
        self.assertIsNone(rounds.questions("dirty", "a-s1"))

    def test_fix_brief(self):
        (self.dirty / "briefs/dirty-a.md").write_text("Write one spec.")
        text = rounds.fix_brief("a", "world/x").read_text()
        self.assertIn("reviews/world/x.md", text)
        self.assertIn("Write one spec.", text)
        self.assertTrue(text.endswith('"Nothing for you to decide."'))


if __name__ == "__main__":
    unittest.main()
