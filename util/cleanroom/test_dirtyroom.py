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
import json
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

    def test_agy_model_detection_and_settings(self):
        self.assertTrue(dirtyroom.is_agy("gemini-4-neon-high"))
        self.assertTrue(dirtyroom.is_agy("agy:claude-opus-5-5-high"))
        self.assertEqual(dirtyroom.agy_slug("agy:claude-opus-5-5-high"), "claude-opus-5-5-high")
        self.assertFalse(dirtyroom.is_agy("claude-opus-5-5"))
        self.assertFalse(dirtyroom.is_agy("provider/model"))

        dirty_cfg = json.loads(dirtyroom.agy_dirty_settings())
        self.assertTrue(dirty_cfg["enableTerminalSandbox"])
        self.assertEqual(dirty_cfg["toolPermission"], "proceed-in-sandbox")
        self.assertIn(f"write_file({self.dirty})", dirty_cfg["permissions"]["allow"])
        self.assertIn(f"read_file({dirtyroom.REPO})", dirty_cfg["permissions"]["deny"])

        tree = self.dirty / "worktree"
        clean_cfg = json.loads(dirtyroom.agy_clean_settings(tree))
        self.assertTrue(clean_cfg["enableTerminalSandbox"])
        self.assertEqual(clean_cfg["toolPermission"], "proceed-in-sandbox")
        self.assertIn("command(./gradlew)", clean_cfg["permissions"]["allow"])
        self.assertIn(f"write_file({tree})", clean_cfg["permissions"]["allow"])
        self.assertIn(f"read_file({self.dirty})", clean_cfg["permissions"]["deny"])
        self.assertIn(f"write_file({self.dirty})", clean_cfg["permissions"]["deny"])

    def test_pick_agy_rotates_and_sticks(self):
        current = self.dirty / "agy-model"
        self.enterContext(mock.patch.object(dirtyroom, "CURRENT", current))
        full, empty = [0.9, 100.0], [0.0, 200.0]
        quota = lambda gemini, claude: {"gemini-5h": gemini, "gemini-weekly": full, "3p-5h": claude, "3p-weekly": full}
        with mock.patch.object(dirtyroom, "agy_quota", return_value=quota(empty, full)):
            self.assertEqual(dirtyroom.pick_agy(), ("claude-opus-5-5-high", 0.0))
        with mock.patch.object(dirtyroom, "agy_quota", return_value=quota(full, full)):
            self.assertEqual(dirtyroom.pick_agy()[0], "claude-opus-5-5-high")  # sticks while it has quota
        with mock.patch.object(dirtyroom, "agy_quota", return_value=quota(full, empty)):
            self.assertEqual(dirtyroom.pick_agy()[0], "gemini-4-neon-high")
        self.assertEqual(current.read_text(), "gemini-4-neon-high")
        with mock.patch.object(dirtyroom, "agy_quota", return_value=quota(empty, [0.01, 150.0])):
            self.assertEqual(dirtyroom.pick_agy(), (None, 150.0))

    def test_run_agy_parses_stream_and_cleans_conversation(self):
        stream = "\n".join([
            json.dumps({"event": "init", "conversation_id": "conv-123"}),
            json.dumps({"event": "result", "result": {"conversation_id": "conv-123", "status": "SUCCESS", "response": "done"}}),
        ]) + "\n"
        fake_proc = mock.MagicMock(stdin=io.StringIO(), stdout=io.StringIO(stream), stderr=io.StringIO(""), returncode=0)
        with mock.patch("subprocess.Popen", return_value=fake_proc), mock.patch("subprocess.run") as clean_run:
            code, resp, diag = dirtyroom.run_agy("gemini-4-neon-high", "hello", self.dirty, {}, "{}", clean_conv=True)
        self.assertEqual((code, resp, diag), (0, "done", ""))
        clean_run.assert_called_once_with(["agy", "conversations", "clean", "--yes", "conv-123"], capture_output=True)


if __name__ == "__main__":
    unittest.main()
