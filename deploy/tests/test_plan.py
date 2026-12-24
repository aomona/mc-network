"""Exercise deployment decisions against committed inputs in a temporary repository."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

DEPLOY = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(DEPLOY), str(DEPLOY / "ansible/filter_plugins")]
import record
from enderpin import target_inputs


class PlanTest(unittest.TestCase):
    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root, text=True).strip()

    def commit(self):
        self.git("add", "-A")
        self.git("-c", "user.name=test", "-c", "user.email=test@example.org",
                 "commit", "-qm", "fixture", "--no-gpg-sign")
        return self.git("rev-parse", "HEAD")

    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.git("init", "-q")
        self.config = self.root / "enderpin.toml"
        self.config.write_text("""
format = 4
minecraft = "26.4.1"
[groups.client]
[groups.backend]
[profiles.fabric]
groups = ["backend"]
[targets.survival]
profile = "fabric"
[targets.proxy]
[targets.client]
groups = ["client"]
""")
        self.lock = self.root / "enderpin.lock"
        self.lock.write_text("format = 4\n" + "".join(
            f"[targets.{name}]\n[runtimes.{name}]\n" for name in ("survival", "proxy", "client")))
        self.jar = self.root / "shared/map/files/map.jar"
        self.jar.parent.mkdir(parents=True)
        self.jar.write_bytes(b"v1")
        self.base = self.commit()

    def plan(self, baseline=None):
        targets = []
        for name in ("survival", "proxy"):
            scopes = ["shared/map/files"] if name == "survival" else []
            source = dict(path=self.root, target=name, input_scopes=scopes,
                          inputs=[s for s in scopes if (self.root / s).exists()])
            revision = record.tracked_inputs(self.root, source, target_inputs, baseline)
            targets.append(dict(instance=name, input_revision=revision))
        return {"source_commit": self.git("rev-parse", "HEAD"), "hosts": {"mc": {"targets": targets}}}

    def test_client_only_skips_apply(self):
        old = self.plan()
        self.config.write_text(self.config.read_text() + '[groups.client.packages.newmod]\n')
        self.lock.write_text(self.lock.read_text() + '[targets.client.requests.newmod]\n')
        self.commit()
        new = self.plan(self.base)
        self.assertEqual(record.effective(old), record.effective(new))
        self.assertEqual(record.summary_markdown(old, new).count("| Unchanged |"), 2)

    def test_server_changes_only_affect_consumers(self):
        old = self.plan()
        for path, extra in [(self.config, "[groups.backend.packages.newmod]"),
                            (self.lock, "[targets.survival.requests.newmod]"),
                            (self.lock, "[runtimes.survival.java]"),
                            (self.jar, None)]:
            with self.subTest(change=extra):
                self.git("restore", "--source", self.base, "--", ".")
                if extra:
                    path.write_text(path.read_text() + extra + "\n")
                else:
                    path.unlink()
                self.commit()
                new = self.plan(self.base)
                self.assertNotEqual(record.effective(old), record.effective(new))
                rows = record.summary_markdown(old, new).splitlines()
                self.assertTrue(any("`survival`" in r and "| Changed |" in r for r in rows))
                self.assertTrue(any("`proxy`" in r and "| Unchanged |" in r for r in rows))

    def test_missing_history_uses_current_commit(self):
        self.assertEqual(self.plan("0" * 40), self.plan())
