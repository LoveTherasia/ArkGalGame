#!/usr/bin/env python3
"""Minimal OpenAI-compatible mock server for ArkGalGame backend E2E checks.

It answers two Spring AI chat calls:
1. character prompt normalization -> fixed profile
2. WebGAL script generation -> a small but valid script

Run: python backend/scripts/mock_openai_server.py --port 18080
"""
import argparse
import json
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

CHARACTER_PROMPT = """角色名称: 诺艾尔
角色定位: 西风骑士团的女仆，认真温柔、责任心强。
说话风格: 语气温和恭敬，称呼玩家为“前辈”，讲解时耐心细致。
常用语气词: 好的、请交给我吧、嗯、我会努力的"""

SCRIPT = """```webgal
intro:论文的世界|正在展开 -hold;
bgm:s_Title.mp3 -volume=60 -enter=3000;
changeBg:bg_classroom.png -next;
诺艾尔:前辈，欢迎来到今天的论文小课堂。;
getUserInput:name -title=请问怎么称呼您 -buttonText=确认;
诺艾尔:很高兴认识您，{name}前辈！;
setVar:score=0;
诺艾尔:第一题，Spring AI 的主要作用是什么？;
choose:简化大模型接入:AN|只能做前端页面:BN|替代数据库:CN;
label:AN;
setVar:score=score+20;
诺艾尔:回答正确，Spring AI 帮我们统一了大模型调用。;
jumpLabel:end1;
label:BN;
诺艾尔:再想想哦，它主要服务于后端的大模型接入。;
jumpLabel:end1;
label:CN;
诺艾尔:数据库并不是 Spring AI 的职责。;
label:end1;
诺艾尔:正确答案是简化大模型接入。;
jumpLabel:good_end -when=score>=20;
jumpLabel:bad_end;
label:good_end;
诺艾尔:前辈真厉害，我们下次继续学习！;
jumpLabel:final;
label:bad_end;
诺艾尔:没关系，重要的是理解了核心概念。;
label:final;
诺艾尔:今天的课程就到这里，再见啦。;
end;
```"""


def content_text(content):
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        return "\n".join(
            part.get("text", "") if isinstance(part, dict) else str(part)
            for part in content
        )
    return str(content)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stderr.write("[mock-openai] " + fmt % args + "\n")

    def _send_json(self, status, payload):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path.rstrip("/") in ("/health", "/v1/models"):
            self._send_json(200, {"object": "list", "data": [{"id": "deepseek-chat", "object": "model"}]})
        else:
            self._send_json(404, {"error": {"message": "not found"}})

    def _read_body(self):
        if "chunked" in self.headers.get("Transfer-Encoding", "").lower():
            chunks = []
            while True:
                line = self.rfile.readline().strip()
                size = int(line.split(b";", 1)[0], 16)
                if size == 0:
                    self.rfile.readline()
                    break
                chunks.append(self.rfile.read(size))
                self.rfile.read(2)
            return b"".join(chunks)
        length = int(self.headers.get("Content-Length", "0"))
        return self.rfile.read(length) if length else b"{}"

    def do_POST(self):
        if not self.path.rstrip("/").endswith("/chat/completions"):
            self._send_json(404, {"error": {"message": "not found"}})
            return
        raw = self._read_body()
        try:
            request = json.loads(raw.decode("utf-8"))
        except json.JSONDecodeError:
            self._send_json(400, {"error": {"message": "invalid json"}})
            return

        messages = request.get("messages", [])
        system_text = "\n".join(
            content_text(message.get("content", ""))
            for message in messages
            if message.get("role") == "system"
        )
        user_text = "\n".join(
            content_text(message.get("content", ""))
            for message in messages
            if message.get("role") == "user"
        )
        if "角色设定师" in system_text or "原始角色提示词" in user_text:
            reply = CHARACTER_PROMPT
        else:
            reply = SCRIPT
        print(
            f"[mock-openai] request path={self.path} messages={len(messages)} "
            f"reply={len(reply)} chars",
            flush=True,
        )
        self._send_json(200, {
            "id": "chatcmpl-mock-" + str(int(time.time() * 1000)),
            "object": "chat.completion",
            "created": int(time.time()),
            "model": request.get("model", "deepseek-chat"),
            "choices": [{
                "index": 0,
                "message": {"role": "assistant", "content": reply},
                "finish_reason": "stop",
            }],
            "usage": {
                "prompt_tokens": max(1, len(user_text) // 4),
                "completion_tokens": max(1, len(reply) // 4),
                "total_tokens": max(2, (len(user_text) + len(reply)) // 4),
            },
        })


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=18080)
    args = parser.parse_args()
    server = ThreadingHTTPServer((args.host, args.port), Handler)
    print(f"Mock OpenAI server listening on http://{args.host}:{args.port}", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
