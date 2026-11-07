# -*- coding: utf-8 -*-
"""电线/接点的端到端测试（RCON）。

    python tools/test_wire.py

做法：不依赖玩家右键——直接把连线写进接点的 NBT（`Links:[{pos:<BlockPos.asLong>,kind:"thin"}]`），
然后看两块电池之间的电有没有被搬过去。这样能测到"连线 → 搬电 → 拆接点清线"整条链路；
唯一测不到的是右键点两下的交互本身（那部分只能进游戏点）。

前提：run/server.properties 里 enable-rcon=true（密码 dshtest），开发服已在跑。
"""
import socket
import struct
import sys
import time

HOST = "127.0.0.1"
PORT = 25575
PASSWORD = "dshtest"

# 两块电池南北排开，中间各自贴一个接点（接点贴的是电池朝向接点的那一面）
BAT_A = "4 100 4"
CON_A = "4 100 3"      # 贴在 BAT_A 的北面 → FACING=south（指向 BAT_A）
BAT_B = "4 100 1"
CON_B = "4 100 2"      # 贴在 BAT_B 的南面 → FACING=north（指向 BAT_B）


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
            print("  > %-66s -> %s" % (command, body.strip() or "(无输出)"))
        return body

    def num(self, command):
        return number_of(self.cmd(command))

    def close(self):
        self.sock.close()


def number_of(text):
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


def pos_of(text):
    """'4 100 3' -> (4,100,3)"""
    x, y, z = (int(v) for v in text.split())
    return x, y, z


def as_long(pos):
    """复刻 BlockPos.asLong：x/z 各 26 位、y 12 位。"""
    x, y, z = pos
    return ((x & 0x3FFFFFF) << 38) | ((z & 0x3FFFFFF) << 12) | (y & 0xFFF)


def main():
    rcon = Rcon()
    checks = []

    def check(name, ok, detail=""):
        checks.append((name, ok, detail))
        print("    [%s] %s %s" % ("PASS" if ok else "FAIL", name, detail))

    print("① 清场 + 强制加载区块")
    rcon.cmd("forceload add 0 0")
    rcon.cmd("fill 2 99 0 6 101 6 air replace")
    time.sleep(1)

    print("② 摆两块电池 + 两个接点（接点贴在电池朝向它的那一面）")
    rcon.cmd("setblock %s deepspacedeployer:basic_battery[facing=north,output=false] replace" % BAT_A)
    rcon.cmd("setblock %s deepspacedeployer:wire_connector[facing=south] replace" % CON_A)
    rcon.cmd("setblock %s deepspacedeployer:basic_battery[facing=north,output=false] replace" % BAT_B)
    rcon.cmd("setblock %s deepspacedeployer:wire_connector[facing=north] replace" % CON_B)
    rcon.cmd("data merge block %s {BatteryEnergy:100000}" % BAT_A)
    rcon.cmd("data merge block %s {BatteryEnergy:0}" % BAT_B)
    time.sleep(1)
    shape = rcon.cmd("data get block %s" % CON_A)
    check("接点摆得下（有方块实体）", "wire_connector" in shape, shape.strip())

    a0 = rcon.num("data get block %s BatteryEnergy" % BAT_A)
    b0 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    time.sleep(2)
    a1 = rcon.num("data get block %s BatteryEnergy" % BAT_A)
    b1 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    print("    没连线时：A %+.0f，B %+.0f" % (a1 - a0, b1 - b0))
    check("没连线不搬电", abs(b1 - b0) < 1, "B %+.0f" % (b1 - b0))

    print("③ 把连线写进接点 NBT（等于玩家拿细电线点了两下）")
    long_a = as_long(pos_of(CON_A))
    long_b = as_long(pos_of(CON_B))
    rcon.cmd("data merge block %s {Links:[{pos:%dL,kind:\"thin\"}]}" % (CON_A, long_b))
    rcon.cmd("data merge block %s {Links:[{pos:%dL,kind:\"thin\"}]}" % (CON_B, long_a))
    time.sleep(1)
    links_a = rcon.cmd("data get block %s Links" % CON_A)
    check("连线写进去了", "pos" in links_a, links_a.strip()[:90])

    a2 = rcon.num("data get block %s BatteryEnergy" % BAT_A)
    b2 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    time.sleep(2)
    a3 = rcon.num("data get block %s BatteryEnergy" % BAT_A)
    b3 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    moved = b3 - b2
    print("    连线后：A %+.0f，B %+.0f（细线 2000 FE/t，2 秒最多 80000）" % (a3 - a2, moved))
    check("电从 A 搬到了 B", moved > 1000, "B %+.0f" % moved)
    check("A 少掉的量和 B 多出来的量对得上", abs((a2 - a3) - moved) <= 2,
          "A %+.0f / B %+.0f" % (a3 - a2, moved))
    check("单条不超过 2000 FE/t", moved <= 2000 * 2 * 20 + 200,
          "2 秒搬了 %.0f FE" % moved)

    print("④ 拆掉接点 A：两端的线都要清干净")
    rcon.cmd("setblock %s air replace" % CON_A)
    time.sleep(1)
    links_b = rcon.cmd("data get block %s Links" % CON_B)
    check("对端的线也被清掉", "pos" not in links_b, links_b.strip()[:90])
    b4 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    time.sleep(2)
    b5 = rcon.num("data get block %s BatteryEnergy" % BAT_B)
    check("拆了之后不再搬电", abs(b5 - b4) < 1, "B %+.0f" % (b5 - b4))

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
