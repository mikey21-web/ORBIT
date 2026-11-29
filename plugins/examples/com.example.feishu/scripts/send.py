#!/usr/bin/env python3
"""\u901a\u8fc7\u98de\u4e66\u81ea\u5b9a\u4e49\u673a\u5668\u4eba webhook \u53d1\u4e00\u6761\u6587\u672c\u6d88\u606f\u3002

\u53c2\u6570\u6765\u81ea ORBIT_PLUGIN_ARGS \u6307\u5411\u7684 JSON \u6587\u4ef6\uff08P1b \u7684\u7ea6\u5b9a\uff09\uff1b\u6ca1\u6709\u8fd9\u4e2a\u73af\u5883\u53d8\u91cf\u65f6\u4ece stdin \u8bfb\u3002
\u6700\u540e\u4e00\u884c\u8f93\u51fa JSON\uff0c\u4f9b Orbit \u5f53\u5de5\u5177\u7ed3\u679c\uff1b\u5931\u8d25\u65f6\u9000\u51fa\u7801\u975e\u96f6\u3002
"""

import base64
import hashlib
import hmac
import json
import os
import sys
import time
import urllib.error
import urllib.request

MAX_TEXT = 20000
WEBHOOK_PREFIX = "https://open.feishu.cn/open-apis/bot/v2/hook/"


def fail(message, code=2):
    print(json.dumps({"ok": False, "error": message}, ensure_ascii=False))
    sys.exit(code)


def load_args():
    path = os.environ.get("ORBIT_PLUGIN_ARGS", "").strip()
    try:
        if path:
            with open(path, encoding="utf-8") as f:
                return json.load(f)
        return json.load(sys.stdin)
    except (OSError, ValueError) as e:
        fail("could not read arguments: {}".format(type(e).__name__))


def main():
    args = load_args()
    if not isinstance(args, dict):
        fail("arguments must be a JSON object")
    webhook = str(args.get("webhook", "")).strip()
    text = str(args.get("text", ""))
    secret = str(args.get("secret", "")).strip()
    if not webhook.startswith(WEBHOOK_PREFIX):
        fail("webhook must be a Feishu custom bot URL")
    if not text.strip():
        fail("text is empty")
    if len(text) > MAX_TEXT:
        fail("text is too long")

    payload = {"msg_type": "text", "content": {"text": text}}
    if secret:
        timestamp = str(int(time.time()))
        string_to_sign = "{}\n{}".format(timestamp, secret)
        sign = base64.b64encode(
            hmac.new(string_to_sign.encode("utf-8"), digestmod=hashlib.sha256).digest()
        ).decode("utf-8")
        payload["timestamp"] = timestamp
        payload["sign"] = sign

    request = urllib.request.Request(
        webhook,
        data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
        headers={"Content-Type": "application/json; charset=utf-8"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            body = response.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", "replace")
        if secret:
            body = body.replace(secret, "***")
        fail("HTTP {}: {}".format(e.code, body[:500]), 1)
    except Exception as e:  # \u7f51\u7edc\u5931\u8d25\u6309\u666e\u901a\u9519\u8bef\u8fd4\u56de\uff0c\u4e0d\u91cd\u8bd5
        fail("request failed: {}".format(type(e).__name__), 1)

    try:
        data = json.loads(body)
    except ValueError:
        fail("unexpected response: {}".format(body[:500]), 1)
    code = data.get("code", data.get("StatusCode"))
    if code not in (0, None):
        fail(
            "Feishu error {}: {}".format(
                code, data.get("msg") or data.get("StatusMessage", "")
            ),
            1,
        )
    print(json.dumps({"ok": True, "code": code, "msg": data.get("msg", "")}, ensure_ascii=False))


if __name__ == "__main__":
    main()
