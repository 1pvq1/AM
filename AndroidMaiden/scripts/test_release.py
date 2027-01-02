"""Local release checks using disposable source copies. No signing or network access."""
from pathlib import Path
import shutil
import tempfile
import unittest

from release_version import ROOT, IOS, fields, synchronize


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name) / "AndroidMaiden"
        self.current = synchronize()
        for name, _ in fields(*self.current):
            path = self.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ROOT / name, path)
        version, code = self.current
        base, patch = version.rsplit(".", 1)
        self.next = (f"{base}.{int(patch) + 1}", code + 1)

    def test_round_trip(self):
        synchronize(self.root, self.next)
        self.assertEqual(synchronize(self.root), self.next)
        self.assertRaises(ValueError, synchronize, self.root, self.current)

    def test_mismatch_aborts_before_writes(self):
        (self.root / IOS).write_text("unexpected")
        self.assertRaises(ValueError, synchronize, self.root, self.next)
        self.assertEqual((self.root / "composeApp/build.gradle.kts").read_bytes(),
                         (ROOT / "composeApp/build.gradle.kts").read_bytes())

    def test_rejects_invalid_number_and_tag(self):
        for target in [(self.next[0], self.current[1]), ("v1.2.3", 100), ("1.2.3", 2100000001)]:
            self.assertRaises(ValueError, synchronize, self.root, target)


if __name__ == "__main__":
    unittest.main()
