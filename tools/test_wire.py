# -*- coding: utf-8 -*-
"""接点/电线的端到端测试（RCON）。

    python tools/test_wire.py

接点<b>不是方块</b>（它挂在宿主方块身上、不占格子），所以既没有方块实体也不能用 setblock 摆，
测试改用模组自带的调试命令 `/dshattach`（add / link / list / remove），然后量两块电池之间的电。

前提：run/server.properties 里 enable-rcon=true（密码 dshtest），开发服已在跑。
"""
import socket
import struct
import sys
import time

HOST = "127.0.0.1"
PORT = 25575
PASSWORD = "dshtest"

# 两块电池南北排开；接点分别贴在 A 的北面、B 的南面
BAT_A = "4 100 4"
FACE_A = "north"
BAT_B = "4 100 1"
FACE_B = "south"


class Rcon:
    def __init__(self, host=HOST, port=PORT, password=PASSWORD, timeout=20):
        self.sock = socket.create_connection((host, port), timeout)
        self.next_id = 1
        self._send(3, password)
        rid, _typ, _body = self._recv()
        if rid == -1:
            raise RuntimeError("RCON 认证失败")

    def _send(self, typ, body):
        req_id = self.next_id
        self.next_id += 1
        payload = struct.pack("<ii", req_id, typ) + body.encode("utf-8") + b"\x00\x00"
        self.sock.sendall(struct.pack("<i", len(payload)) + payload)

    def _recv(self):
        raw = self.sock.recv(4)
        if len(raw) < 4:
            return None, None, ""
        (length,) = struct.unpack("<i", raw)
        data = b""
        while len(data) < length:
            chunk = self.sock.recv(length - len(data))
            if not chunk:
                break
            data += chunk
        rid, typ = struct.unpack("<ii", data[:8])
        return rid, typ, data[8:-2].decode("utf-8", "replace")

    def cmd(self, command, quiet=False):
        self._send(2, command)
        rid, typ, body = self._recv()
        if not quiet:
            print("  > %-72s -> %s" % (command, body.strip() or "(无输出)"))
        return body

    def num(self, command):
        text = self.cmd(command, quiet=True)
        if not text or "following block data" not in text:
            return 0.0
        tail = text.rsplit(":", 1)[-1].strip()
        for suffix in ("b", "s", "f", "d", "L"):
            if tail.endswith(suffix):
                tail = tail[:-1]
        try:
            return float(tail)
        except ValueError:
            return 0.0

    def close(self):
        self.sock.close()


def main():
    rcon = Rcon()
    checks = []

    def check(name, ok, detail=""):
        checks.append((name, ok, detail))
        print("    [%s] %s %s" % ("PASS" if ok else "FAIL", name, detail))

    print("① 清场 + 强制加载区块")
    rcon.cmd("forceload add 0 0")
    rcon.cmd("dshattach clear")
    rcon.cmd("fill 2 99 0 6 101 6 air replace")
    rcon.cmd("fill 0 0 0 15 255 15 air replace", quiet=True)
    time.sleep(1)

    print("② 摆两块电池（方块照旧能摆，接点不会占用任何格子）")
    rcon.cmd("setblock %s deepspacedeployer:basic_battery[facing=north,output=false] replace" % BAT_A)
    rcon.cmd("setblock %s deepspacedeployer:basic_battery[facing=north,output=false] replace" % BAT_B)
    rcon.cmd("data merge block %s {BatteryEnergy:100000}" % BAT_A)
    rcon.cmd("data merge block %s {BatteryEnergy:0}" % BAT_B)
    time.sleep(1)
    check("电池 A 还在（接点没把它挤掉）",
          "basic_battery" in rcon.cmd("data get block %s" % BAT_A, quiet=True), "")

    print("③ 用调试命令贴两个接点（贴的是电池自己的面，不占旁边格子）")
    rcon.cmd("dshattach add %s %s" % (BAT_A, FACE_A))
    rcon.cmd("dshattach add %s %s" % (BAT_B, FACE_B))
    time.sleep(1)
    listed = rcon.cmd("dshattach list")
    check("两个接点都在", listed.count("wire_connector") == 2, listed.strip()[:120])

    a0 = rcon.num("data get block %s BatteryEnergy" % BAT_A)
    b0 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    time.sleep(2)
    a1 = rcon.num("data get block %s BatteryEnergy" % BAT_A)
    b1 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    print("    没连线时：A %+.0f，B %+.0f" % (a1 - a0, b1 - b0))
    check("没连线不搬电", abs(b1 - b0) < 1, "B %+.0f" % (b1 - b0))

    print("④ 连一条细电线（8 格 / 2000 FE/t / 1 像素）")
    rcon.cmd("dshattach link %s %s %s %s thin" % (BAT_A, FACE_A, BAT_B, FACE_B))
    time.sleep(1)
    listed = rcon.cmd("dshattach list")
    check("连线记录在两端", listed.count("->") == 2, listed.strip()[:160])

    a2 = rcon.num("data get block %s BatteryEnergy" % BAT_A)
    b2 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    time.sleep(2)
    a3 = rcon.num("data get block %s BatteryEnergy" % BAT_A)
    b3 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    moved = b3 - b2
    print("    连线后 2 秒：A %+.0f，B %+.0f（细线 2000 FE/t，2 秒理论上限 80000）" % (a3 - a2, moved))
    check("电从 A 搬到了 B", moved > 1000, "B %+.0f" % moved)
    check("A 少掉的量 = B 多出来的量", abs((a2 - a3) - moved) <= 2, "A %+.0f / B %+.0f" % (a3 - a2, moved))
    check("单条不超过 2000 FE/t", moved <= 2000 * 2 * 20 + 200, "2 秒 %.0f FE" % moved)

    print("⑤ 拆掉接点 A：对端的线也要清干净，并且不再搬电")
    rcon.cmd("dshattach remove %s %s" % (BAT_A, FACE_A))
    time.sleep(1)
    listed = rcon.cmd("dshattach list")
    check("A 的接点没了", listed.count("wire_connector") == 1, listed.strip()[:120])
    check("B 那边也断线了", "->" not in listed, listed.strip()[:120])
    b4 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    time.sleep(2)
    b5 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    check("拆了之后不再搬电", abs(b5 - b4) < 1, "B %+.0f" % (b5 - b4))

    print("⑥ 方块本身没被占：电池还在原来的位置，且世界上没有多出任何方块")
    check("电池 A 仍是电池",
          "basic_battery" in rcon.cmd("data get block %s" % BAT_A, quiet=True), "")
    # 用 execute if block 判空气：data get block 只能查带方块实体的方块
    air_resp = rcon.cmd("execute if block 4 100 3 minecraft:air", quiet=True)
    check("A 北面那格仍是空气（接点没占格子）",
          ("失败" not in air_resp) and ("failed" not in air_resp.lower()), air_resp.strip()[:80])

    rcon.cmd("dshattach clear", quiet=True)
    rcon.cmd("forceload remove 0 0", quiet=True)
    rcon.close()
    print()
    failed = [c for c in checks if not c[1]]
    print("================ %d/%d 通过 ================" % (len(checks) - len(failed), len(checks)))
    for name, ok, detail in failed:
        print("  FAIL:", name, detail)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
