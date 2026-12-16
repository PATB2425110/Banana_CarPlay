#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
DBPlay 调试反连隧道中继 v7（VIN 车队化）

链路：
    车机 App --(出站)--> :7000  [本进程]  :<adb_port> --(入站)--> 开发者 adb

v7 在 v6 的认证 / 冷却 / 状态落盘 / 双向桥接之上增加：
  1. 新握手帧 `DBPLAY-TUNNEL <secret> vin=<VIN> app=<version>`；
     老帧 `DBPLAY-TUNNEL <secret>` 继续照旧接受，走 default 槽。
  2. default 槽固定 15555；VIN 槽 15600 + (VIN 后 6 位数字 % 200)，
     冲突时在 15600..15799 内线性探测。
  3. 同 VIN last-wins；同时在线上限 20 台，超限拒绝并写明日志。
  4. status.json 增加 `devices`，既有 device_online / device_addr / adb_port
     继续表示 default 槽，老脚本不受影响。

独立运行：
    python3 relay_v7.py --listen 7000
自检：
    python3 relay_v7.py --selftest

⚠️ 本文件不读取、不写入任何口令；口令白名单仍只从环境变量来。
"""

import argparse
import json
import os
import re
import select
import socket
import tempfile
import threading
import time

MAGIC = "DBPLAY-TUNNEL"
DEFAULT_ADB_PORT = 15555
VIN_PORT_BASE = 15600
VIN_PORT_SPAN = 200
VIN_PORT_LAST = VIN_PORT_BASE + VIN_PORT_SPAN - 1
MAX_ONLINE_DEVICES = 20
DEFAULT_KEY = "default"

SECRET_WAIT = 12.0
MIN_SECRET_LEN = 12
LEGACY_SECRETS = {"dbplay-2026"}
AUTH_FAIL_WINDOW = 60.0
AUTH_FAIL_MAX = 8
AUTH_COOLDOWN = 600.0
LOG_WINDOW = 10.0


def log(msg):
    print("[%s] %s" % (time.strftime("%H:%M:%S"), msg), flush=True)


def close_quiet(sock):
    try:
        sock.close()
    except Exception:
        pass


def load_secrets():
    out = set()
    for name in ("DBPLAY_TUNNEL_SECRETS", "DBPLAY_TUNNEL_SECRET"):
        for item in (os.environ.get(name) or "").split(","):
            item = item.strip()
            if item:
                out.add(item)
    return out


SECRETS = load_secrets()
WEAK_MODE = not SECRETS


def secret_ok(sec):
    """历史兼容口令 -> 放行；白名单非空 -> 精确匹配；否则弱校验。"""
    if sec in LEGACY_SECRETS:
        return True
    if SECRETS:
        return sec in SECRETS
    if len(sec) < MIN_SECRET_LEN:
        return False
    return all(33 <= ord(c) <= 126 for c in sec)


def clean_vin(value):
    """握手字段只保留 VIN 常用字符，避免状态文件/日志被控制字符污染。"""
    if not value:
        return None
    text = value.strip().upper()
    text = re.sub(r"[^A-Z0-9-]", "", text)
    return text[:32] or None


def vin_port_start(vin):
    """
    VIN 槽的起始端口。

    口径是「VIN 后 6 位数字 % 200」。先取 VIN 内的数字串，再取末 6 位；
    完全没有数字时用稳定哈希兜底，保证同一 VIN 每次落到同一段。
    """
    digits = "".join(ch for ch in vin if ch.isdigit())
    if digits:
        return VIN_PORT_BASE + (int(digits[-6:]) % VIN_PORT_SPAN)
    return VIN_PORT_BASE + (sum(ord(c) for c in vin) % VIN_PORT_SPAN)


def parse_hello(line):
    """
    解析握手行。

    返回 (secret, vin, app_version)；格式不对返回 None。
    老帧只有 MAGIC 与 secret，vin/app_version 均为 None。
    """
    try:
        text = line.decode("utf-8", "replace").strip()
    except Exception:
        return None
    tokens = text.split()
    if len(tokens) < 2 or tokens[0] != MAGIC:
        return None
    secret = tokens[1]
    vin = None
    app_version = None
    for token in tokens[2:]:
        if token.startswith("vin="):
            vin = clean_vin(token[4:])
        elif token.startswith("app="):
            app_version = token[4:][:64] or None
    return secret, vin, app_version


def read_hello(conn):
    """读一行握手帧（最多 512 字节，兼容 CRLF）。"""
    line = b""
    while len(line) < 512:
        ch = conn.recv(1)
        if not ch or ch == b"\n":
            break
        line += ch
    return line.rstrip(b"\r")


def set_keepalive(sock):
    try:
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_KEEPALIVE, 1)
        sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_KEEPIDLE, 30)
        sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_KEEPINTVL, 10)
        sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_KEEPCNT, 3)
    except Exception:
        pass


def bind_listener(host, port):
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind((host, port))
    srv.listen(32)
    return srv


class DeviceSlot:
    """一条在线车机连接及其专属 adb 端口。"""

    def __init__(self, key, vin, port, conn, addr, app_version):
        self.key = key
        self.vin = vin
        self.port = port
        self.conn = conn
        self.addr = addr
        self.app_version = app_version or ""
        self.connected_at = time.time()
        self.last_seen = self.connected_at
        self.bridge_busy = False


class AdbListener:
    """某个设备槽的本地 adb 入口监听器。"""

    def __init__(self, service, port, key):
        self.service = service
        self.port = port
        self.key = key
        self.srv = bind_listener("127.0.0.1", port)
        self.stopped = False
        self.thread = threading.Thread(
            target=self.run, name="adb-listener-%d" % port, daemon=True
        )

    def start(self):
        self.thread.start()

    def close(self):
        self.stopped = True
        close_quiet(self.srv)

    def run(self):
        log("开发者 adb 监听 127.0.0.1:%d（槽 %s）" % (self.port, self.key))
        while not self.stopped:
            try:
                conn, addr = self.srv.accept()
            except Exception:
                break
            conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            self.service.on_adb_client(self.key, self.port, conn, addr)


class Service:
    def __init__(self, device_port=7000, default_adb_port=DEFAULT_ADB_PORT,
                 status_file="/run/dbplay-tunnel/status.json"):
        self.device_port = device_port
        self.default_adb_port = default_adb_port
        self.status_file = status_file
        self.started_at = time.time()
        self.lock = threading.Lock()
        # 事件写与 5 秒巡检可能同时落盘；共用同一个 .tmp 会互相抢掉文件。
        self.status_lock = threading.Lock()
        self.stop_event = threading.Event()
        self.slots = {}
        self.port_owners = {}
        self.adb_listeners = {}
        self.log_last = {}
        self.fail_hist = {}
        self.cooldown = {}
        self.stats = {
            "adb_clients": 0,
            "auth_ok_total": 0,
            "auth_fail_total": 0,
            "rejected_offline_total": 0,
            "rejected_busy_total": 0,
            "rejected_cap_total": 0,
            "sessions_total": 0,
            "bytes_device_to_adb": 0,
            "bytes_adb_to_device": 0,
        }
        self.device_srv = None

    # ---------------------------------------------------------------- start

    def start(self):
        self.device_srv = bind_listener("0.0.0.0", self.device_port)
        self.device_port = self.device_srv.getsockname()[1]
        default_listener = AdbListener(self, self.default_adb_port, DEFAULT_KEY)
        with self.lock:
            self.adb_listeners[self.default_adb_port] = default_listener
            self.port_owners[self.default_adb_port] = DEFAULT_KEY
        default_listener.start()
        threading.Thread(target=self.device_loop, name="device-listener", daemon=True).start()
        threading.Thread(target=self.status_loop, name="status-loop", daemon=True).start()
        if WEAK_MODE:
            log("口令模式：弱校验（白名单为空；要求长度>=%d）" % MIN_SECRET_LEN)
        else:
            log("口令模式：白名单 %d 条" % len(SECRETS))
        log("车机监听 0.0.0.0:%d；default adb=%d；VIN 槽=%d..%d"
            % (self.device_port, self.default_adb_port, VIN_PORT_BASE, VIN_PORT_LAST))
        return self.device_port

    def stop(self):
        self.stop_event.set()
        close_quiet(self.device_srv)
        with self.lock:
            listeners = list(self.adb_listeners.values())
            slots = list(self.slots.values())
            self.adb_listeners.clear()
            self.slots.clear()
            self.port_owners.clear()
        for listener in listeners:
            listener.close()
        for slot in slots:
            close_quiet(slot.conn)

    # --------------------------------------------------------------- logging

    def log_throttled(self, key, msg, window=LOG_WINDOW):
        now = time.time()
        with self.lock:
            st = self.log_last.setdefault(key, [0.0, 0])
            if now - st[0] < window:
                st[1] += 1
                return
            n = st[1]
            st[0] = now
            st[1] = 0
        log(msg if not n else "%s（另有 %d 条同类已折叠）" % (msg, n))

    # ---------------------------------------------------------- auth limits

    def ip_allowed(self, ip):
        now = time.time()
        with self.lock:
            until = self.cooldown.get(ip, 0)
            if until > now:
                return False
            if until:
                self.cooldown.pop(ip, None)
                self.fail_hist.pop(ip, None)
        return True

    def note_auth_fail(self, ip):
        now = time.time()
        with self.lock:
            hist = [t for t in self.fail_hist.get(ip, []) if now - t < AUTH_FAIL_WINDOW]
            hist.append(now)
            self.fail_hist[ip] = hist
            if len(hist) >= AUTH_FAIL_MAX:
                self.cooldown[ip] = now + AUTH_COOLDOWN
                self.fail_hist[ip] = []
                return True
        return False

    # -------------------------------------------------------- device accept

    def device_loop(self):
        while not self.stop_event.is_set():
            try:
                conn, addr = self.device_srv.accept()
            except Exception:
                break
            conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            set_keepalive(conn)
            threading.Thread(
                target=self.handle_device,
                args=(conn, addr),
                name="device-handshake",
                daemon=True,
            ).start()

    def handle_device(self, conn, addr):
        ip = addr[0]
        if not self.ip_allowed(ip):
            self.log_throttled("cooldown-" + ip, "冷却期内拒绝 %s" % (addr,))
            close_quiet(conn)
            return

        try:
            ready, _, _ = select.select([conn], [], [], SECRET_WAIT)
            if not ready:
                with self.lock:
                    self.stats["auth_fail_total"] += 1
                self.log_throttled("silent", "来自 %s 的连接未发口令，断开" % (addr,))
                if self.note_auth_fail(ip):
                    log("⚠️ %s 认证失败次数过多，冷却 %d 秒" % (ip, int(AUTH_COOLDOWN)))
                close_quiet(conn)
                return
            conn.settimeout(3)
            line = read_hello(conn)
            conn.settimeout(None)
        except Exception as e:
            self.log_throttled("readfail", "读取口令失败：%s" % e)
            close_quiet(conn)
            return

        parsed = parse_hello(line)
        if parsed is None or not secret_ok(parsed[0]):
            with self.lock:
                self.stats["auth_fail_total"] += 1
            self.log_throttled("bad-secret", "来自 %s 的口令不匹配，断开" % (addr,))
            if self.note_auth_fail(ip):
                log("⚠️ %s 认证失败次数过多，冷却 %d 秒" % (ip, int(AUTH_COOLDOWN)))
            close_quiet(conn)
            return

        secret, vin, app_version = parsed
        with self.lock:
            self.stats["auth_ok_total"] += 1

        slot = self.register_device(conn, addr, vin, app_version)
        if slot is None:
            close_quiet(conn)
            return
        try:
            conn.sendall(b"DBPLAY-OK\n")
        except Exception:
            self.remove_slot(slot, "ACK 发送失败")
            close_quiet(conn)
            return

        mode = "历史兼容口令" if secret in LEGACY_SECRETS else (
            "弱校验" if WEAK_MODE else "白名单"
        )
        if vin:
            log("车机在线 %s VIN=%s app=%s -> adb 127.0.0.1:%d（%s）"
                % (addr, vin, slot.app_version or "-", slot.port, mode))
        else:
            log("车机在线 %s（老协议 / 无 VIN -> default adb 127.0.0.1:%d，%s）"
                % (addr, slot.port, mode))
        self.write_status()

    def online_count_locked(self):
        return len(self.slots)

    def register_device(self, conn, addr, vin, app_version):
        """登录一个设备槽；last-wins / 上限拒绝都在这里。"""
        key = vin if vin else DEFAULT_KEY
        old = None
        port = None
        with self.lock:
            old = self.slots.get(key)
            if old is None and self.online_count_locked() >= MAX_ONLINE_DEVICES:
                self.stats["rejected_cap_total"] += 1
                reason = "同时在线上限 %d 台，拒绝 %s" % (
                    MAX_ONLINE_DEVICES,
                    ("VIN=" + vin) if vin else "default",
                )
            else:
                reason = None
                if old is not None:
                    port = old.port
                elif key == DEFAULT_KEY:
                    port = self.default_adb_port
                else:
                    port = self.alloc_vin_port_locked(key)
                if port is not None:
                    slot = DeviceSlot(
                        key=key,
                        vin=vin,
                        port=port,
                        conn=conn,
                        addr=addr,
                        app_version=app_version,
                    )
                    self.slots[key] = slot
        if reason is not None:
            log("⚠️ " + reason)
            return None
        if port is None:
            log("⚠️ 无法为 %s 分配 adb 端口，拒绝" % (key,))
            return None
        if old is not None:
            close_quiet(old.conn)
            log("同 %s 重新上线：last-wins，踢掉旧连接 %s" % (key, old.addr))
        threading.Thread(
            target=self.monitor_device,
            args=(slot,),
            name="device-monitor-%s" % key,
            daemon=True,
        ).start()
        return slot

    def alloc_vin_port_locked(self, vin):
        """在 15600..15799 内线性探测并绑定 adb 监听器。"""
        start = vin_port_start(vin)
        for i in range(VIN_PORT_SPAN):
            port = VIN_PORT_BASE + ((start - VIN_PORT_BASE + i) % VIN_PORT_SPAN)
            if port in self.port_owners:
                continue
            try:
                listener = AdbListener(self, port, vin)
            except OSError as e:
                log("VIN 槽端口 %d 绑定失败（%s），继续探测" % (port, e))
                continue
            self.port_owners[port] = vin
            self.adb_listeners[port] = listener
            listener.start()
            return port
        return None

    def monitor_device(self, slot):
        """
        无 adb 客户端时也要发现车机掉线，及时释放 VIN 端口。

        只 MSG_PEEK，不消费数据；桥接进行中时桥接线程仍是唯一读取方。
        """
        while not self.stop_event.is_set():
            with self.lock:
                if self.slots.get(slot.key) is not slot:
                    return
            try:
                ready, _, _ = select.select([slot.conn], [], [], 2.0)
            except Exception:
                break
            if not ready:
                continue
            try:
                data = slot.conn.recv(1, socket.MSG_PEEK)
            except Exception:
                data = b""
            if not data:
                self.remove_slot(slot, "车机连接关闭")
                return
            slot.last_seen = time.time()
            # 桥接线程会消费同一批数据；这里只等它推进，避免空转。
            time.sleep(0.2)

    def remove_slot(self, slot, reason):
        listener = None
        with self.lock:
            if self.slots.get(slot.key) is not slot:
                return
            del self.slots[slot.key]
            if slot.key != DEFAULT_KEY and self.port_owners.get(slot.port) == slot.key:
                self.port_owners.pop(slot.port, None)
                listener = self.adb_listeners.pop(slot.port, None)
        close_quiet(slot.conn)
        if listener is not None:
            listener.close()
        log("车机下线 %s（%s）" % (slot.key, reason))
        self.write_status()

    # ----------------------------------------------------------- adb side

    def on_adb_client(self, key, port, conn, addr):
        with self.lock:
            slot = self.slots.get(key)
            if slot is None or slot.port != port:
                self.stats["rejected_offline_total"] += 1
                slot = None
            elif slot.bridge_busy:
                self.stats["rejected_busy_total"] += 1
                busy = True
            else:
                busy = False
                slot.bridge_busy = True
                self.stats["adb_clients"] += 1
        if slot is None:
            self.log_throttled(
                "offline-%d" % port,
                "adb 客户端连入 %d 但槽 %s 不在线，拒绝 %s" % (port, key, addr),
            )
            close_quiet(conn)
            return
        if busy:
            self.log_throttled(
                "busy-%d" % port,
                "槽 %s 已有客户端在桥接中，暂拒 %s" % (key, addr),
            )
            close_quiet(conn)
            return
        log("adb 客户端 %s 接入 %d（槽 %s），开始桥接" % (addr, port, key))
        self.write_status()
        self.bridge(conn, slot)

    def bridge(self, adb_conn, slot):
        state = {"done": 0, "from_adb": 0, "from_dev": 0}
        done_lock = threading.Lock()

        def on_done():
            with done_lock:
                state["done"] += 1
                cur = state["done"]
            if cur == 1:
                # 任一方向结束就关两端，避免另一半永久阻塞。
                close_quiet(adb_conn)
                close_quiet(slot.conn)
            else:
                self.finish_bridge(adb_conn, slot, state)

        threading.Thread(
            target=self.pump_half,
            args=(adb_conn, slot.conn, "adb>dev", state, "from_adb", slot, on_done),
            daemon=True,
        ).start()
        threading.Thread(
            target=self.pump_half,
            args=(slot.conn, adb_conn, "dev>adb", state, "from_dev", slot, on_done),
            daemon=True,
        ).start()

    def pump_half(self, src, dst, tag, state, counter, slot, on_done):
        total = 0
        try:
            while True:
                data = src.recv(65536)
                if not data:
                    break
                total += len(data)
                if counter == "from_dev":
                    slot.last_seen = time.time()
                dst.sendall(data)
        except Exception as e:
            self.log_throttled("pump-err-" + tag, "转发 %s 异常：%s" % (tag, e))
        finally:
            try:
                dst.shutdown(socket.SHUT_WR)
            except Exception:
                pass
            log("转发 %s 结束，%d 字节" % (tag, total))
            with self.lock:
                state[counter] += total
            on_done()

    def finish_bridge(self, adb_conn, slot, state):
        close_quiet(adb_conn)
        close_quiet(slot.conn)
        with self.lock:
            self.stats["bytes_adb_to_device"] += state["from_adb"]
            self.stats["bytes_device_to_adb"] += state["from_dev"]
            self.stats["sessions_total"] += 1
            self.stats["adb_clients"] = max(0, self.stats["adb_clients"] - 1)
            current = self.slots.get(slot.key) is slot
            if current:
                slot.bridge_busy = False
        log("会话 %s 结束（adb>dev %d 字节 / dev>adb %d 字节）"
            % (slot.key, state["from_adb"], state["from_dev"]))
        if current:
            # 桥接结束意味着这条车机连接已不可再用，释放槽与 VIN 端口。
            self.remove_slot(slot, "桥接结束")
        else:
            self.write_status()

    # ------------------------------------------------------------- status

    def write_status(self):
        now = time.time()
        with self.lock:
            devices = {}
            for key, slot in self.slots.items():
                devices[key] = {
                    "port": slot.port,
                    "online": True,
                    "last_seen": time.strftime(
                        "%Y-%m-%d %H:%M:%S", time.localtime(slot.last_seen)
                    ),
                    "app_version": slot.app_version,
                    "addr": slot.addr,
                }
            default = self.slots.get(DEFAULT_KEY)
            data = {
                "updated": time.strftime("%Y-%m-%d %H:%M:%S", time.localtime(now)),
                "uptime_seconds": int(now - self.started_at),
                # 既有字段：语义固定为 default 槽，老脚本继续可用。
                "device_online": default is not None,
                "device_addr": default.addr if default is not None else None,
                "device_online_seconds": (
                    int(now - default.connected_at) if default is not None else 0
                ),
                "bridge_busy": any(s.bridge_busy for s in self.slots.values()),
                "device_port": self.device_port,
                "adb_port": self.default_adb_port,
                "secret_mode": "weak-check" if WEAK_MODE else "whitelist(%d)" % len(SECRETS),
                "stats": dict(self.stats),
                "devices": devices,
            }
        with self.status_lock:
            try:
                d = os.path.dirname(self.status_file)
                if d:
                    os.makedirs(d, exist_ok=True)
                tmp = self.status_file + ".tmp"
                with open(tmp, "w") as f:
                    json.dump(data, f, ensure_ascii=False, indent=1)
                os.replace(tmp, self.status_file)
            except Exception as e:
                self.log_throttled("status-err", "状态文件写入失败：%s" % e, 60.0)

    def status_loop(self):
        while not self.stop_event.wait(5.0):
            self.write_status()


# ---------------------------------------------------------------- selftest

def _recv_line(sock, timeout=3.0):
    sock.settimeout(timeout)
    buf = b""
    while len(buf) < 128:
        ch = sock.recv(1)
        if not ch:
            break
        if ch == b"\n":
            break
        buf += ch
    return buf


def _wait_until(cond, timeout, what):
    deadline = time.time() + timeout
    while time.time() < deadline:
        if cond():
            return
        time.sleep(0.05)
    if not cond():
        raise AssertionError("等待超时：%s" % what)


def _connect(host, port, frame):
    sock = socket.create_connection((host, port), timeout=3)
    sock.sendall(frame)
    ack = _recv_line(sock)
    if ack != b"DBPLAY-OK":
        close_quiet(sock)
        raise AssertionError("认证失败，ack=%r" % ack)
    return sock


def _closed(sock):
    try:
        return sock.recv(1) == b""
    except Exception:
        return True


def run_selftest():
    tmpdir = tempfile.mkdtemp(prefix="dbplay-relay-v7-")
    status_file = os.path.join(tmpdir, "status.json")
    svc = Service(device_port=0, default_adb_port=DEFAULT_ADB_PORT, status_file=status_file)
    clients = []
    secret = "selftest-secret-1234"
    vin_a = "L6T7824Z2PZ398296"
    vin_b = "L6T7824Z2PZ398297"
    try:
        svc.start()
        host = "127.0.0.1"
        port = svc.device_port
        new_frame = lambda vin, ver: (
            "DBPLAY-TUNNEL %s vin=%s app=%s\n" % (secret, vin, ver)
        ).encode()
        old_frame = ("DBPLAY-TUNNEL %s\n" % secret).encode()

        a = _connect(host, port, new_frame(vin_a, "1.1.15"))
        clients.append(a)
        b = _connect(host, port, new_frame(vin_b, "1.1.15"))
        clients.append(b)
        c = _connect(host, port, old_frame)  # 老帧必须照旧接受
        clients.append(c)

        svc.write_status()
        _wait_until(
            lambda: len(_read_status(status_file).get("devices", {})) == 3,
            3.0,
            "status.json devices=3",
        )
        status = _read_status(status_file)
        devices = status.get("devices", {})
        assert len(devices) == 3, "devices 应为 3 条，实际=%d" % len(devices)
        assert DEFAULT_KEY in devices, "devices 缺少 default 槽"
        assert vin_a in devices and vin_b in devices, "devices 缺少 VIN 槽"

        pa = devices[vin_a]["port"]
        pb = devices[vin_b]["port"]
        pc = devices[DEFAULT_KEY]["port"]
        assert VIN_PORT_BASE <= pa <= VIN_PORT_LAST, "A 端口越界：%d" % pa
        assert VIN_PORT_BASE <= pb <= VIN_PORT_LAST, "B 端口越界：%d" % pb
        assert pa != pb, "A/B 分到同一端口：%d" % pa
        assert pc == DEFAULT_ADB_PORT, "老协议 C 未落在 default %d，实际=%d" % (
            DEFAULT_ADB_PORT, pc
        )
        assert devices[vin_a]["online"] is True, "A 应在线"
        assert devices[vin_b]["online"] is True, "B 应在线"
        assert devices[DEFAULT_KEY]["online"] is True, "default 应在线"
        assert devices[vin_a]["app_version"] == "1.1.15", "A app_version 未记录"
        assert devices[DEFAULT_KEY]["app_version"] == "", "default 不该有 app_version"

        # last-wins：同 VIN 再上线，旧连接必须被踢，端口不变，设备数不增。
        a2 = _connect(host, port, new_frame(vin_a, "1.1.16"))
        clients.append(a2)
        _wait_until(lambda: _closed(a), 3.0, "同 VIN 旧连接被踢下线")
        svc.write_status()
        status = _read_status(status_file)
        devices = status.get("devices", {})
        assert len(devices) == 3, "last-wins 后 devices 应仍为 3，实际=%d" % len(devices)
        assert devices[vin_a]["port"] == pa, "last-wins 不应改变 VIN 端口"
        assert devices[vin_a]["app_version"] == "1.1.16", "last-wins 应更新 app_version"

        # 同时在线上限 20：当前 3 台，再上 17 台到 20，第 21 台必须被拒。
        fillers = []
        for i in range(17):
            vin = "L6T7824Z2PZ%06d" % (500000 + i)
            filler = _connect(host, port, new_frame(vin, "1.1.15"))
            fillers.append(filler)
            clients.append(filler)
        svc.write_status()
        _wait_until(
            lambda: len(_read_status(status_file).get("devices", {})) == MAX_ONLINE_DEVICES,
            3.0,
            "达到同时在线上限 %d" % MAX_ONLINE_DEVICES,
        )
        extra = socket.create_connection((host, port), timeout=3)
        extra.sendall(new_frame("L6T7824Z2PZ599999", "1.1.15"))
        try:
            ack = _recv_line(extra)
        except Exception:
            ack = b""
        close_quiet(extra)
        assert ack != b"DBPLAY-OK", "第 21 台不应被接纳"
        svc.write_status()
        status = _read_status(status_file)
        assert status["stats"]["rejected_cap_total"] >= 1, "上限拒绝未计数"

        print("PASS: devices=3")
        return 0
    except Exception as e:
        print("FAIL: %s" % e)
        return 1
    finally:
        for client in clients:
            close_quiet(client)
        svc.stop()
        try:
            for name in os.listdir(tmpdir):
                os.remove(os.path.join(tmpdir, name))
            os.rmdir(tmpdir)
        except Exception:
            pass


def _read_status(path):
    with open(path) as f:
        return json.load(f)


def main():
    parser = argparse.ArgumentParser(description="DBPlay 调试反连隧道中继 v7")
    parser.add_argument("--listen", type=int, default=7000, help="车机反连监听端口")
    parser.add_argument(
        "--adb-port", type=int, default=DEFAULT_ADB_PORT,
        help="default 槽的本地 adb 端口（默认 15555）",
    )
    parser.add_argument(
        "--status-file", default="/run/dbplay-tunnel/status.json",
        help="状态文件路径",
    )
    parser.add_argument("--selftest", action="store_true", help="本机自检")
    args = parser.parse_args()

    if args.selftest:
        raise SystemExit(run_selftest())

    svc = Service(
        device_port=args.listen,
        default_adb_port=args.adb_port,
        status_file=args.status_file,
    )
    svc.start()
    try:
        threading.Event().wait()
    except KeyboardInterrupt:
        svc.stop()


if __name__ == "__main__":
    main()
