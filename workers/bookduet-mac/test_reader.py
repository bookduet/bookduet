"""With the real model, so only on a Mac that has it: RECORDING=<a wav> SAID=<what is said in it> python -m unittest test_reader"""

import os
import unittest

try:
    import mlx.core as mx

    from reader import Reader
except ImportError:
    Reader = None

TEXTS = [
    "Never!",
    "The lamps along the harbour were lit one by one, and nobody spoke above a whisper.",
    "“You came back,” she said.",
]


@unittest.skipUnless(Reader and os.environ.get("RECORDING"), "needs a Mac with the model, and a recording")
class ReaderTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.reader = Reader()
        cls.reader.load()
        with open(os.environ["RECORDING"], "rb") as file:
            cls.sample = file.read()

    def row(self, text, seed=7):
        return self.reader.begin(text, self.sample, os.environ["SAID"], seed)

    def test_a_row_comes_out_the_same_in_company(self):
        """The first patches: later the smallest difference in rounding grows, as another seed would."""
        alone = []
        for text in TEXTS:
            group, row = self.reader.group(), self.row(text)
            group.add(row)
            for _ in range(4):
                group.step()
            alone.append(mx.concatenate(row.patches[:4]))
        group, rows = self.reader.group(), [self.row(text) for text in TEXTS]
        # The second joins later, and the third after that.
        for row in rows:
            group.add(row)
            group.step()
        for _ in range(3):
            group.step()
        for text, row, one in zip(TEXTS, rows, alone):
            other = mx.concatenate(row.patches[:4])
            self.assertLess((mx.abs(one - other).mean() / mx.abs(one).mean()).item(), 0.1, text)

    def test_all_of_a_group_come_to_their_end(self):
        group, rows = self.reader.group(), [self.row(text) for text in TEXTS]
        for row in rows:
            group.add(row)
        ended = []
        while group.rows:
            ended += group.step()
        self.assertEqual({id(row) for row in ended}, {id(row) for row in rows})
        long = [len(self.reader.sound(row)) for row in rows]
        self.assertGreater(long[1], long[2])
        self.assertGreater(long[2], long[0])


if __name__ == "__main__":
    unittest.main()
