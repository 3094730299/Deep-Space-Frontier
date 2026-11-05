# -*- coding: utf-8 -*-
"""批量把 .bbmodel 转成 GeckoLib 的 .geo.json（外加贴图）。

用法：
    python tools/bbmodel_to_geo_batch.py <输入文件夹> <输出文件夹> [--textures 贴图子目录]

规则（与 Blockbench 的 GeckoLib 导出保持一致）：
  · format_version = "1.12.0"；
  · 每个 outliner 分组 → 一个骨骼（没有分组就每元素一个骨骼）；
  · 立方体 from/to 直接当 origin/size（bbmodel 的 GeckoLib 模型就是 16 格空间）；
  · 逐面 UV：faces.<方向>.uv 的 [u1,v1,u2,v2] → uv:[u1,v1] + uv_size:[u2-u1, v2-v1]
    （保留负值，表示翻转；blockbench 的 box_uv 模式也照样存逐面 UV）；
  · 元素旋转 → cube.rotation + cube.pivot(element.origin)；
  · 贴图取模型内嵌的 base64，按 <模型名>.png 写到输出目录的 textures/ 下；
  · 贴图画布尺寸取 bbmodel 的 resolution。
"""
import argparse
import base64
import io
import json
import os
import sys

DIGITS = {'一': 1, '二': 2, '三': 3, '四': 4, '五': 5, '六': 6, '七': 7, '八': 8, '九': 9}


def _uuid_index(bb):
    """uuid -> 元素"""
    return {e.get('uuid'): e for e in bb.get('elements', []) if e.get('uuid')}


def _group_names(bb):
    """uuid -> 名字（分组或元素）"""
    names = {}
    for g in bb.get('groups', []) or []:
        if g.get('uuid'):
            names[g['uuid']] = g.get('name') or 'bone'
    for e in bb.get('elements', []):
        if e.get('uuid'):
            names.setdefault(e['uuid'], e.get('name') or 'cube')
    return names


def _faces(element):
    out = {}
    faces = element.get('faces') or {}
    frm = element.get('from', [0, 0, 0])
    to = element.get('to', [0, 0, 0])
    for face in ('north', 'east', 'south', 'west', 'up', 'down'):
        f = faces.get(face)
        if not f or 'uv' not in f:
            continue
        uv = f['uv']
        if len(uv) == 4:
            out[face] = {'uv': [int(round(uv[0])), int(round(uv[1]))],
                         'uv_size': [int(round(uv[2] - uv[0])), int(round(uv[3] - uv[1]))]}
        elif len(uv) == 2:
            out[face] = {'uv': [int(round(uv[0])), int(round(uv[1]))],
                         'uv_size': [int(round(to[0] - frm[0])), int(round(to[1] - frm[1]))]}
        rot = f.get('rotation')
        if rot:
            out[face]['uv_rotation'] = rot
    return out


def _cube(element):
    frm = element.get('from', [0, 0, 0])
    to = element.get('to', [0, 0, 0])
    cube = {
        'origin': [round(float(v), 4) for v in frm],
        'size': [round(float(to[i]) - float(frm[i]), 4) for i in range(3)],
        'uv': _faces(element),
    }
    rot = element.get('rotation')
    if rot and any(abs(float(v)) > 1e-6 for v in rot):
        cube['rotation'] = [float(v) for v in rot]
        cube['pivot'] = [round(float(v), 4) for v in (element.get('origin') or [0, 0, 0])]
    return cube


def convert(path, out_dir, tex_dir, model_id=None):
    bb = json.load(io.open(path, encoding='utf-8'))
    name = model_id or os.path.splitext(os.path.basename(path))[0]
    res = bb.get('resolution') or {'width': 16, 'height': 16}

    # 贴图
    png_path = None
    for t in bb.get('textures', []) or []:
        src = t.get('source') or ''
        if ',' in src:
            src = src.split(',', 1)[1]
        if not src:
            continue
        data = base64.b64decode(src)
        os.makedirs(tex_dir, exist_ok=True)
        png_path = os.path.join(tex_dir, name + '.png')
        with open(png_path, 'wb') as f:
            f.write(data)
        break

    # 骨骼：按 outliner 分组（没有分组则每个元素一个骨骼）
    by_uuid = _uuid_index(bb)
    names = _group_names(bb)
    bones = []
    seen = set()

    def add_element(element, bone_name):
        key = element.get('uuid')
        if key in seen:
            return
        seen.add(key)
        for b in bones:
            if b['name'] == bone_name:
                b['cubes'].append(_cube(element))
                return
        bones.append({'name': bone_name, 'pivot': [0, 0, 0], 'cubes': [_cube(element)]})

    outliner = bb.get('outliner') or []
    for entry in outliner:
        if isinstance(entry, str):
            e = by_uuid.get(entry)
            if e:
                add_element(e, 'bone')
        elif isinstance(entry, dict):
            gname = names.get(entry.get('uuid')) or 'bone'
            for child in entry.get('children', []) or []:
                if isinstance(child, str):
                    e = by_uuid.get(child)
                    if e:
                        add_element(e, gname)
                elif isinstance(child, dict):
                    for grand in child.get('children', []) or []:
                        e = by_uuid.get(grand)
                        if e:
                            add_element(e, names.get(child.get('uuid')) or gname)
    # outliner 没覆盖到的元素
    for e in bb.get('elements', []):
        if e.get('uuid') not in seen:
            add_element(e, e.get('name') or 'bone')

    geo = {
        'format_version': '1.12.0',
        'minecraft:geometry': [{
            'description': {
                'identifier': 'geometry.' + name,
                'texture_width': res.get('width', 16),
                'texture_height': res.get('height', 16),
                'visible_bounds_width': 4,
                'visible_bounds_height': 4,
                'visible_bounds_offset': [0, 1, 0],
            },
            'bones': bones,
        }],
    }
    os.makedirs(out_dir, exist_ok=True)
    dst = os.path.join(out_dir, name + '.geo.json')
    json.dump(geo, io.open(dst, 'w', encoding='utf-8', newline=''), indent=2)
    return dst, png_path, len(bones), sum(len(b['cubes']) for b in bones)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('src', help='输入文件夹（递归找 *.bbmodel）')
    ap.add_argument('dst', help='输出文件夹（.geo.json 写这里）')
    ap.add_argument('--textures', default='textures', help='贴图子目录名（默认 textures）')
    ap.add_argument('--prefix', default='', help='输出文件名前缀')
    args = ap.parse_args()

    files = []
    for root, _, names in os.walk(args.src):
        for n in sorted(names):
            if n.lower().endswith('.bbmodel'):
                files.append(os.path.join(root, n))
    if not files:
        print('没有找到 .bbmodel:', args.src)
        return 1

    tex_dir = os.path.join(args.dst, args.textures)
    ok = 0
    for f in files:
        base = os.path.splitext(os.path.basename(f))[0]
        try:
            dst, png, bones, cubes = convert(f, args.dst, tex_dir, args.prefix + base)
            print('%-40s -> %-40s 骨骼 %d / 立方体 %d%s'
                  % (os.path.basename(f), os.path.basename(dst), bones, cubes,
                     '' if png is None else ' + ' + os.path.basename(png)))
            ok += 1
        except Exception as ex:
            print('失败:', f, '|', ex)
    print('完成 %d/%d' % (ok, len(files)))
    return 0 if ok else 1


if __name__ == '__main__':
    sys.exit(main())
