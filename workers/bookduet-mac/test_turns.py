import threading
import time
import unittest
from collections import Counter

from turns import CannotRead, Turns


class Row:
    def __init__(self, text):
        self.text, self.left = text, len(text)


class Reader:
    """Takes one step for each letter. What it did is in `steps`, as the texts that were read together."""

    def __init__(self):
        self.steps, self.loaded, self.unloaded, self.held = [], 0, 0, threading.Event()
        self.held.set()
        self.breaks = False

    def load(self):
        self.loaded += 1

    def unload(self):
        self.unloaded += 1

    def begin(self, text, sample, said, seed):
        if text == "?":
            raise CannotRead("nothing to say")
        return Row(text)

    def group(self):
        return Group(self)

    def sound(self, row):
        return f"sound of {row.text}".encode()


class Group:
    def __init__(self, reader):
        self.reader, self.rows = reader, []

    def add(self, row):
        self.rows.append(row)

    def leave(self, row):
        self.rows.remove(row)

    def step(self):
        self.reader.held.wait(5)
        if self.reader.breaks:
            raise RuntimeError("out of memory")
        self.reader.steps.append([row.text for row in self.rows])
        for row in self.rows:
            row.left -= 1
        ended = [row for row in self.rows if row.left == 0]
        self.rows = [row for row in self.rows if row.left]
        return ended


class TurnsTest(unittest.TestCase):
    def setUp(self):
        self.reader = Reader()
        self.turns = Turns(self.reader, together=3, rest=60)
        self.addCleanup(self.turns.close)
        self.answers, self.threads = {}, []

    def ask(self, text, ahead=False, wait=5):
        def asks():
            try:
                self.answers[text] = self.turns.say(text, b"", "", 1, ahead, wait)
            except Exception as error:
                self.answers[text] = error

        thread = threading.Thread(target=asks)
        thread.start()
        self.threads.append(thread)
        until(lambda: self.turns.asked >= len(self.threads))

    def all(self):
        for thread in self.threads:
            thread.join(10)
        return self.answers

    def test_reads_what_is_asked(self):
        self.ask("one")
        self.assertEqual(self.all(), {"one": b"sound of one"})
        self.assertEqual(self.reader.steps, [["one"]] * 3)

    def test_reads_several_at_once_and_lets_others_join_when_there_is_room(self):
        self.reader.held.clear()
        for text in ("aaaa", "bb", "cccc", "dd"):
            self.ask(text)
        self.reader.held.set()
        self.assertEqual(len(self.all()), 4)
        self.assertLessEqual(max(map(len, self.reader.steps)), 3)
        self.assertTrue(any("dd" in step and "aaaa" in step for step in self.reader.steps), self.reader.steps)

    def test_who_listens_goes_before_what_is_made_ahead_and_that_still_goes_on(self):
        self.reader.held.clear()
        for text in ("a" * 20, "b" * 20):
            self.ask(text, ahead=True)
        self.ask("listen " * 6)
        self.reader.held.set()
        self.all()
        first = self.reader.steps.index(["listen " * 6])
        while_listening = self.reader.steps[first : first + 40]
        times = Counter(step[0][0] for step in while_listening)
        self.assertGreaterEqual(times["l"], 34)
        self.assertGreaterEqual(times["a"], 4)
        self.assertFalse(any("listen " * 6 in step and len(step) > 1 for step in self.reader.steps))

    def test_only_the_text_that_cannot_be_read_fails(self):
        self.reader.held.clear()
        for text in ("one", "?", "two"):
            self.ask(text)
        self.reader.held.set()
        answers = self.all()
        self.assertIsInstance(answers["?"], CannotRead)
        self.assertEqual([answers["one"], answers["two"]], [b"sound of one", b"sound of two"])

    def test_goes_on_after_a_failure(self):
        self.reader.breaks = True
        self.ask("one")
        self.assertIsInstance(self.all()["one"], RuntimeError)
        self.reader.breaks = False
        self.ask("two")
        self.assertEqual(self.all()["two"], b"sound of two")

    def test_reads_no_further_for_whom_nobody_waits(self):
        self.reader.held.clear()
        self.ask("a" * 1000, wait=0.05)
        self.assertIsInstance(self.all()["a" * 1000], TimeoutError)
        self.reader.held.set()
        self.ask("two")
        self.assertEqual(self.all()["two"], b"sound of two")
        self.assertLess(len(self.reader.steps), 10)

    def test_gives_the_memory_back_after_a_rest_and_loads_again(self):
        self.turns.close()
        self.turns = Turns(self.reader, together=3, rest=0.05)
        self.addCleanup(self.turns.close)
        self.assertEqual(self.reader.loaded, 0)
        self.assertEqual(self.turns.say("one", b"", "", 1, False, 5), b"sound of one")
        until(lambda: self.reader.unloaded)
        self.assertEqual(self.turns.say("two", b"", "", 1, False, 5), b"sound of two")
        self.assertEqual(self.reader.loaded, 2)


def until(what):
    end = time.monotonic() + 5
    while not what():
        if time.monotonic() > end:
            raise AssertionError("nothing happened")
        time.sleep(0.002)


if __name__ == "__main__":
    unittest.main()
