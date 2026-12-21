#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""照片墙 200px 小缩略图生成器。

照片墙爱心格子每格只有约 48–96px，标准 thumbnail（720–960px、均值 ~78KB）太大：
148 格原本要下 11MB。本脚本把 data/media/thumbnails/*.webp 缩成 200px 宽的小图，
放到 data/media/thumbs-small/，前端 PhotoWall / Dashboard 通过 getSmallThumbUrl() 使用，
缺失时自动回退标准 thumbnail。

用法（服务器上，需 Pillow）：
    python3 deploy/scripts/generate-wall-thumbnails.py

可重复执行：已存在的小图会跳过。新增照片（且已生成 thumbnail）后可再跑一次。
"""
import os
import sys

from PIL import Image

BASE = os.environ.get("LOVEZS_MEDIA_ROOT", "/root/lovezs/data/media")
SRC = os.path.join(BASE, "thumbnails")
DST = os.path.join(BASE, "thumbs-small")
WIDTH = 200
QUALITY = 72


def main() -> int:
    if not os.path.isdir(SRC):
        print(f"源目录不存在: {SRC}", file=sys.stderr)
        return 1
    os.makedirs(DST, exist_ok=True)
    files = sorted(f for f in os.listdir(SRC) if f.lower().endswith(".webp"))
    made = skipped = failed = 0
    for f in files:
        sp, dp = os.path.join(SRC, f), os.path.join(DST, f)
        if os.path.exists(dp) and os.path.getsize(dp) > 0:
            skipped += 1
            continue
        try:
            im = Image.open(sp)
            if im.mode not in ("RGB", "L"):
                im = im.convert("RGB")
            w, h = im.size
            if w > WIDTH:
                im = im.resize((WIDTH, max(1, round(h * WIDTH / w))), Image.LANCZOS)
            im.save(dp, "WEBP", quality=QUALITY, method=4)
            os.chmod(dp, 0o644)
            made += 1
        except Exception as exc:  # noqa: BLE001
            failed += 1
            print(f"FAIL {f}: {exc}", file=sys.stderr)
    os.chmod(DST, 0o755)
    total = sum(os.path.getsize(os.path.join(DST, x)) for x in os.listdir(DST))
    print(f"生成={made} 跳过={skipped} 失败={failed} 共={len(files)} 小图总量={total / 1048576:.2f}MB")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
