#!/usr/bin/env python3
"""Connectivity tester for Java (TCP/PROXY), Bedrock (NXS/RakNet/NetherNet), and Squaremap."""

import argparse
import json
from pathlib import Path
import re
import socket
import struct
import sys
import time
import urllib.error
import urllib.request

RAKNET_MAGIC = bytes.fromhex("00ffff00fefefefefdfdfdfd12345678")
FORMATTING_RE = re.compile(r"§.")
DEFAULT_NXS_ENDPOINT = "https://nethernet.playit.gg"


def strip_formatting(text: str) -> str:
    return FORMATTING_RE.sub("", text)


def flatten_motd(description) -> str:
    if isinstance(description, str):
        return strip_formatting(description)
    if isinstance(description, dict):
        parts = [description.get("text", "")]
        for extra in description.get("extra", []):
            parts.append(flatten_motd(extra))
        return strip_formatting("".join(parts))
    return str(description)


def encode_varint(value: int) -> bytes:
    out = bytearray()
    value &= 0xFFFFFFFF
    while True:
        byte = value & 0x7F
        value >>= 7
        if value:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            break
    return bytes(out)


def read_varint(sock: socket.socket) -> int:
    value = 0
    for i in range(5):
        raw = sock.recv(1)
        if not raw:
            raise ConnectionError("Unexpected EOF while reading VarInt")
        byte = raw[0]
        value |= (byte & 0x7F) << (7 * i)
        if not (byte & 0x80):
            return value
    raise ValueError("VarInt is too large")


def recv_exact(sock: socket.socket, length: int) -> bytes:
    buf = bytearray()
    while len(buf) < length:
        chunk = sock.recv(length - len(buf))
        if not chunk:
            raise ConnectionError("Unexpected EOF while reading payload")
        buf.extend(chunk)
    return bytes(buf)


def test_java(host: str, port: int, timeout: float, use_proxy_protocol: bool) -> bool:
    mode = "TCP+PROXY" if use_proxy_protocol else "TCP"
    print(f"[Java]        Testing {host}:{port} ({mode})...")
    start = time.monotonic()
    try:
        with socket.create_connection((host, port), timeout=timeout) as sock:
            sock.settimeout(timeout)
            if use_proxy_protocol:
                proxy_header = f"PROXY TCP4 127.0.0.1 127.0.0.1 12345 {port}\r\n".encode("ascii")
                sock.sendall(proxy_header)
            host_bytes = host.encode("utf-8")
            handshake = (
                encode_varint(0x00)
                + encode_varint(769)
                + encode_varint(len(host_bytes))
                + host_bytes
                + struct.pack(">H", port)
                + encode_varint(1)  # Next state: status
            )
            sock.sendall(encode_varint(len(handshake)) + handshake)
            # Status request packet (id 0x00)
            sock.sendall(encode_varint(1) + encode_varint(0x00))

            _packet_len = read_varint(sock)
            packet_id = read_varint(sock)
            if packet_id != 0x00:
                raise ValueError(f"Unexpected packet ID: {packet_id}")
            json_len = read_varint(sock)
            payload = recv_exact(sock, json_len)
            latency_ms = (time.monotonic() - start) * 1000

        status = json.loads(payload.decode("utf-8"))
        version = status.get("version", {}).get("name", "unknown")
        players = status.get("players", {})
        online = players.get("online", "?")
        max_players = players.get("max", "?")
        motd = flatten_motd(status.get("description", "")).replace("\n", " | ").strip()
        print(f"[Java]        OK ({latency_ms:.1f} ms) | Version: {version} | Players: {online}/{max_players}")
        print(f"              MOTD: {motd}")
        return True
    except (OSError, ValueError, json.JSONDecodeError) as exc:
        print(f"[Java]        FAIL: {exc}")
        return False


def test_bedrock_nxs(bedrock_host: str | None, port: int, timeout: float) -> bool:
    url = f"https://{bedrock_host}:{port}" if bedrock_host else DEFAULT_NXS_ENDPOINT
    print(f"[Bedrock NXS] Testing {url} (HTTPS signaling)...")
    start = time.monotonic()
    req = urllib.request.Request(url, method="HEAD", headers={"User-Agent": "mc-server-test/1.0"})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            latency_ms = (time.monotonic() - start) * 1000
            print(f"[Bedrock NXS] OK ({latency_ms:.1f} ms) | HTTP {resp.status}")
            return True
    except urllib.error.HTTPError as exc:
        # Signaling endpoints normally return 404/405 on '/' — receiving an HTTP status proves reachability.
        latency_ms = (time.monotonic() - start) * 1000
        print(f"[Bedrock NXS] OK ({latency_ms:.1f} ms) | HTTP {exc.code}")
        return True
    except (urllib.error.URLError, OSError) as exc:
        print(f"[Bedrock NXS] FAIL: {exc}")
        return False


def test_bedrock_raknet(host: str, port: int, timeout: float) -> bool:
    print(f"[Bedrock UDP] Testing {host}:{port} (RakNet)...")
    timestamp_ms = int(time.time() * 1000)
    client_guid = 0x123456789ABCDEF0
    payload = struct.pack(">BQ", 0x01, timestamp_ms) + RAKNET_MAGIC + struct.pack(">Q", client_guid)

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.settimeout(timeout)
    start = time.monotonic()
    try:
        sock.sendto(payload, (host, port))
        data, addr = sock.recvfrom(4096)
        latency_ms = (time.monotonic() - start) * 1000

        if not data or data[0] != 0x1C or len(data) < 35:
            print(
                f"[Bedrock UDP] OK ({latency_ms:.1f} ms) from {addr[0]}:{addr[1]} "
                f"(unexpected reply: {len(data)} bytes)"
            )
            return True

        str_len = struct.unpack(">H", data[33:35])[0]
        raw_motd = data[35 : 35 + str_len].decode("utf-8", errors="replace")
        parts = raw_motd.split(";")
        if len(parts) >= 6:
            edition, motd1, _proto, version, online, max_players = parts[:6]
            motd2 = parts[7] if len(parts) > 7 else ""
            motd_clean = strip_formatting(f"{motd1} | {motd2}".strip(" |"))
            print(
                f"[Bedrock UDP] OK ({latency_ms:.1f} ms) | {edition} {version} | Players: {online}/{max_players}"
            )
            print(f"              MOTD: {motd_clean}")
        else:
            print(f"[Bedrock UDP] OK ({latency_ms:.1f} ms) | Raw: {strip_formatting(raw_motd)}")
        return True
    except socket.timeout:
        print(f"[Bedrock UDP] FAIL: Connection timed out after {timeout:.1f}s")
        return False
    except OSError as exc:
        print(f"[Bedrock UDP] FAIL: {exc}")
        return False
    finally:
        sock.close()


def test_bedrock_nethernet_tcp(host: str, port: int, timeout: float) -> bool:
    print(f"[Bedrock TCP] Testing {host}:{port} (NetherNet TCP)...")
    start = time.monotonic()
    try:
        with socket.create_connection((host, port), timeout=timeout) as sock:
            sock.settimeout(timeout)
            request = f"GET / HTTP/1.1\r\nHost: {host}:{port}\r\nConnection: close\r\n\r\n"
            sock.sendall(request.encode("ascii"))
            data = sock.recv(1024)
            latency_ms = (time.monotonic() - start) * 1000

        if data:
            first_line = data.decode("utf-8", errors="replace").splitlines()[0].strip()
            print(f"[Bedrock TCP] OK ({latency_ms:.1f} ms) | Response: {first_line}")
        else:
            print(f"[Bedrock TCP] OK ({latency_ms:.1f} ms) | TCP signaling port accepted connection")
        return True
    except OSError as exc:
        print(f"[Bedrock TCP] FAIL: {exc}")
        return False


def test_squaremap(host: str, port: int, timeout: float, map_url: str | None = None) -> bool:
    if map_url:
        base = map_url.rstrip("/")
        targets = [f"{base}/", f"{base}/tiles/settings.json"]
    else:
        targets = [f"http://{host}:{port}"]
    all_ok = True
    for url in targets:
        print(f"[Squaremap]   Testing {url}...")
        start = time.monotonic()
        try:
            with urllib.request.urlopen(url, timeout=timeout) as resp:
                latency_ms = (time.monotonic() - start) * 1000
                if resp.status == 200:
                    print(f"[Squaremap]   OK ({latency_ms:.1f} ms) | HTTP {resp.status}")
                else:
                    print(f"[Squaremap]   FAIL: Unexpected HTTP {resp.status}")
                    all_ok = False
        except (urllib.error.URLError, OSError) as exc:
            print(f"[Squaremap]   FAIL: {exc}")
            all_ok = False
    return all_ok


def check_startup_hooks(log_path: str) -> bool:
    print(f"[Hooks]       Checking CrossplayCore startup hooks in {log_path}...")
    path = Path(log_path)
    if not path.is_file():
        print(f"[Hooks]       FAIL: Log file not found: {log_path}")
        return False

    lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
    boot_start = 0
    for idx, line in enumerate(lines):
        if "Loading server plugin CrossplayCore" in line or "Starting minecraft server" in line:
            boot_start = idx
    boot_lines = lines[boot_start:]

    enabled_ok = any("CrossplayCore 1.0.0 enabled" in line for line in boot_lines)
    patched_re = re.compile(r"Patched \d+ command descriptions")
    patched_ok = any(patched_re.search(line) for line in boot_lines)
    bad_re = re.compile(
        r"Could not reflect|Could not hook|Could not initialize|Could not patch|Could not unwrap|Failed to|Exception|\bERROR\b|\bWARN\b"
    )
    bad_lines = [line for line in boot_lines if "CrossplayCore" in line and bad_re.search(line)]

    ok = enabled_ok and patched_ok and not bad_lines
    if ok:
        print("[Hooks]       OK | CrossplayCore enabled, descriptions patched, 0 hook warnings/errors")
    else:
        if not enabled_ok:
            print("[Hooks]       FAIL: Missing 'CrossplayCore 1.0.0 enabled' in latest boot")
        if not patched_ok:
            print("[Hooks]       FAIL: Missing 'Patched <N> command descriptions' in latest boot")
        for line in bad_lines[:10]:
            print(f"[Hooks]       FAIL: {line}")
    return ok


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Test Minecraft Java (TCP/PROXY), Bedrock (NXS/RakNet/NetherNet), and Squaremap."
    )
    parser.add_argument("--host", default="127.0.0.1", help="Server hostname or IP (default: 127.0.0.1)")
    parser.add_argument("--java-port", type=int, default=25565, help="Java TCP port (default: 25565)")
    parser.add_argument("--bedrock-host", default=None, help="Optional Bedrock NXS tunnel hostname")
    parser.add_argument("--bedrock-port", type=int, default=19132, help="Bedrock port (default: 19132)")
    parser.add_argument(
        "--bedrock-mode",
        choices=("nxs", "raknet", "nethernet-tcp"),
        default="nxs",
        help="Bedrock check mode (default: nxs)",
    )
    parser.add_argument("--squaremap-port", type=int, default=8080, help="Squaremap HTTP port (default: 8080)")
    parser.add_argument("--map-url", default=None, help="Optional public Squaremap URL (e.g. https://csmp.shares.zrok.io)")
    parser.add_argument("--skip-squaremap", action="store_true", help="Skip the Squaremap HTTP check")
    parser.add_argument(
        "--check-hooks",
        nargs="?",
        const="data/logs/latest.log",
        default=None,
        metavar="LOG_PATH",
        help="Assert CrossplayCore startup reflection hooks in latest.log (default: data/logs/latest.log)",
    )
    parser.add_argument("--hooks-only", action="store_true", help="Only run the CrossplayCore startup hook check")
    parser.add_argument("--timeout", type=float, default=3.0, help="Socket/HTTP timeout in seconds (default: 3.0)")

    proxy_group = parser.add_mutually_exclusive_group()
    proxy_group.add_argument("--proxy-protocol", action="store_true", help="Send HAProxy PROXY v1 header for Java")
    proxy_group.add_argument("--no-proxy-protocol", action="store_true", help="Do not send PROXY v1 header for Java")

    mode_group = parser.add_mutually_exclusive_group()
    mode_group.add_argument("--java-only", action="store_true", help="Only test Java Edition TCP ping")
    mode_group.add_argument("--bedrock-only", action="store_true", help="Only test Bedrock Edition endpoint")
    args = parser.parse_args()

    results = []
    if args.hooks_only:
        log_path = args.check_hooks or "data/logs/latest.log"
        results.append(check_startup_hooks(log_path))
        return 0 if all(results) else 1

    if args.proxy_protocol:
        use_proxy = True
    elif args.no_proxy_protocol:
        use_proxy = False
    else:
        use_proxy = args.host in ("127.0.0.1", "localhost")

    if not args.bedrock_only:
        results.append(test_java(args.host, args.java_port, args.timeout, use_proxy))
    if not args.java_only:
        if args.bedrock_mode == "nxs":
            results.append(test_bedrock_nxs(args.bedrock_host, args.bedrock_port, args.timeout))
        elif args.bedrock_mode == "raknet":
            results.append(test_bedrock_raknet(args.host, args.bedrock_port, args.timeout))
        else:
            results.append(test_bedrock_nethernet_tcp(args.host, args.bedrock_port, args.timeout))
    if not args.java_only and not args.bedrock_only and not args.skip_squaremap:
        results.append(test_squaremap(args.host, args.squaremap_port, args.timeout, args.map_url))
    if args.check_hooks:
        results.append(check_startup_hooks(args.check_hooks))

    return 0 if all(results) else 1


if __name__ == "__main__":
    sys.exit(main())
