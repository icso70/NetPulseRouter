#!/usr/bin/env python3
"""
NetPulse Router — Standalone MCP (Model Context Protocol) Companion Server
Supports TWO modes:
1) BRIDGE MODE (recommended): Talks to the NetPulse Android app over LAN HTTP/MCP
   Set: NETPULSE_BRIDGE_URL=http://<PHONE_IP>:8765/mcp  NETPULSE_TOKEN=np_...
2) DIRECT HG531 V1 MODE: Talks directly from PC to WE Huawei HG531 V1 (192.168.1.1)
   using legacy TLS (TLSv1.0 / SECLEVEL=0) without needing UC Browser 2013!
   Set: ROUTER_HOST=192.168.1.1  ROUTER_USER=admin  ROUTER_PASS=yourpass
"""
import hashlib
import json
import os
import re
import ssl
import sys
import urllib.parse
import urllib.request
import http.cookiejar
from typing import Any, Dict

BRIDGE_URL = os.environ.get("NETPULSE_BRIDGE_URL", "").strip()
BRIDGE_TOKEN = os.environ.get("NETPULSE_TOKEN", "").strip()
ROUTER_HOST = os.environ.get("ROUTER_HOST", "192.168.1.1").strip()
ROUTER_USER = os.environ.get("ROUTER_USER", "admin").strip()
ROUTER_PASS = os.environ.get("ROUTER_PASS", "admin").strip()


def make_legacy_ssl_context() -> ssl.SSLContext:
    """Create an SSLContext permitting TLS 1.0/1.1 & legacy ciphers ONLY for local LAN routers."""
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    try:
        import warnings
        with warnings.catch_warnings():
            warnings.simplefilter("ignore", DeprecationWarning)
            ctx.minimum_version = ssl.TLSVersion.TLSv1
    except Exception:
        pass
    try:
        ctx.set_ciphers("ALL:@SECLEVEL=0")
    except Exception:
        try:
            ctx.set_ciphers("DEFAULT:@SECLEVEL=1")
        except Exception:
            pass
    # Allow unsafe legacy renegotiation if OpenSSL 3.x exposes flag
    legacy_flag = getattr(ssl, "OP_LEGACY_SERVER_CONNECT", 0x4)
    ctx.options |= legacy_flag
    return ctx


class DirectHg531Client:
    def __init__(self, host: str, user: str, password: str):
        self.host = host
        self.base = f"https://{host}"
        self.user = user
        self.password = password
        self.jar = http.cookiejar.CookieJar()
        ctx = make_legacy_ssl_context()
        self.opener = urllib.request.build_opener(
            urllib.request.HTTPSHandler(context=ctx),
            urllib.request.HTTPCookieProcessor(self.jar),
        )
        self.logged_in = False
        self.csrf = ""

    def _req(self, path: str, data: Dict[str, str] | None = None) -> str:
        url = self.base + path
        headers = {"Cookie": "Language=en", "Referer": self.base + "/", "User-Agent": "NetPulseMCP/1.0"}
        encoded = None
        if data is not None:
            encoded = urllib.parse.urlencode(data).encode("utf-8")
            headers["Content-Type"] = "application/x-www-form-urlencoded"
        req = urllib.request.Request(url, data=encoded, headers=headers)
        with self.opener.open(req, timeout=12) as resp:
            text = resp.read().decode("utf-8", errors="replace")
        m = re.search(r'csrf_token["\']?\s*[:=]\s*["\']([A-Za-z0-9_\-+/=]{8,128})', text)
        if m:
            self.csrf = m.group(1)
        return text

    def login(self) -> bool:
        try:
            landing = self._req("/")
        except Exception:
            self.base = f"http://{self.host}"
            landing = self._req("/")
        ch_m = re.search(r'challange["\']?\s*[:=]\s*["\']([^"\']{4,64})', landing, re.I)
        challenge = ch_m.group(1) if ch_m else ""
        p_sha = hashlib.sha256(self.password.encode()).hexdigest()
        candidates = [
            hashlib.sha256((p_sha + challenge).encode()).hexdigest(),
            p_sha + challenge,
            hashlib.sha256((self.password + challenge).encode()).hexdigest(),
            p_sha,
            self.password,
        ]
        for pw in candidates:
            form = {"Username": self.user, "Password": pw}
            if challenge:
                form["challange"] = challenge
            resp = self._req("/index/login.cgi", form)
            if "login failure" not in resp.lower() and "incorrect" not in resp.lower():
                self.logged_in = True
                return True
        return False

    def call_tool(self, name: str, args: Dict[str, Any]) -> Dict[str, Any]:
        if not self.logged_in:
            if not self.login():
                return {"error": "Failed to login to HG531 V1. Verify ROUTER_HOST/USER/PASS."}
        if name == "router_get_status":
            html = self._req("/html/status/deviceinfo.asp")
            return {"model": "HG531 V1", "raw_excerpt": html[:800]}
        if name == "router_get_dsl_stats":
            html = self._req("/html/status/dslinfo.asp")
            return {"raw_dsl_excerpt": html[:1200]}
        if name == "router_get_wifi_config":
            html = self._req("/html/ntwkall/wlan.asp")
            return {"raw_wlan_excerpt": html[:1200]}
        if name == "router_reboot":
            self._req("/html/management/reset.asp")
            self._req("/html/management/reboot.cgi?RequestFile=/html/management/reset.asp", {"csrf_token": self.csrf, "action": "reboot"})
            return {"success": True, "message": "Reboot command sent to HG531 V1."}
        return {"error": f"Tool {name} is fully supported via Bridge Mode (Android App)."}


def forward_to_bridge(payload: Dict[str, Any]) -> Dict[str, Any]:
    data = json.dumps(payload).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    if BRIDGE_TOKEN:
        headers["Authorization"] = f"Bearer {BRIDGE_TOKEN}"
    req = urllib.request.Request(BRIDGE_URL, data=data, headers=headers, method="POST")
    with urllib.request.urlopen(req, timeout=30) as resp:
        raw = resp.read().decode("utf-8")
        return json.loads(raw) if raw.strip() else {}


TOOLS = [
    {"name": "router_get_status", "description": "Get router model, WAN IP, uptime, and TLS version", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "router_get_dsl_stats", "description": "Get DSL sync speed, SNR margin, attenuation, CRC errors", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "router_diagnose_speed", "description": "Run speed, ping, jitter, DNS & WiFi channel diagnostics", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "router_get_wifi_config", "description": "Get WiFi SSID, channel, bandwidth, encryption, WPS", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "router_update_wifi", "description": "Update WiFi SSID, password, channel, bandwidth, AES, Short GI, WPS", "inputSchema": {"type": "object", "properties": {"ssid": {"type": "string"}, "password": {"type": "string"}, "channel": {"type": "integer"}, "bandwidth": {"type": "string"}, "hidden": {"type": "boolean"}, "wps_enabled": {"type": "boolean"}, "aes_only": {"type": "boolean"}, "short_gi": {"type": "boolean"}}}},
    {"name": "router_auto_optimize", "description": "One-tap smart speed optimization (best channel + AES + WMM + Short GI + fastest DNS + QoS)", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "router_list_devices", "description": "List connected WiFi/LAN devices", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "router_block_device", "description": "Block or unblock device by MAC address", "inputSchema": {"type": "object", "properties": {"mac_address": {"type": "string"}, "blocked": {"type": "boolean"}}, "required": ["mac_address", "blocked"]}},
    {"name": "router_set_dns", "description": "Set primary/secondary DNS on router", "inputSchema": {"type": "object", "properties": {"primary_dns": {"type": "string"}, "secondary_dns": {"type": "string"}}, "required": ["primary_dns"]}},
    {"name": "router_set_qos", "description": "Set QoS mode: balanced|gaming|streaming|download", "inputSchema": {"type": "object", "properties": {"preset": {"type": "string"}, "enabled": {"type": "boolean"}}, "required": ["preset"]}},
    {"name": "router_reboot", "description": "Reboot the router", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "router_change_admin_password", "description": "Change router admin username/password", "inputSchema": {"type": "object", "properties": {"current_password": {"type": "string"}, "new_username": {"type": "string"}, "new_password": {"type": "string"}}, "required": ["current_password", "new_password"]}},
]


def main() -> None:
    direct = DirectHg531Client(ROUTER_HOST, ROUTER_USER, ROUTER_PASS)
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        try:
            msg = json.loads(line)
        except json.JSONDecodeError:
            continue

        # In Bridge Mode, forward straight to the Android app's embedded MCP server
        if BRIDGE_URL:
            try:
                reply = forward_to_bridge(msg)
                if reply:
                    sys.stdout.write(json.dumps(reply) + "\n")
                    sys.stdout.flush()
            except Exception as exc:
                err = {"jsonrpc": "2.0", "id": msg.get("id"), "error": {"code": -32000, "message": str(exc)}}
                sys.stdout.write(json.dumps(err) + "\n")
                sys.stdout.flush()
            continue

        # Direct HG531 V1 legacy TLS mode over stdio
        mid = msg.get("id")
        method = msg.get("method", "")
        if method == "initialize":
            result = {
                "protocolVersion": "2024-11-05",
                "capabilities": {"tools": {"listChanged": False}},
                "serverInfo": {"name": "netpulse-hg531-direct", "version": "1.0.0"},
            }
        elif method == "notifications/initialized":
            continue
        elif method == "ping":
            result = {}
        elif method == "tools/list":
            result = {"tools": TOOLS}
        elif method == "tools/call":
            params = msg.get("params", {})
            out = direct.call_tool(params.get("name", ""), params.get("arguments", {}))
            result = {"content": [{"type": "text", "text": json.dumps(out, ensure_ascii=False, indent=2)}], "isError": "error" in out}
        else:
            reply = {"jsonrpc": "2.0", "id": mid, "error": {"code": -32601, "message": f"Method not found: {method}"}}
            sys.stdout.write(json.dumps(reply) + "\n")
            sys.stdout.flush()
            continue

        sys.stdout.write(json.dumps({"jsonrpc": "2.0", "id": mid, "result": result}) + "\n")
        sys.stdout.flush()


if __name__ == "__main__":
    main()
