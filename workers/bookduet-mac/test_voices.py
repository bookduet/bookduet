import base64
import json
import socket
import threading
import unittest
from http.client import HTTPConnection

import voices
from turns import CannotRead

SAMPLE = base64.b64encode(b"RIFF a recording").decode()


class Turns:
    together = 8

    def __init__(self):
        self.said, self.problem = [], None

    def say(self, *what):
        self.said.append(what)
        if self.problem:
            raise self.problem
        return b"RIFF sound"


class VoicesTest(unittest.TestCase):
    def setUp(self):
        self.turns = Turns()
        self.server = voices.serve(self.turns, "127.0.0.1", 0)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)

    def ask(self, path, body=None, **headers):
        connection = HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        self.addCleanup(connection.close)
        sent = body if body is None or isinstance(body, bytes) else json.dumps(body).encode()
        connection.request("GET" if body is None else "POST", path, sent, headers)
        answer = connection.getresponse()
        return answer.status, answer.read()

    def speech(self, **other):
        # As the server's engine.ts asks audio.cpp.
        return {"model": "voxcpm2", "input": "Come in.", "seed": 7, "reference_text": "The door was open.",
                "voice_ref": {"type": "base64", "data": SAMPLE}, "options": {"ultimate_clone": True},
                "response_format": "wav", **other}

    def test_says_what_it_has(self):
        self.assertEqual(self.ask("/health")[0], 200)
        status, body = self.ask("/v1/models")
        self.assertEqual((status, json.loads(body)["data"]), (200, [{"id": "voxcpm2", "object": "model", "together": 8}]))

    def test_reads_as_the_recording(self):
        self.assertEqual(self.ask("/v1/audio/speech", self.speech()), (200, b"RIFF sound"))
        self.assertEqual(self.turns.said, [("Come in.", b"RIFF a recording", "The door was open.", 7, False, voices.WAIT)])
        self.ask("/v1/audio/speech", self.speech(ahead=True))
        self.assertTrue(self.turns.said[1][4])

    def test_refuses_what_it_does_not_have(self):
        for what in (self.speech(model="kokoro"), self.speech(voice_ref=None), self.speech(input=" "), self.speech(input=3),
                     self.speech(seed="x"), self.speech(voice_ref={"data": "!"}), self.speech(reference_text=""), [], b"{", b""):
            self.assertEqual(self.ask("/v1/audio/speech", what)[0], 400, what)
        self.assertEqual(self.ask("/v1/tasks/run", {})[0], 404)
        self.assertEqual(self.ask("/anything")[0], 404)
        self.assertEqual(self.ask("/v1/audio/speech", b"", **{"Content-Length": str(voices.LARGEST + 1)})[0], 413)
        self.assertEqual(self.turns.said, [])

    def test_tells_a_text_it_cannot_read_from_a_failure(self):
        for problem, status in ((CannotRead("it goes on and on"), 422), (TimeoutError(), 503), (RuntimeError("Metal"), 500)):
            self.turns.problem = problem
            with self.assertLogs("voices", "WARNING") as log:
                self.assertEqual(self.ask("/v1/audio/speech", self.speech())[0], status)
            self.assertNotIn("Come in", " ".join(log.output))

    def test_keeps_all_who_come_at_once_waiting_and_turns_nobody_away(self):
        server = voices.serve(self.turns, "127.0.0.1", 0)
        self.addCleanup(server.server_close)
        # Nobody opens the door yet.
        for _ in range(40):
            self.addCleanup(socket.create_connection(server.server_address, timeout=0.5).close)


if __name__ == "__main__":
    unittest.main()
