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

    print("③ 装上线圈：两面都接轴（前后都传），应力 512、按 0.75×|speed| 发电")
    fresh_generator(True)
    time.sleep(3)
    speed_on = rcon.num("data get block %s Speed" % GEN)
    shaft_speed_on = rcon.num("data get block %s Speed" % SHAFT)
    stress_on = rcon.num("data get block %s Network.AddedStress" % GEN)
    energy1 = rcon.num("data get block %s GeneratorEnergy" % GEN)
    check("有线圈：发电机被带动", abs(speed_on) > 0, "speed=%s" % speed_on)
    check("有线圈：前面（另一面）也能传", abs(shaft_speed_on) > 0, "speed=%s" % shaft_speed_on)
    check("装上后应力=512", abs(stress_on - 512.0) < 0.01, "AddedStress=%s" % stress_on)
    check("缓冲在涨（发电）", energy1 > 0, "GeneratorEnergy=%s（约 60 tick）" % energy1)

    time.sleep(3)
    energy2 = rcon.num("data get block %s GeneratorEnergy" % GEN)
    rate = (energy2 - energy1) / 60.0
    expect = 0.75 * abs(speed_on)
    check("发电速率 = 0.75×|speed|", abs(rate - expect) < 1.5,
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

    print("⑥ 闭环：电动发动机 + 2 台装了线圈的发电机，看电池总量是不是在**减少**（电表不能倒转）")
    rcon.cmd("fill 2 99 1 8 101 7 air replace")
    engine = "4 100 5"
    gen1, gen2 = "4 100 4", "4 100 3"
    b_eng, b1, b2 = "5 100 5", "5 100 4", "5 100 3"
    for gen in (gen2, gen1):
        # 线圈状态写在方块状态里；先 air 再放，保证是新方块实体
        rcon.cmd("setblock %s deepspacedeployer:generator[facing=north,coil=true] replace" % gen, quiet=True)
    rcon.cmd("setblock %s deepspacedeployer:electric_engine[facing=south] replace" % engine)
    for battery in (b_eng, b1, b2):
        rcon.cmd("setblock %s deepspacedeployer:basic_battery[facing=north,output=false] replace" % battery, quiet=True)
    rcon.cmd("data merge block %s {BatteryEnergy:1000000}" % b_eng)
    time.sleep(2)
    eng_speed = rcon.num("data get block %s Speed" % engine)
    gen_speed = rcon.num("data get block %s Speed" % gen1)
    check("发动机在转、发电机被带动", abs(eng_speed) > 0 and abs(gen_speed) > 0,
          "engine=%s gen=%s" % (eng_speed, gen_speed))
    before = [rcon.num("data get block %s BatteryEnergy" % b) for b in (b_eng, b1, b2)]
    time.sleep(4)
    after = [rcon.num("data get block %s BatteryEnergy" % b) for b in (b_eng, b1, b2)]
    d_eng, d1, d2 = after[0] - before[0], after[1] - before[1], after[2] - before[2]
    produced = d1 + d2
    consumed = -d_eng
    print("    发动机消耗 %.1f FE，发电机回收 %.1f FE（两台 %.1f + %.1f）" % (consumed, produced, d1, d2))
    check("发动机确实在耗电", consumed > 0, "消耗 %.0f FE" % consumed)
    check("发电机确实在回收", produced > 0, "回收 %.0f FE" % produced)
    check("开环反馈后**总量减少**（电表不倒转）", produced < consumed,
          "回收/消耗 = %.0f%%，净变化 %.0f FE" % (100.0 * produced / max(consumed, 1), produced - consumed))
    ratio = produced / consumed if consumed else 0.0
    check("闭环保留率≈ 60%（上限 75%）", 0.45 <= ratio <= 0.75, "实测 %.0f%%" % (100.0 * ratio))

    print("⑦ 铜线圈方块：能摆在地上、镐子挖掉能掉回自己")
    rcon.cmd("setblock %s air replace" % COIL, quiet=True)
    rcon.cmd("setblock %s deepspacedeployer:copper_coil[facing=north] replace" % COIL)
    block_data = rcon.cmd("data get block %s" % COIL)
    check("铜线圈方块放得下（方块实体在）", "following block data" in block_data, block_data.strip())
    rcon.cmd("kill @e[type=item]", quiet=True)
    rcon.cmd("loot spawn %s mine %s minecraft:diamond_pickaxe" % (GEN, COIL))
    time.sleep(1)
    item = rcon.cmd("data get entity @e[type=item,limit=1] Item")
    check("掉落表按镐子掉回铜线圈", "copper_coil" in item, item.strip())

    print("⑧ 断电自维持：闭环只给 2000 FE，必须自己耗死（老板报的「还剩一点电就永动」）")
    rcon.cmd("fill 2 99 1 8 101 7 air replace")
    engine = "4 100 5"
    gen1, gen2 = "4 100 4", "4 100 3"
    b_eng = "5 100 5"
    for gen in (gen2, gen1):
        rcon.cmd("setblock %s deepspacedeployer:generator[facing=north,coil=true] replace" % gen, quiet=True)
    rcon.cmd("setblock %s deepspacedeployer:electric_engine[facing=south] replace" % engine)
    rcon.cmd("setblock %s deepspacedeployer:basic_battery[facing=north,output=false] replace" % b_eng)
    rcon.cmd("data merge block %s {BatteryEnergy:2000}" % b_eng)
    time.sleep(1)

    def loop_total():
        # 电池 + 发动机缓冲 + 两台发电机缓冲（四处读不是原子的，所以断言留一点容差）
        return (rcon.num("data get block %s BatteryEnergy" % b_eng)
                + rcon.num("data get block %s EngineEnergy" % engine)
                + rcon.num("data get block %s GeneratorEnergy" % gen1)
                + rcon.num("data get block %s GeneratorEnergy" % gen2))

    samples = [loop_total()]
    for _ in range(5):
        time.sleep(3)
        samples.append(loop_total())
    print("    闭环总电量采样（每 3 秒）：%s" % [int(s) for s in samples])
    grows = [i for i in range(len(samples) - 1) if samples[i + 1] > samples[i] + 100]
    check("总电量没有增长（没有永动）", not grows,
          "采样=%s" % [int(s) for s in samples])
    check("总电量确实下降过", samples[-1] < samples[0],
          "%.0f -> %.0f" % (samples[0], samples[-1]))
    battery_left = rcon.num("data get block %s BatteryEnergy" % b_eng)
    check("给的那点电被烧干（电池见底）", battery_left < 1, "BatteryEnergy=%s" % battery_left)
    engine_running = rcon.num("data get block %s EngineRunning" % engine)
    check("最后发动机已经停转", engine_running < 0.5, "EngineRunning=%s" % engine_running)
    print("    （残余 %.0f FE 留在两台发电机自己的缓冲里：轴面不对外给电，"
          "发动机抽不到也算不出来 —— 属正常，接电池就能取走）" % samples[-1])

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
