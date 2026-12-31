import os
import subprocess
import tempfile
import unittest
from pathlib import Path

INSTALL = Path(__file__).with_name("install.sh")
OURS = 'restrict,port-forwarding,permitopen="127.0.0.1:8090",permitlisten="127.0.0.1:1",command="/usr/bin/false" ssh-ed25519 {} org.bookduet.voices'


class InstallTest(unittest.TestCase):
    """What it does to the keys that open the Mac. The rest needs a Mac."""

    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.home = Path(folder.name)
        self.keys = self.home / ".ssh/authorized_keys"
        # There is nothing to stop here.
        (self.home / "launchctl").write_text("#!/bin/sh\nexit 1\n")
        (self.home / "launchctl").chmod(0o755)

    def run_it(self, *words):
        env = {"HOME": str(self.home), "PATH": f"{self.home}:{os.environ['PATH']}"}
        return subprocess.run(["bash", INSTALL, *words], env=env, capture_output=True, text=True)

    def had(self, text):
        self.keys.parent.mkdir()
        self.keys.write_text(text)
        self.keys.chmod(0o400)

    def test_the_servers_key_opens_the_voices_and_nothing_else(self):
        self.assertEqual(self.run_it("allow", "ssh-ed25519 AAAA+/= me@server").returncode, 0)
        self.assertEqual(self.keys.read_text().splitlines(), [OURS.format("AAAA+/=")])
        self.assertEqual(self.keys.stat().st_mode & 0o777, 0o600)

    def test_the_other_keys_stay_also_without_an_end_of_line(self):
        self.had("ssh-ed25519 BBBB one\nssh-rsa CCCC")
        self.run_it("allow", "ssh-ed25519 AAAA")
        self.assertEqual(self.keys.read_text().splitlines(), ["ssh-ed25519 BBBB one", "ssh-rsa CCCC", OURS.format("AAAA")])

    def test_a_new_key_takes_the_place_of_the_old_one(self):
        self.run_it("allow", "ssh-ed25519 AAAA")
        self.run_it("allow", "ssh-ed25519 DDDD")
        self.assertEqual(self.keys.read_text().splitlines(), [OURS.format("DDDD")])

    def test_what_is_no_key_changes_nothing(self):
        self.had("ssh-ed25519 BBBB one\n")
        for wrong in ("", "AAAA", "ssh-ed25519 AAAA\nssh-ed25519 EEEE", 'command="sh" ssh-ed25519 AAAA'):
            with self.subTest(wrong):
                self.assertNotEqual(self.run_it("allow", wrong).returncode, 0)
                self.assertEqual(self.keys.read_text(), "ssh-ed25519 BBBB one\n")

    def test_a_port_opens_the_language_model_too(self):
        self.assertEqual(self.run_it("allow", "ssh-ed25519 AAAA", "11434").returncode, 0)
        both = OURS.replace(":8090\"", ":8090\",permitopen=\"127.0.0.1:11434\"")
        self.assertEqual(self.keys.read_text().splitlines(), [both.format("AAAA")])

    def test_what_is_no_port_changes_nothing(self):
        for wrong in ("*", '1",permitopen="*', "-1", "0", "65536"):
            with self.subTest(wrong):
                self.assertNotEqual(self.run_it("allow", "ssh-ed25519 AAAA", wrong).returncode, 0)
                self.assertFalse(self.keys.exists())

    def test_removing_takes_only_our_key_away(self):
        self.had("ssh-ed25519 BBBB one\n")
        self.run_it("allow", "ssh-ed25519 AAAA")
        self.assertEqual(self.run_it("remove").returncode, 0)
        self.assertEqual(self.keys.read_text(), "ssh-ed25519 BBBB one\n")


if __name__ == "__main__":
    unittest.main()
