# -*- coding: utf-8 -*-
"""用 RCON 在开发服里端到端验发电机：前后接轴 / 发电 / 侧面推电 / 没线圈不接应力。

    python tools/_rcon_generator_test.py

前提：
  1. run/server.properties 里 enable-rcon=true；
  2. 开发服已经在跑，并且试验台所在区块**真的在 tick**（本脚本会 setworldspawn + forceload）。

⚠️ 踩过的坑：`data merge block` 会把动能信息清空（speed=0、network=null），而 Create 不会自己
重新接上 —— 所以每次"装/拆线圈"都要 **先 setblock 一台新的发电机、在同一次批处理里立刻 merge**，
让线圈状态在它第一个 tick（attachKinetics）之前就位。中途 merge 会让转速永久变 0（看着像"不发电"）。
"""
import socket
import struct
import sys
import time

HOST = "127.0.0.1"
PORT = 25575
PASSWORD = "dshtest"

GEN = "4 100 4"
MOTOR = "4 100 5"
SHAFT = "4 100 3"
BATTERY = "5 100 4"
COIL = "6 100 4"

BATTERY_STATE = "deepspacedeployer:basic_battery[facing=north,output=false]"


class Rcon:
    def __init__(self, host=HOST, port=PORT, password=PASSWORD, timeout=20):
        self.sock = socket.create_connection((host, port), timeout)
        self.next_id = 1
        self._send(3, password)
        rid, typ, body = self._recv()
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
            print("  > %-68s -> %s" % (command, body.strip() or "(无输出)"))
        return body

    def num(self, command):
        return number_of(self.cmd(command))

    def close(self):
        self.sock.close()


def number_of(text):
    """从 '... has the following block data: -16.0f' 里抠出数字"""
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


def main():
    rcon = Rcon()
    checks = []

    def check(name, ok, detail=""):
        checks.append((name, ok, detail))
        print("    [%s] %s %s" % ("PASS" if ok else "FAIL", name, detail))

    def fresh_generator(coil):
        """重新放一台发电机，线圈状态直接写在方块状态里（`coil=`）。

        ⚠️ 别再用 `data merge` 改 NBT 了：线圈状态现在是**方块状态**
        （`deepspacedeployer:generator[coil=true]`），而且 `data merge` 会清空动能信息、
        Create 不会自己重接 —— 以前那样写会出现"转速看着 -16 实际 0"的假象。
        （`setblock` 对"已经是这个方块"的位置会回 "Could not set the block"，所以先 air。）
        """
        rcon.cmd("setblock %s air replace" % GEN, quiet=True)
        rcon.cmd("setblock %s %s replace" % (GEN, gen_state(coil)), quiet=True)
        rcon.cmd("setblock %s air replace" % MOTOR, quiet=True)
        rcon.cmd("setblock %s create:creative_motor[facing=north] replace" % MOTOR, quiet=True)

    def gen_state(coil):
        return "deepspacedeployer:generator[facing=north,coil=%s]" % ("true" if coil else "false")

    print("① 准备：出生点挪到试验台 + 强加载区块（不 tick 的话什么都不动）")
    rcon.cmd("setworldspawn " + GEN)
    rcon.cmd("forceload add 0 0")
    rcon.cmd("fill 2 99 1 7 101 7 air replace")          # 清掉上一轮试验留下的方块
    rcon.cmd("setblock %s %s replace" % (MOTOR, "create:creative_motor[facing=north]"))
    rcon.cmd("setblock %s %s replace" % (SHAFT, "create:shaft[axis=z]"))
    rcon.cmd("execute if loaded %s run time query gametime" % GEN)
    time.sleep(2)

    print("② 没装铜线圈：中间没有传动杆 → 前后都不接轴，轴线断开（老板 2026-11-07）")
    fresh_generator(False)
    time.sleep(2)
    gen_speed_off = rcon.num("data get block %s Speed" % GEN)
    shaft_speed_off = rcon.num("data get block %s Speed" % SHAFT)
    check("没线圈：发电机自己不转", abs(gen_speed_off) < 0.01, "speed=%s" % gen_speed_off)
    check("没线圈：前面那根轴也不转（轴线在它这里断开）", abs(shaft_speed_off) < 0.01,
          "speed=%s" % shaft_speed_off)
    stress_off = rcon.num("data get block %s Network.AddedStress" % GEN)
    check("没线圈：不接应力", abs(stress_off) < 0.01, "AddedStress=%s" % stress_off)

    print("③ 装上线圈：两面都接轴（前后都传），应力 1024、按 1.5×|speed| 发电")
    fresh_generator(True)
    time.sleep(3)
    speed_on = rcon.num("data get block %s Speed" % GEN)
    shaft_speed_on = rcon.num("data get block %s Speed" % SHAFT)
    stress_on = rcon.num("data get block %s Network.AddedStress" % GEN)
    energy1 = rcon.num("data get block %s GeneratorEnergy" % GEN)
    check("有线圈：发电机被带动", abs(speed_on) > 0, "speed=%s" % speed_on)
    check("有线圈：前面（另一面）也能传", abs(shaft_speed_on) > 0, "speed=%s" % shaft_speed_on)
    check("装上后应力=1024", abs(stress_on - 1024.0) < 0.01, "AddedStress=%s" % stress_on)
    check("缓冲在涨（发电）", energy1 > 0, "GeneratorEnergy=%s（约 60 tick）" % energy1)

    time.sleep(3)
    energy2 = rcon.num("data get block %s GeneratorEnergy" % GEN)
    rate = (energy2 - energy1) / 60.0
    expect = 1.5 * abs(speed_on)
    check("发电速率 = 1.5×|speed|", abs(rate - expect) < 1.5,
          "实测 %.2f FE/t，期望 %.2f" % (rate, expect))

    print("④ 侧面（东面）推电给蓄电池")
    rcon.cmd("setblock %s %s replace" % (BATTERY, BATTERY_STATE))
    time.sleep(3)
    battery = rcon.num("data get block %s BatteryEnergy" % BATTERY)
    check("东面能给电池充电", battery > 0, "BatteryEnergy=%s" % battery)

    print("⑤ 在转着的机器上拆掉线圈：自己停转、轴线断开、不再发电、应力归 0")
    rcon.cmd("setblock %s air replace" % BATTERY, quiet=True)
    rcon.cmd("setblock %s %s replace" % (GEN, gen_state(False)))     # 等价于"拆线圈"
    time.sleep(2)
    energy3 = rcon.num("data get block %s GeneratorEnergy" % GEN)
    speed_after_removal = rcon.num("data get block %s Speed" % GEN)
    shaft_after_removal = rcon.num("data get block %s Speed" % SHAFT)
    time.sleep(3)
    energy4 = rcon.num("data get block %s GeneratorEnergy" % GEN)
    stress_off2 = rcon.num("data get block %s Network.AddedStress" % GEN)
    check("拆线圈后自己停转", abs(speed_after_removal) < 0.01, "speed=%s" % speed_after_removal)
    check("拆线圈后前面那根轴也停（轴线断开）", abs(shaft_after_removal) < 0.01,
          "speed=%s" % shaft_after_removal)
    check("拆线圈后不再发电", energy4 <= energy3 + 1, "%s -> %s" % (energy3, energy4))
    check("拆线圈后应力=0", abs(stress_off2) < 0.01, "AddedStress=%s" % stress_off2)

    print("⑥ 结构性断路：电动发动机 + 发电机同轴 → 发动机照转（也照烧电），但发电机一度都不发")
    rcon.cmd("fill 2 99 1 8 101 7 air replace")
    engine = "4 100 5"
    gen1 = "4 100 4"
    b_eng, b1 = "5 100 5", "5 100 4"
    rcon.cmd("setblock %s deepspacedeployer:generator[facing=north,coil=true] replace" % gen1, quiet=True)
    rcon.cmd("setblock %s deepspacedeployer:electric_engine[facing=south] replace" % engine)
    for battery in (b_eng, b1):
        rcon.cmd("setblock %s deepspacedeployer:basic_battery[facing=north,output=false] replace" % battery,
                 quiet=True)
    rcon.cmd("data merge block %s {BatteryEnergy:1000000}" % b_eng)
    time.sleep(3)
    battery_before = rcon.num("data get block %s BatteryEnergy" % b_eng)
    gen_out_before = rcon.num("data get block %s BatteryEnergy" % b1)
    gen_buf_before = rcon.num("data get block %s GeneratorEnergy" % gen1)
    time.sleep(3)
    battery_after = rcon.num("data get block %s BatteryEnergy" % b_eng)
    gen_out_after = rcon.num("data get block %s BatteryEnergy" % b1)
    gen_buf_after = rcon.num("data get block %s GeneratorEnergy" % gen1)
    engine_running = rcon.num("data get block %s EngineRunning" % engine)
    print("    电池 %+.0f FE，发电机输出 %+.0f FE，发电机缓冲 %+.0f FE"
          % (battery_after - battery_before, gen_out_after - gen_out_before,
             gen_buf_after - gen_buf_before))
    check("发电机一度都不发（输出面没电）", gen_out_after - gen_out_before <= 0,
          "输出 %+.0f" % (gen_out_after - gen_out_before))
    check("发电机缓冲也没涨", gen_buf_after - gen_buf_before <= 1,
          "缓冲 %+.0f" % (gen_buf_after - gen_buf_before))
    check("发动机照常转（守卫只管发电，不乱停机器）", engine_running > 0.5,
          "EngineRunning=%s" % engine_running)
    check("电确实在消耗（闭环在亏，不是永动）", battery_after < battery_before - 100,
          "%+.0f FE" % (battery_after - battery_before))

    print("⑦ 发动机单独断电：电池烧干后停转，不会自己起来")
    rcon.cmd("data merge block %s {BatteryEnergy:1200}" % b_eng)
    time.sleep(1)
    samples = [rcon.num("data get block %s BatteryEnergy" % b_eng)]
    for _ in range(4):
        time.sleep(3)
        samples.append(rcon.num("data get block %s BatteryEnergy" % b_eng))
    print("    电池采样：%s" % [int(s) for s in samples])
    check("电池一路减少", samples[-1] < samples[0], "%s" % [int(s) for s in samples])
    check("最后见底", samples[-1] < 120, "剩余 %.0f FE" % samples[-1])
    check("发动机最后停转", rcon.num("data get block %s EngineRunning" % engine) < 0.5, "")

    print("⑧ 铜线圈方块：能摆在地上、镐子挖掉能掉回自己")
    rcon.cmd("setblock %s air replace" % COIL, quiet=True)
    rcon.cmd("setblock %s deepspacedeployer:copper_coil[facing=north] replace" % COIL)
    block_data = rcon.cmd("data get block %s" % COIL)
    check("铜线圈方块放得下（方块实体在）", "following block data" in block_data, block_data.strip())
    rcon.cmd("kill @e[type=item]", quiet=True)
    rcon.cmd("loot spawn %s mine %s minecraft:diamond_pickaxe" % (GEN, COIL))
    time.sleep(1)
    item = rcon.cmd("data get entity @e[type=item,limit=1] Item")
    check("掉落表按镐子掉回铜线圈", "copper_coil" in item, item.strip())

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
