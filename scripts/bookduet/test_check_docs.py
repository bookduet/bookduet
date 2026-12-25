import subprocess
import tempfile
import unittest
from pathlib import Path

from check_docs import MAX_LINES, problems


class ProblemsTest(unittest.TestCase):
    def check(self, text: str) -> list[str]:
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "docs").mkdir()
            (root / "docs" / "there.md").write_text("")
            page = root / "docs" / "page.md"
            subprocess.run(["git", "init", "-q"], cwd=root, check=True)
            subprocess.run(["git", "add", "docs/there.md"], cwd=root, check=True)
            (root / "docs" / "local.md").write_text("")
            page.write_text(text)
            return problems(page, root)

    def test_what_exists_passes(self):
        self.assertEqual(self.check("[a](there.md) [b](there.md#part) `docs/there.md` [c](https://x.example/y)"), [])

    def test_missing_link_and_path_are_named(self):
        found = self.check("[a](gone.md) `docs/gone.md`")
        self.assertEqual(len(found), 2)
        self.assertTrue(all("gone.md" in line for line in found))

    def test_a_file_that_is_not_in_git_is_missing(self):
        self.assertEqual(len(self.check("[a](local.md) `docs/local.md`")), 2)

    def test_placeholders_and_commands_are_not_paths(self):
        self.assertEqual(self.check("`android/bookduet/source/<name>` `scripts/x.sh docs` `ctx.fetch`"), [])

    def test_a_long_page_fails(self):
        self.assertEqual(len(self.check("line\n" * (MAX_LINES + 1))), 1)


if __name__ == "__main__":
    unittest.main()
