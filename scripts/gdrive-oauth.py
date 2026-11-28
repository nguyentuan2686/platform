"""One-time Google OAuth for the daily report upload (docs/runbooks/daily-report.md). Python stdlib only.

Run through scripts/gdrive-oauth.sh (Docker), not directly. Reads GDRIVE_CLIENT_ID and GDRIVE_CLIENT_SECRET from the
gitignored env file, opens a loopback redirect on 127.0.0.1:<port>, prints the Google consent URL (it holds the client
id, which Google treats as public for a Desktop client, nothing secret), exchanges the returned code (PKCE S256) for a
refresh token with scope drive.file, and writes GDRIVE_REFRESH_TOKEN into the env file. No secret is ever printed.

  --self-test   run the offline checks (scripts/test/gdrive-oauth.test.sh)
"""

import argparse
import base64
import hashlib
import http.server
import json
import os
import secrets
import sys
import tempfile
import urllib.error
import urllib.parse
import urllib.request

AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"
TOKEN_URL = "https://oauth2.googleapis.com/token"
SCOPE = "https://www.googleapis.com/auth/drive.file"
KEYS = ("GDRIVE_CLIENT_ID", "GDRIVE_CLIENT_SECRET", "GDRIVE_REFRESH_TOKEN", "GDRIVE_FOLDER_ID")


def read_env(path):
    """KEY=value lines (comments and blanks skipped) of the env file."""
    out = {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                k, v = line.split("=", 1)
                out[k.strip()] = v.strip()
    return out


def with_value(text, key, value):
    """The env file text with KEY set to value: replaced in place, or appended. Other lines are kept as they are."""
    lines = text.splitlines()
    done = False
    for i, line in enumerate(lines):
        if line.split("=", 1)[0].strip() == key and not line.lstrip().startswith("#"):
            lines[i] = f"{key}={value}"
            done = True
    if not done:
        lines.append(f"{key}={value}")
    return "\n".join(lines) + "\n"


def write_private(path, text):
    """Atomic replace with mode 0600 (the file holds secrets)."""
    folder = os.path.dirname(os.path.abspath(path))
    fd, tmp = tempfile.mkstemp(dir=folder, prefix=".gdrive-")
    try:
        os.chmod(tmp, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            f.write(text)
        os.replace(tmp, path)
    except BaseException:
        if os.path.exists(tmp):
            os.unlink(tmp)
        raise


def pkce():
    verifier = secrets.token_urlsafe(64)[:96]
    digest = hashlib.sha256(verifier.encode("ascii")).digest()
    return verifier, base64.urlsafe_b64encode(digest).rstrip(b"=").decode("ascii")


def auth_url(client_id, redirect, challenge, state):
    return AUTH_URL + "?" + urllib.parse.urlencode({
        "client_id": client_id,
        "redirect_uri": redirect,
        "response_type": "code",
        "scope": SCOPE,
        "access_type": "offline",
        "prompt": "consent",
        "code_challenge": challenge,
        "code_challenge_method": "S256",
        "state": state,
    })


def exchange(code, client_id, client_secret, redirect, verifier, token_url=TOKEN_URL):
    body = urllib.parse.urlencode({
        "code": code,
        "client_id": client_id,
        "client_secret": client_secret,
        "redirect_uri": redirect,
        "grant_type": "authorization_code",
        "code_verifier": verifier,
    }).encode("ascii")
    req = urllib.request.Request(token_url, data=body, method="POST",
                                 headers={"Content-Type": "application/x-www-form-urlencoded"})
    try:
        with urllib.request.urlopen(req, timeout=30) as res:
            payload = json.load(res)
    except urllib.error.HTTPError as e:
        # Only Google's short error code, never the body (or anything we sent).
        try:
            reason = json.load(e).get("error", "?")
        except ValueError:  # catch-ok: a non-JSON error page; the status code is enough
            reason = "?"
        raise SystemExit(f"gdrive-oauth: token exchange refused (HTTP {e.code}, {reason})") from None
    token = payload.get("refresh_token")
    if not token:
        raise SystemExit("gdrive-oauth: Google returned no refresh token (revoke the app's access and run again)")
    return token


def wait_for_code(port, state):
    """Serves one redirect on 0.0.0.0:port (the container side of 127.0.0.1:port) and returns its code."""
    result = {}

    class Handler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):  # noqa: N802 (http.server API)
            q = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
            ok = q.get("state", [""])[0] == state and "code" in q
            if ok:
                result["code"] = q["code"][0]
            else:
                result["error"] = q.get("error", ["state mismatch or no code"])[0]
            self.send_response(200 if ok else 400)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.end_headers()
            msg = "Xong. Quay lại cửa sổ terminal." if ok else "Không thành công. Xem cửa sổ terminal."
            self.wfile.write(f"<!doctype html><meta charset=utf-8><p>{msg}</p>".encode("utf-8"))

        def log_message(self, *args):  # the request line holds the code: never log it
            pass

    with http.server.HTTPServer(("0.0.0.0", port), Handler) as srv:
        while not result:
            srv.handle_request()
    if "error" in result:
        raise SystemExit(f"gdrive-oauth: consent failed ({result['error']})")
    return result["code"]


def self_test():
    text = "# comment\nGDRIVE_CLIENT_ID=cid\nGDRIVE_REFRESH_TOKEN=old\n"
    assert with_value(text, "GDRIVE_REFRESH_TOKEN", "new") == "# comment\nGDRIVE_CLIENT_ID=cid\nGDRIVE_REFRESH_TOKEN=new\n"
    assert with_value("A=1", "GDRIVE_REFRESH_TOKEN", "t") == "A=1\nGDRIVE_REFRESH_TOKEN=t\n"
    assert with_value("#GDRIVE_REFRESH_TOKEN=x\n", "GDRIVE_REFRESH_TOKEN", "t").endswith("GDRIVE_REFRESH_TOKEN=t\n")
    verifier, challenge = pkce()
    assert 43 <= len(verifier) <= 128 and "=" not in challenge
    url = urllib.parse.urlparse(auth_url("cid", "http://127.0.0.1:8765/", challenge, "st"))
    q = urllib.parse.parse_qs(url.query)
    assert q["scope"] == [SCOPE] and q["access_type"] == ["offline"] and q["code_challenge_method"] == ["S256"]
    assert q["redirect_uri"] == ["http://127.0.0.1:8765/"] and q["prompt"] == ["consent"]
    with tempfile.TemporaryDirectory() as d:
        p = os.path.join(d, "gdrive-secrets.env")
        write_private(p, "GDRIVE_CLIENT_ID=cid\n")
        assert oct(os.stat(p).st_mode & 0o777) == "0o600"
        assert read_env(p) == {"GDRIVE_CLIENT_ID": "cid"}
    print("ok gdrive-oauth self-test")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--env-file")
    ap.add_argument("--port", type=int, default=8765)
    ap.add_argument("--self-test", action="store_true")
    args = ap.parse_args()
    if args.self_test:
        self_test()
        return
    if not args.env_file:
        ap.error("--env-file is required")
    if not os.path.exists(args.env_file):
        write_private(args.env_file, "".join(f"{k}=\n" for k in KEYS))
        raise SystemExit(f"gdrive-oauth: created {args.env_file}; fill GDRIVE_CLIENT_ID and GDRIVE_CLIENT_SECRET, "
                         "then run again")
    env = read_env(args.env_file)
    missing = [k for k in ("GDRIVE_CLIENT_ID", "GDRIVE_CLIENT_SECRET") if not env.get(k)]
    if missing:
        raise SystemExit(f"gdrive-oauth: {', '.join(missing)} empty in {args.env_file}")
    redirect = f"http://127.0.0.1:{args.port}/"
    verifier, challenge = pkce()
    state = secrets.token_urlsafe(24)
    print("Mở link này trong trình duyệt, đăng nhập đúng tài khoản Gmail của anh và bấm Cho phép:\n")
    print(auth_url(env["GDRIVE_CLIENT_ID"], redirect, challenge, state), flush=True)
    print(f"\nĐang chờ Google chuyển về {redirect} ...", flush=True)
    code = wait_for_code(args.port, state)
    token = exchange(code, env["GDRIVE_CLIENT_ID"], env["GDRIVE_CLIENT_SECRET"], redirect, verifier)
    with open(args.env_file, encoding="utf-8") as f:
        text = f.read()
    write_private(args.env_file, with_value(text, "GDRIVE_REFRESH_TOKEN", token))
    print(f"gdrive-oauth: GDRIVE_REFRESH_TOKEN written to {args.env_file} (value not shown)")
    if not env.get("GDRIVE_FOLDER_ID"):
        print("gdrive-oauth: still empty: GDRIVE_FOLDER_ID (the id at the end of the folder's Drive URL)")


if __name__ == "__main__":
    sys.exit(main())
