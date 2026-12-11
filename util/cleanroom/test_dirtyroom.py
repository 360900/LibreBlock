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

import datetime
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
            return 0, None, False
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

        (home := self.dirty / "agy").mkdir()
        (home / "brain").mkdir()
        (home / "history.jsonl").write_text("dirty")
        (home / "login").write_text("token")
        with mock.patch.object(dirtyroom, "AGY_HIDDEN", (self.dirty, home / "brain", home / "history.jsonl", home / "missing")):
            (empty := self.dirty / "empty").mkdir()
            args = dirtyroom.bwrap(dirtyroom.AGY_HIDDEN, empty)
        self.assertEqual(args[:5] + args[-1:], ["bwrap", "--die-with-parent", "--dev-bind", "/", "/", "--"])
        self.assertIn(["--tmpfs", str(self.dirty)], [args[i:i + 2] for i in range(len(args))])
        self.assertIn(["--bind", str(empty / "history.jsonl"), str(home / "history.jsonl")], [args[i:i + 3] for i in range(len(args))])
        self.assertEqual((empty / "history.jsonl").read_text(), "")
        self.assertNotIn(str(home / "login"), args)
        self.assertNotIn(str(home / "missing"), args)

    def test_pick_rotates_and_sticks(self):
        self.enterContext(mock.patch.object(dirtyroom, "CURRENT", self.dirty / "agent-model"))
        self.enterContext(mock.patch.object(dirtyroom, "LIMITS", self.dirty / "limits.json"))
        (claude_agent, neon, agy, agy_neon), (anthropic,) = dirtyroom.ROTATION, dirtyroom.LAST_RESORT
        quota = {"3p-5h": [0.9, 100.0], "3p-weekly": [0.9, 100.0], "gemini-5h": [0.9, 100.0], "gemini-weekly": [0.9, 100.0]}
        self.enterContext(mock.patch.object(dirtyroom, "agy_quota", return_value=quota))
        self.assertEqual(dirtyroom.pick(), (claude_agent, 0.0))
        dirtyroom.mark_limited(claude_agent, 1e10)
        self.assertEqual(dirtyroom.pick()[0], neon)
        dirtyroom.mark_limited(claude_agent, 1.0)  # reset: neon stays current
        self.assertEqual(dirtyroom.pick()[0], neon)
        dirtyroom.mark_limited(neon, 1e10)
        self.assertEqual(dirtyroom.pick()[0], agy)
        dirtyroom.mark_limited(claude_agent, 1e10)
        quota["3p-5h"] = [0.0, 2e10]  # agy's Opus out of quota
        self.assertEqual(dirtyroom.pick()[0], agy_neon)
        quota["gemini-weekly"] = [0.0, 2e10]  # agy's Gemini too
        self.assertEqual(dirtyroom.pick()[0], anthropic)
        dirtyroom.mark_limited(neon, 1.0)
        self.assertEqual(dirtyroom.pick()[0], neon)  # back off the paid model as soon as a flat-rate one resets
        dirtyroom.mark_limited(neon, 1e10)
        dirtyroom.mark_limited(anthropic, 3e10)
        self.assertEqual(dirtyroom.pick(), (None, 1e10))

    def test_agent_moves_to_the_next_model_on_a_limit(self):
        self.enterContext(mock.patch.object(dirtyroom, "CURRENT", self.dirty / "agent-model"))
        self.enterContext(mock.patch.object(dirtyroom, "LIMITS", self.dirty / "limits.json"))
        self.enterContext(mock.patch.dict(os.environ, {"LIBREBLOCK_AGENT_MODEL": "auto"}))
        runs = mock.MagicMock(side_effect=[(1, None, True), (1, 1e10, False), (0, None, False)])
        with mock.patch.object(dirtyroom, "run_clean", runs), mock.patch.object(dirtyroom.time, "sleep"), \
                self.assertRaises(SystemExit) as end, redirect_stderr(io.StringIO()):
            dirtyroom.agent("clean", "impl-x", Path("brief.md"))
        self.assertEqual(end.exception.code, 0)
        self.assertEqual([call.args[2] for call in runs.call_args_list], [dirtyroom.ROTATION[0], *dirtyroom.ROTATION[:2]])  # a rerun, then the next model

    def test_run_opencode_stops_a_hung_run(self):
        with mock.patch.object(dirtyroom, "IDLE", 1):
            code, _, diag = dirtyroom.run_opencode(["sh", "-c", "sleep 30"], "", self.dirty, dict(os.environ))
        self.assertEqual(code, -9)
        self.assertTrue(dirtyroom.outcome("claude-agent/opus#high", code, diag)[2])
        self.assertTrue(dirtyroom.outcome("claude-agent/opus#high", 1, "SQLiteError: database is locked")[2])

    def test_run_opencode_parses_json_and_detects_limits(self):
        events = [{"type": "step_start"}, {"type": "text", "part": {"text": "working"}}, {"type": "step_start"},
                  {"type": "text", "part": {"text": "report"}}, {"type": "step_start"},
                  {"type": "error", "error": {"message": "You've hit your 5-hour limit · resets in 2h"}}]
        done = mock.MagicMock(returncode=1, pid=0, stdin=io.StringIO(), stdout=io.StringIO("\n".join(map(json.dumps, events))), stderr=io.StringIO(""))
        done.poll.return_value = 1
        with mock.patch("subprocess.Popen", return_value=done):
            code, response, diag = dirtyroom.run_opencode(["opencode", "run"], "hi", self.dirty, {})
        self.assertEqual((code, response), (1, "report"))
        self.assertAlmostEqual(dirtyroom.limited("claude-agent/opus#high", code, diag), dirtyroom.time.time() + 7200, delta=5)
        self.assertIsNone(dirtyroom.limited("claude-agent/opus#high", 1, "Model unavailable: x"))
        self.assertIsNone(dirtyroom.limited("claude-agent/opus#high", 0, diag))
        with mock.patch.object(dirtyroom, "agy_quota", return_value={}), mock.patch.object(dirtyroom, "agy_left", return_value=(1.0, None)):
            agy = dirtyroom.limited("agy:claude-opus-5-5-high", 1, 'AGY_ERROR: {"short_error":"RESOURCE_EXHAUSTED (code 429): Third-party quota reached. Resets in 152h54m58s."}')
        self.assertAlmostEqual(agy, dirtyroom.time.time() + 152 * 3600 + 54 * 60 + 58, delta=5)
        monthly = dirtyroom.limited("google-ai-plan/gemini-4-neon#high", 1, "You've reached your monthly Google AI Ultra allowance in third-party apps.")
        self.assertEqual(datetime.datetime.fromtimestamp(monthly).timetuple()[2:6], (1, 0, 0, 0))
        self.assertGreater(monthly, dirtyroom.time.time())

    def test_run_agy_parses_stream_and_cleans_conversation(self):
        stream = "\n".join([
            json.dumps({"event": "init", "conversation_id": "conv-123"}),
            json.dumps({"event": "result", "result": {"conversation_id": "conv-123", "status": "SUCCESS", "response": "done"}}),
        ]) + "\n"
        fake_proc = mock.MagicMock(stdin=io.StringIO(), stdout=io.StringIO(stream), stderr=io.StringIO(""), returncode=0)
        with mock.patch("subprocess.Popen", return_value=fake_proc), mock.patch("subprocess.run") as clean_run:
            code, resp, diag = dirtyroom.run_agy("gemini-4-neon-high", "hello", self.dirty, {}, [], clean_conv=True)
        self.assertEqual((code, resp, diag), (0, "done", ""))
        clean_run.assert_called_once_with(["agy", "conversations", "clean", "--yes", "conv-123"], capture_output=True)


if __name__ == "__main__":
    unittest.main()
