"""Runs Nib's AI on a PC for a phone on the same Wi-Fi. Speaks just enough of OpenAI's chat format for Nib.

    pip install litert-lm
    python nib_server.py path/to/model.litertlm --host 192.168.1.20

The password is nib.pcKey in starter/local.properties: the debug build of Nib carries the same one.
Nothing the phone sends is written to disk or printed.
"""
import argparse, hmac, json, pathlib, tempfile, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import litert_lm as lm

LIMIT = 200_000  # bytes: a screen of text is a few thousand


def password():
    props = pathlib.Path(__file__).resolve().parents[2] / "local.properties"
    for line in props.read_text(encoding="utf-8").splitlines():
        if line.startswith("nib.pcKey="):
            return line.split("=", 1)[1].strip()
    return ""


class Model:
    def __init__(self, path, cpu=False):
        lm.set_min_log_severity(lm.LogSeverity.ERROR)
        cache = pathlib.Path(tempfile.gettempdir()) / "nib-ai-cache"
        cache.mkdir(exist_ok=True)
        self.engine = lm.Engine(path, backend=lm.Backend.CPU() if cpu else lm.Backend.GPU(), max_num_tokens=4096, cache_dir=str(cache),
                                speculative_decoding_config=lm.SpeculativeDecodingConfig(mode=lm.SpeculativeDecodingMode.ADAPTIVE))  # as in Brain.kt
        self.engine.__enter__()
        self.lock = threading.Lock()  # one question at a time, like the phone would

    def chat(self, messages, max_tokens, schema=None):
        system = "\n".join(m["content"] for m in messages if m["role"] == "system").replace("/no_think", "").strip()
        user = "\n".join(m["content"] for m in messages if m["role"] == "user")
        with self.lock, self.engine.create_conversation(
            system_message=system or None,
            sampler_config=lm.SamplerConfig(top_k=1, temperature=0.0),
            thinking_config=lm.ThinkingConfig(enable_thinking=False),
            constrained_decoding_config=lm.ConstrainedDecodingConfig(provider=lm.LiteRtLmConstraintProviderType.LL_GUIDANCE) if schema else None,
        ) as talk:
            reply = talk.send_message(user, max_output_tokens=max_tokens, response_format=lm.ResponseFormat.json(schema) if schema else None)
        return "".join(c.text for c in reply.contents.contents if getattr(c, "text", None)).strip()


def handler(model, key):
    class Handler(BaseHTTPRequestHandler):
        # The phone hangs up, not us, and each answer goes out in one piece: hanging up first sometimes cut the answer short.
        protocol_version = "HTTP/1.1"
        wbufsize = -1

        def answer(self, code, body):
            data = json.dumps(body).encode()
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def do_POST(self):
            if not hmac.compare_digest(self.headers.get("Authorization", "").encode(), f"Bearer {key}".encode()):
                self.close_connection = True  # the question is still unread
                return self.answer(401, {"error": "wrong password"})
            try:
                size = int(self.headers.get("Content-Length", 0))
                if not 0 < size <= LIMIT:
                    self.close_connection = True
                    return self.answer(413, {"error": "too big"})
                ask = json.loads(self.rfile.read(size))
                schema = ((ask.get("response_format") or {}).get("json_schema") or {}).get("schema")
                start = time.time()
                text = model.chat(ask["messages"], min(int(ask.get("max_tokens", 300)), 1000), schema)
            except (KeyError, TypeError, ValueError):
                return self.answer(400, {"error": "not a chat request"})
            except lm.LiteRtLmError as e:
                print("model error:", type(e).__name__, flush=True)
                return self.answer(500, {"error": "the model failed"})
            print(f"answered in {time.time() - start:.2f} s", flush=True)
            self.answer(200, {"choices": [{"message": {"role": "assistant", "content": text}}]})

        def log_message(self, *_):
            pass

    return Handler


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("model")
    p.add_argument("--host", default="127.0.0.1")
    p.add_argument("--port", type=int, default=8017)
    p.add_argument("--cpu", action="store_true")
    a = p.parse_args()
    key = password()
    if len(key) < 16:
        raise SystemExit("Put nib.pcKey=<16 or more random letters> in starter/local.properties first")
    server = ThreadingHTTPServer((a.host, a.port), handler(Model(a.model, a.cpu), key))
    print(f"Nib's AI is ready on {a.host}:{a.port}", flush=True)
    server.serve_forever()
