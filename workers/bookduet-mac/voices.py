"""BookDuet's English voices on a Mac with an Apple chip. It answers as audio.cpp does, as far as the server asks."""

import base64
import json
import logging
import os
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from turns import CannotRead, Turns

MODEL = "voxcpm2"
# As long as the server waits (SAY_MS in engine.ts).
WAIT = 120
# A recording of 12 seconds is 1.6 MB.
LARGEST = 16_000_000
# More don't make it faster by much, and each of them slower.
TOGETHER = 8
PORT = 8090

log = logging.getLogger("voices")


class Refused(Exception):
    def __init__(self, status: int, why: str):
        super().__init__(why)
        self.status = status


class Server(ThreadingHTTPServer):
    # A Mac turns away whoever comes when so many wait at the door already. The usual 5 are too few for a book.
    request_queue_size = 128


def serve(turns: Turns, host: str, port: int) -> ThreadingHTTPServer:
    class Handler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        timeout = 30

        def do_GET(self) -> None:
            if self.path == "/health":
                self.answer(200, {"status": "ok"})
            elif self.path == "/v1/models":
                self.answer(200, {"object": "list", "data": [{"id": MODEL, "object": "model", "together": turns.together}]})
            else:
                self.refuse(404, "There is nothing here")

        def do_POST(self) -> None:
            begun = time.monotonic()
            try:
                size = int(self.headers.get("Content-Length") or 0)
                if self.path != "/v1/audio/speech":
                    raise Refused(404, "There is nothing here")
                if size > LARGEST:
                    raise Refused(413, "That is too long")
                sound = turns.say(*asked(self.rfile.read(size)), WAIT)
            except Refused as problem:
                return self.refuse(problem.status, str(problem))
            except CannotRead as problem:
                return self.fail(422, problem, begun)
            except TimeoutError as problem:
                return self.fail(503, problem, begun)
            except Exception as problem:
                return self.fail(500, problem, begun)
            self.answer(200, sound)

        def fail(self, status: int, problem: Exception, begun: float) -> None:
            # Never the text: it is out of somebody's book.
            log.warning("%s after %.1f s: %s", type(problem).__name__, time.monotonic() - begun, problem)
            self.refuse(status, str(problem) or type(problem).__name__)

        def refuse(self, status: int, why: str) -> None:
            # What was sent may not have been read.
            self.close_connection = True
            self.answer(status, {"error": {"message": why}})

        def answer(self, status: int, what: bytes | dict) -> None:
            body = what if isinstance(what, bytes) else json.dumps(what).encode()
            self.send_response(status)
            self.send_header("Content-Type", "audio/wav" if isinstance(what, bytes) else "application/json")
            self.send_header("Content-Length", str(len(body)))
            if self.close_connection:
                self.send_header("Connection", "close")
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *_) -> None:
            pass

    return Server((host, port), Handler)


def asked(body: bytes) -> tuple[str, bytes, str, int, bool]:
    try:
        what = json.loads(body)
        text, said, seed = what["input"], what["reference_text"], what.get("seed", 0)
        if what["model"] != MODEL:
            raise Refused(400, "There is no such model here")
        sample = base64.b64decode(what["voice_ref"]["data"], validate=True)
        if not (isinstance(text, str) and isinstance(said, str) and isinstance(seed, int)):
            raise TypeError
    except (ValueError, KeyError, TypeError, AttributeError) as problem:
        raise Refused(400, "That is no text with a recording and what is said in it") from problem
    if not text.strip() or not said.strip() or not sample:
        raise Refused(400, "There is nothing to read, or nobody to read it")
    return text, sample, said, seed, what.get("ahead") is True


def main() -> None:
    from reader import Reader

    logging.basicConfig(format="%(asctime)s %(levelname)s %(message)s", level=logging.INFO)
    port = int(os.environ.get("VOICES_PORT", PORT))
    # Only for this Mac: the server comes through SSH, as there is no password here.
    server = serve(Turns(Reader(), TOGETHER), "127.0.0.1", port)
    log.info("listening on %d", port)
    server.serve_forever()


if __name__ == "__main__":
    main()
