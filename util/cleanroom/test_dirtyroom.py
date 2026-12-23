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
        self.enterContext(mock.patch.object(dirtyroom, "FALLBACKS", self.dirty / "fallback-models"))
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

    def test_review_credits_the_session_used_by_the_launcher(self):
        brief = self.dirty / "brief.md"
        brief.write_text("Review the draft.")
        with mock.patch.object(dirtyroom, "user_providers", return_value={}), \
                mock.patch.object(dirtyroom, "run_opencode", return_value=(0, "", "")) as run, mock.patch("subprocess.run"):
            dirtyroom.run_agent("review", "review-x", "provider/model", brief)
        command, message = run.call_args.args[:2]
        session = command[command.index("--session") + 1]
        self.assertIn(f'reviewer: "provider/model, session {session}"', message)

    def test_clean_agents_get_the_user_providers(self):
        providers = {"providers": {"p": {"models": {"m": {"variants": [{"id": "max"}]}}}}}
        with mock.patch.object(dirtyroom, "CLEAN_CONFIG", self.dirty / "clean"), mock.patch.object(dirtyroom, "user_providers", return_value=providers):
            _, env = dirtyroom.clean_opencode("p/m#max", "x", self.dirty, {})
        self.assertEqual(json.loads(env["OPENCODE_CONFIG_CONTENT"]), providers)

    def test_bwrap_hides_existing_directories(self):
        (transcripts := self.dirty / "transcripts").mkdir()
        args = dirtyroom.bwrap((self.dirty, transcripts, self.dirty / "missing"))
        self.assertEqual(args[:5] + args[-1:], ["bwrap", "--die-with-parent", "--dev-bind", "/", "/", "--"])
        pairs = [args[i:i + 2] for i in range(len(args))]
        self.assertIn(["--tmpfs", str(self.dirty)], pairs)
        self.assertIn(["--tmpfs", str(transcripts)], pairs)
        self.assertNotIn(str(self.dirty / "missing"), args)

    def test_pick_rotates_and_sticks(self):
        self.enterContext(mock.patch.object(dirtyroom, "CURRENT", self.dirty / "agent-model"))
        self.enterContext(mock.patch.object(dirtyroom, "LIMITS", self.dirty / "limits.json"))
        self.enterContext(mock.patch.multiple(dirtyroom, ROTATION=("a/x#high",), LAST_RESORT=("c/z#high",)))
        (claude_agent,), (anthropic,) = dirtyroom.ROTATION, dirtyroom.LAST_RESORT
        self.assertEqual(dirtyroom.pick(), (claude_agent, 0.0))
        dirtyroom.mark_limited(claude_agent, 1e10)
        self.assertEqual(dirtyroom.pick()[0], anthropic)
        dirtyroom.mark_limited(claude_agent, 1.0)
        self.assertEqual(dirtyroom.pick()[0], claude_agent)  # back off the paid model as soon as a flat-rate one resets
        dirtyroom.mark_limited(claude_agent, 1e10)
        dirtyroom.mark_limited(anthropic, 3e10)
        self.assertEqual(dirtyroom.pick(), (None, 1e10))

    def test_agent_moves_to_the_next_model_on_a_limit(self):
        self.enterContext(mock.patch.object(dirtyroom, "CURRENT", self.dirty / "agent-model"))
        self.enterContext(mock.patch.object(dirtyroom, "LIMITS", self.dirty / "limits.json"))
        self.enterContext(mock.patch.dict(os.environ, {"LIBREBLOCK_AGENT_MODEL": "auto"}))
        self.enterContext(mock.patch.multiple(dirtyroom, ROTATION=("a/x#high",), LAST_RESORT=("c/z#high",)))
        runs = mock.MagicMock(side_effect=[(1, None, True), (1, 1e10, False), (0, None, False)])
        with mock.patch.object(dirtyroom, "run_clean", runs), mock.patch.object(dirtyroom.time, "sleep"), \
                self.assertRaises(SystemExit) as end, redirect_stderr(io.StringIO()):
            dirtyroom.agent("clean", "impl-x", Path("brief.md"))
        self.assertEqual(end.exception.code, 0)
        self.assertEqual([call.args[2] for call in runs.call_args_list], [dirtyroom.ROTATION[0], dirtyroom.ROTATION[0], dirtyroom.LAST_RESORT[0]])  # a rerun, then the next model

    def test_fallback_chain_skips_limited_models_and_stops_after_the_last(self):
        self.enterContext(mock.patch.object(dirtyroom, "LIMITS", self.dirty / "limits.json"))
        (self.dirty / "fallback-models").write_text("b/y#max\nc/z#max\n")
        dirtyroom.mark_limited("b/y#max", 1e10)
        runs = mock.MagicMock(side_effect=[(1, 1e10, False), (1, 1e10, False)])
        with mock.patch.object(dirtyroom, "run_clean", runs), self.assertRaises(SystemExit) as end, redirect_stderr(io.StringIO()):
            dirtyroom.agent("clean", "impl-x", Path("brief.md"))
        self.assertEqual(end.exception.code, dirtyroom.EX_TEMPFAIL)
        self.assertEqual([call.args[2] for call in runs.call_args_list], ["provider/model", "c/z#max"])

    def test_run_opencode_stops_a_hung_run(self):
        with mock.patch.object(dirtyroom, "IDLE", 1):
            code, _, diag = dirtyroom.run_opencode(["sh", "-c", "sleep 30"], "", self.dirty, dict(os.environ))
        self.assertEqual(code, -9)
        self.assertTrue(dirtyroom.outcome("claude-agent/opus#high", code, diag)[2])
        self.assertTrue(dirtyroom.outcome("claude-agent/opus#high", 1, "SQLiteError: database is locked")[2])
        self.assertTrue(dirtyroom.outcome("claude-opus-5-6", 1, "Claude Code can't use your Claude subscription, usually because your plan has ended")[2])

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
        weekly = dirtyroom.limited("claude-agent/opus#high", 1, "Weekly usage limit reached. Resets in 152h54m58s.")
        self.assertAlmostEqual(weekly, dirtyroom.time.time() + 152 * 3600 + 54 * 60 + 58, delta=5)
        broke = dirtyroom.limited("anthropic/x", 1, "Your credit balance is too low to access the Anthropic API.")
        self.assertAlmostEqual(broke, dirtyroom.time.time() + 1800, delta=5)


if __name__ == "__main__":
    unittest.main()
