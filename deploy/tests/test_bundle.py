import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "ansible/files"))
import bundle


class BundleTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.stage = self.root / "stage"
        self.arc = self.root / "bundle.zip"
        for name in ("enderpin.toml", "enderpin.lock"):
            (self.root / name).write_text(name)
        self.jar = "proxy/files/plugin.jar"
        files = self.root / "proxy/files"
        files.mkdir(parents=True)
        (files / "empty").mkdir()
        (files / "updated").write_text("new")
        (self.root / self.jar).write_bytes(b"jar")
        (self.root / "unselected").write_text("excluded")
        bundle.pack(self.arc, self.root, ["proxy/files"], {self.jar: bundle.digest(b"jar")})

    def test_delta(self):
        with zipfile.ZipFile(self.arc) as archive:
            self.assertEqual(set(archive.namelist()), {
                "index.json", "data/enderpin.toml", "data/enderpin.lock", "data/proxy/files/updated"})
        bundle.unpack(self.arc, self.root, self.stage)
        self.assertEqual((self.stage / self.jar).read_bytes(), b"jar")
        self.assertEqual((self.stage / "proxy/files/updated").read_text(), "new")
        self.assertTrue((self.stage / "proxy/files/empty").is_dir())
        self.assertFalse((self.stage / "unselected").exists())

    def test_changed_after_snapshot(self):
        (self.root / self.jar).write_bytes(b"drift")
        with self.assertRaisesRegex(ValueError, "changed during staging"):
            bundle.unpack(self.arc, self.root, self.stage)

    def test_symlink(self):
        (self.root / "proxy/files/link").symlink_to(self.root / "unselected")
        with self.assertRaises(ValueError):
            bundle.pack(self.arc, self.root, ["proxy/files"], {})
