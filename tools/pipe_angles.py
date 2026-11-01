#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
小型油仓 —— 连接管道架的 6 个方向模型生成器（自己调角度用）

用法：
    1. 改下面 CONFIG 里的数字
    2. 跑：python tools/pipe_angles.py
    3. 装机：gradlew build  →  python tools/install.py
    4. 完全退出游戏再启动（资源要重新加载）

CONFIG 说明
-----------
ANGLES   每个面绕"自己那个面的法线"旋转多少度，只能是 0 / 90 / 180 / 270
         north/south/south 的法线是 Z 轴，east/west 是 X 轴，up/down 是 Y 轴
         → 觉得方向反了就把 90 改成 270（或 0 改 180）

SCALE    整体缩放（1.0 = 原尺寸，0.6 = 六成大小）
PROTRUDE 最多伸出方块外多少格（0 = 完全不超出方块；None = 不限制）
"""

import json
import os
import sys

# ============================ 这里改 ============================
CONFIG = {
    "angles": {
        "north": 0,
        "south": 0,
        "east": 0,
        "west": 0,
        "up": 0,
        "down": 0,
    },
    "scale": 1.0,        # 1.0 = 原尺寸；0.6 = 缩小到 60%
    "protrude": None,    # 例如 1 → 最多凸出方块 1 格；0 → 完全在方块内
}

# ============================ 路径 ============================
DESKTOP = os.path.join(os.path.expanduser("~"), "Desktop")
BBMODEL = os.path.join(DESKTOP, "小型油仓.bbmodel")     # 你的建模源文件（含 6 个已标好的组）
PROJECT = r"C:\Users\30947\Documents\deepseek-harness\default-workspace\deep-space-deployer"
OUT_DIR = os.path.join(PROJECT, "src", "main", "resources", "assets", "deepspacedeployer", "models", "block")
TEXTURE = "deepspacedeployer:block/small_oil_tank_pipe"

# bbmodel 里的方块体积是 x -8~8 / y 0~16 / z -8~8，搬进 MC 的 0~16
DX, DY, DZ = 8.0, 0.0, 8.0

GROUPS = {
    "管道架_N": "north",
    "管道架_S": "south",
    "管道架_E": "east",
    "管道架_W": "west",
    "管道架_U": "up",
    "管道架_D": "down",
}
AXIS_OF = {"north": "z", "south": "z", "east": "x", "west": "x", "up": "y", "down": "y"}

# 面方向 → 单位向量（MC 坐标：+x 东, +y 上, +z 南）
DIR_VEC = {
    "east": (1, 0, 0), "west": (-1, 0, 0),
    "up": (0, 1, 0), "down": (0, -1, 0),
    "south": (0, 0, 1), "north": (0, 0, -1),
}


def rotate_point(p, axis, angle_deg, pivot):
    """把点绕 axis 轴（过 pivot）旋转 angle_deg 度，只支持 90 的倍数"""
    x, y, z = p[0] - pivot[0], p[1] - pivot[1], p[2] - pivot[2]
    a = int(angle_deg) % 360
    for _ in range(a // 90):
        if axis == "x":
            y, z = -z, y
        elif axis == "y":
            x, z = z, -x
        else:
            x, y = -y, x
    return (x + pivot[0], y + pivot[1], z + pivot[2])


def face_mapping(axis, angle_deg):
    """算出旋转后每个面的贴图应该贴到哪个新方向"""
    mapping = {}
    for name, vec in DIR_VEC.items():
        r = rotate_point(vec, axis, angle_deg, (0, 0, 0))
        best, best_dist = None, 1e9
        for other, ovec in DIR_VEC.items():
            d = sum((r[i] - ovec[i]) ** 2 for i in range(3))
            if d < best_dist:
                best, best_dist = other, d
        mapping[name] = best
    return mapping


def main():
    if not os.path.exists(BBMODEL):
        sys.exit(f"找不到建模文件：{BBMODEL}")
    model = json.load(open(BBMODEL, encoding="utf-8"))
    elements = {e["uuid"]: e for e in model.get("elements", [])}
    names = {g["uuid"]: g.get("name") for g in (model.get("groups") or [])}
    tex_w = (model.get("resolution") or {}).get("width", 32)
    uv_scale = 16.0 / tex_w

    os.makedirs(OUT_DIR, exist_ok=True)
    for node in model.get("outliner", []):
        group = names.get(node.get("uuid"))
        if group not in GROUPS:
            continue
        side = GROUPS[group]
        axis = AXIS_OF[side]
        angle = CONFIG["angles"].get(side, 0)
        scale = float(CONFIG["scale"])
        protrude = CONFIG["protrude"]

        # 旋转轴心：该面中心
        if axis == "z":
            pivot = (8.0, 8.0, 0.0)
        elif axis == "x":
            pivot = (8.0, 8.0, 8.0)
        else:
            pivot = (8.0, 8.0, 8.0)

        fmap = face_mapping(axis, angle) if angle % 360 else None
        raw = []
        for uuid in node.get("children", []):
            e = elements.get(uuid)
            if not e:
                continue
            pts = []
            for x in (e["from"][0] + DX, e["to"][0] + DX):
                for y in (e["from"][1] + DY, e["to"][1] + DY):
                    for z in (e["from"][2] + DZ, e["to"][2] + DZ):
                        p = rotate_point((x, y, z), axis, angle, pivot)
                        pts.append(p)
            raw.append((e, pts))

        xs = [p[0] for _, pts in raw for p in pts]
        ys = [p[1] for _, pts in raw for p in pts]
        zs = [p[2] for _, pts in raw for p in pts]

        # 缩放 + 居中（围绕面中心）
        cx, cy, cz = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2, (min(zs) + max(zs)) / 2
        out = []
        for e, pts in raw:
            scaled = [
                (cx + (p[0] - cx) * scale, cy + (p[1] - cy) * scale, cz + (p[2] - cz) * scale)
                for p in pts
            ]
            # 限制外伸
            if protrude is not None:
                pr = float(protrude)
                limits = [(-pr, 16 + pr)] * 3
                scaled = [
                    (min(max(p[0], limits[0][0]), limits[0][1]),
                     min(max(p[1], limits[1][0]), limits[1][1]),
                     min(max(p[2], limits[2][0]), limits[2][1]))
                    for p in scaled
                ]
            faces = {}
            for fname, face in (e.get("faces") or {}).items():
                if not face or "uv" not in face:
                    continue
                uv = face["uv"]
                faces[fmap.get(fname, fname) if fmap else fname] = {
                    "uv": [round(v * uv_scale, 3) for v in uv],
                    "texture": "#0",
                }
            out.append({
                "from": [round(min(p[0] for p in scaled), 3),
                         round(min(p[1] for p in scaled), 3),
                         round(min(p[2] for p in scaled), 3)],
                "to": [round(max(p[0] for p in scaled), 3),
                       round(max(p[1] for p in scaled), 3),
                       round(max(p[2] for p in scaled), 3)],
                "faces": faces,
            })

        payload = {"textures": {"0": TEXTURE, "particle": TEXTURE}, "elements": out}
        path = os.path.join(OUT_DIR, f"oil_tank_pipe_{side}.json")
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            json.dump(payload, f, ensure_ascii=False, indent=2)
            f.write("\n")

        xs2 = [v for e in out for v in (e["from"][0], e["to"][0])]
        ys2 = [v for e in out for v in (e["from"][1], e["to"][1])]
        zs2 = [v for e in out for v in (e["from"][2], e["to"][2])]
        print(f"{side:6s} 角度{angle:3d}°  缩放{scale:.2f}  "
              f"x {min(xs2):6.2f}~{max(xs2):6.2f}  y {min(ys2):6.2f}~{max(ys2):6.2f}  z {min(zs2):6.2f}~{max(zs2):6.2f}")

    print("\n完成。接下来：")
    print("  1) gradlew build")
    print("  2) python tools/install.py")
    print("  3) 完全退出游戏再启动（资源必须重新加载）")


if __name__ == "__main__":
    main()
