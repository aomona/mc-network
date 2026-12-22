"""Run as ep_proxy. Can release a waiting operator, never start a restart itself."""
import fcntl
import hashlib
import os
from pathlib import Path
import secrets
import socket
import struct
import sys
import time

BACKENDS = ("lobby", "survival", "creative_flat", "creative_seed")
OLD_BRIDGE = "77a1a32eef49d05769c9600996e9d16e09ae421aebfb6d6c9292ecb3b72001c8"


def bootstrap(dir, action, targets):
    # The first deployment replaces a bridge without voting. Use existing loopback RCON.
    token = (dir / "token").read_text().strip()

    def run(name, command):
        password = hashlib.sha256(f"mc-console/{name}/{token}".encode()).hexdigest()
        with socket.create_connection(("127.0.0.1", 26571 + BACKENDS.index(name)), timeout=5) as sock:
            with sock.makefile("rb") as stream:
                for index, kind, text in [(1, 3, password), (2, 2, command)]:
                    data = text.encode()
                    sock.sendall(struct.pack("<iii", len(data)+10, index, kind)+data+b"\0\0")
                    length, sender, _ = struct.unpack("<iii", stream.read(12))
                    if sender != index or not 10 <= length <= 65536:
                        raise RuntimeError("RCON unavailable")
                    stream.read(length-8)

    if action == "wait":
        until = time.monotonic()+300
        for seconds, label in [(300, "5分"), (60, "1分"), (30, "30秒")]:
            time.sleep(max(0, until-time.monotonic()-seconds))
            for name in BACKENDS:
                run(name, f"say 【再起動】{label}後に再起動します。しばらくしてから再接続してください。")
        time.sleep(max(0, until-time.monotonic()))
    else:
        for name in (BACKENDS if "proxy" in targets else targets):
            run(name, "kick @a サーバーを再起動しています。しばらくしてから、もう一度接続してください。")


def request(dir, action, targets):
    if action not in ("drain", "wait") or not targets or any(t not in (*BACKENDS, "proxy") for t in targets):
        raise ValueError("invalid maintenance request")
    if action == "drain" and len(targets) != 1:
        raise ValueError("drain one service at a time")
    with (dir / "maintenance.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        if hashlib.sha256((dir.parent / "aomona-bridge.jar").read_bytes()).hexdigest() == OLD_BRIDGE:
            bootstrap(dir, action, targets)
            return
        nonce = secrets.token_hex(16)
        pending = dir / "maintenance.request"
        result = dir / "maintenance.response"
        tmp = dir / ("maintenance-" + nonce)
        tmp.write_text(f"{nonce} {action} " + ", ".join(targets))
        os.replace(tmp, pending)
        try:
            deadline = time.monotonic() + (330 if action == "wait" else 20)
            while time.monotonic() < deadline:
                if result.is_file() and result.read_text().strip() == nonce:
                    if action == "drain":
                        time.sleep(0.5)
                    return
                pending.touch(exist_ok=True)
                time.sleep(0.5)
            raise TimeoutError("Velocity did not confirm maintenance")
        finally:
            pending.unlink(missing_ok=True)
            result.unlink(missing_ok=True)


if __name__ == "__main__":
    request(Path(sys.argv[1]), sys.argv[2], sys.argv[3:])
