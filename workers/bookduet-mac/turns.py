"""Who is read when: several at once, and whoever listens before what is made ahead."""

import threading
import time
from collections import deque
from concurrent.futures import Future
from contextlib import suppress
from dataclasses import dataclass, field

# While somebody listens, one step in so many is for what is made ahead: its askers don't wait forever.
SHARE = 8


class CannotRead(Exception):
    """The model is fine, and doesn't manage this text."""


@dataclass(eq=False)
class Ask:
    what: tuple
    sound: Future = field(default_factory=Future)
    is_left: bool = False


class Turns:
    """[reader] loads a model, begins a text as a row, and reads a group of rows one step further at a time."""

    def __init__(self, reader, together: int = 8, rest: float = 600):
        self.reader, self.together, self.rest = reader, together, rest
        self.asked = 0
        self._new = threading.Condition()
        self._waiting = {False: deque(), True: deque()}
        self._read = {False: {}, True: {}}
        self._groups = {}
        self._is_closed = False
        # One thread for all: MLX wants a model used where it was loaded.
        self._thread = threading.Thread(target=self._run, daemon=True)
        self._thread.start()

    def say(self, text: str, sample: bytes, said: str, seed: int, ahead: bool, wait: float) -> bytes:
        """[text] as whoever has [said] something in the [sample]. A TimeoutError when it takes longer than [wait] seconds."""
        ask = Ask((text, sample, said, seed))
        with self._new:
            self._waiting[ahead].append(ask)
            self.asked += 1
            self._new.notify()
        try:
            return ask.sound.result(wait)
        finally:
            ask.is_left = True

    def close(self) -> None:
        with self._new:
            self._is_closed = True
            self._new.notify()
        self._thread.join(10)

    def _run(self) -> None:
        is_loaded, step = False, 0
        while True:
            with self._new:
                while not self._is_closed and not self._has(False) and not self._has(True):
                    if not self._new.wait(self.rest if is_loaded else None) and is_loaded:
                        self.reader.unload()
                        self._groups, is_loaded = {}, False
                if self._is_closed:
                    return
            step += 1
            ahead = not self._has(False) or (self._has(True) and step % SHARE == 0)
            try:
                if not is_loaded:
                    self.reader.load()
                    self._groups, is_loaded = {each: self.reader.group() for each in (False, True)}, True
                self._go_on(ahead)
            except Exception as problem:
                self._give_up(ahead, problem)

    def _has(self, ahead: bool) -> bool:
        return bool(self._waiting[ahead] or self._read[ahead])

    def _go_on(self, ahead: bool) -> None:
        group, read = self._groups[ahead], self._read[ahead]
        for row in [row for row, ask in read.items() if ask.is_left]:
            group.leave(row)
            del read[row]
        while len(read) < self.together and self._waiting[ahead]:
            ask = self._waiting[ahead].popleft()
            if ask.is_left:
                continue
            try:
                row = self.reader.begin(*ask.what)
                group.add(row)
                read[row] = ask
            except Exception as problem:
                answer(ask, problem=problem)
        if not read:
            return
        for row in group.step():
            ask = read.pop(row)
            try:
                answer(ask, self.reader.sound(row))
            except Exception as problem:
                answer(ask, problem=problem)

    def _give_up(self, ahead: bool, problem: Exception) -> None:
        """What is half read is lost. Its askers ask again, or tell the reader."""
        asks, self._read[ahead] = [*self._read[ahead].values()], {}
        if self._groups:
            self._groups[ahead] = self.reader.group()
        else:
            with self._new:
                asks += self._waiting[ahead]
                self._waiting[ahead].clear()
        for ask in asks:
            answer(ask, problem=problem)
        if not self._groups:
            time.sleep(0.1)


def answer(ask: Ask, sound: bytes = b"", problem: Exception | None = None) -> None:
    with suppress(Exception):
        ask.sound.set_exception(problem) if problem else ask.sound.set_result(sound)
