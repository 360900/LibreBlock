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
from unittest import mock

sys.path.insert(0, str(Path(__file__).parent))
import dirtyroom


class AgentTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.dirty = Path(temp.name)
        self.enterContext(mock.patch.object(dirtyroom, "DIRTY", self.dirty))
        self.enterContext(mock.patch.dict(os.environ, {"LIBREBLOCK_AGENT_MODEL": "provider/model", "LIBREBLOCK_FALLBACK_MODEL": ""}))
        self.drafts = {spec: self.dirty / "drafts" / f"{spec}.md" for spec in ("a/reviewed", "b/revised")}
        for spec, path in self.drafts.items():
            path.parent.mkdir(parents=True)
            path.write_text(f"{spec} before\n")
            os.utime(path, (1_000_000_000, 1_000_000_000))

    def run_agent(self, role, spec=None):
        def edit(*_):  # the agent's edit and, meanwhile, another agent's revision
            for name, path in self.drafts.items():
                path.write_text(f"{name} after\n")
            return 0, None
        with mock.patch.object(dirtyroom, "run_agent", edit), redirect_stdout(io.StringIO()) as output, redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit):
                dirtyroom.agent(role, "name", Path("brief.md"), spec)
        return output.getvalue().split()

    def test_prereview_reverts_only_its_draft(self):
        self.assertEqual(self.run_agent("prereview", "a/reviewed"), ["b/revised"])
        self.assertEqual(self.drafts["a/reviewed"].read_text(), "a/reviewed before\n")
        self.assertEqual(self.drafts["a/reviewed"].stat().st_mtime, 1_000_000_000)
        self.assertEqual(self.drafts["b/revised"].read_text(), "b/revised after\n")

    def test_prereview_without_spec_reverts_every_draft(self):
        self.assertEqual(self.run_agent("prereview"), [])
        for spec, path in self.drafts.items():
            self.assertEqual(path.read_text(), f"{spec} before\n")

    def test_revision_keeps_replaced_versions(self):
        self.assertEqual(self.run_agent("dirty"), ["a/reviewed", "b/revised"])
        for spec in self.drafts:
            self.assertEqual([path.read_text() for path in (self.dirty / "history" / spec).iterdir()], [f"{spec} before\n"])


if __name__ == "__main__":
    unittest.main()
