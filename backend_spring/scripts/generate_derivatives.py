#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Generate four WebP derivatives for an uploaded photo in MEDIA_ROOT.

Usage:
    python3 /app/scripts/generate_derivatives.py <media_root> <filename>

Outputs (atomic writes, 0755 dirs, 0644 files):
    <media_root>/compressed/<base>.webp     max 3840x3840, quality=90, method=4
    <media_root>/previews/<base>.webp       max 1600x1600, quality=80, method=4
    <media_root>/thumbnails/<base>.webp     max 960x960,   quality=82, method=4
    <media_root>/thumbs-mid/<base>.webp     max 640x640,   quality=78, method=4
    <media_root>/thumbs-small/<base>.webp   width 200,     quality=72, method=4
    <media_root>/thumbs-tiny/<base>.webp    width 96,     quality=72, method=4
    <media_root>/thumbs-card/<base>.webp    width 640,     quality=78, method=4
    <media_root>/thumbs-grid/<base>.webp    width 320,     quality=76, method=4
"""

import os
import sys
import tempfile
from PIL import Image, ImageOps, UnidentifiedImageError

try:
    import pillow_heif

    pillow_heif.register_heif_opener()
    HEIF_SUPPORTED = True
except ImportError:
    HEIF_SUPPORTED = False

HEIF_EXTENSIONS = (".heic", ".heif", ".hif")
MAX_PIXELS = 80_000_000

COMPRESSED_MAX_SIZE = (3840, 3840)
COMPRESSED_QUALITY = 90

# 日记详情点开大图用的预览档：1600px WebP q80（平均 ~164KB，原图平均 2.8MB）
PREVIEW_MAX_SIZE = (1600, 1600)
PREVIEW_QUALITY = 80

THUMBNAIL_MAX_SIZE = (960, 960)
THUMBNAIL_QUALITY = 82

# 日记详情/编辑页照片网格用的中档缩略图（显示 113–283px，960 过配 3–8 倍）
MID_THUMB_MAX_SIZE = (640, 640)
MID_THUMB_QUALITY = 78

SMALL_THUMB_WIDTH = 200
SMALL_THUMB_QUALITY = 72

# 照片墙爱心格子（实际 17–46px，DPR2 也才 92px）：128px 宽，200px 过配 2–4 倍
TINY_THUMB_WIDTH = 96
TINY_THUMB_QUALITY = 72

# 日记列表封面（635px 宽）：按宽度统一 640px，解决 box 缩放的竖图只有 360px 宽的问题
CARD_THUMB_WIDTH = 640
CARD_THUMB_QUALITY = 78

# 日记详情照片网格（DPR1 格子 283px）：按宽度统一 320px
GRID_THUMB_WIDTH = 320
GRID_THUMB_QUALITY = 76

WEBP_METHOD = 4
DIR_MODE = 0o755
FILE_MODE = 0o644

LANCZOS = getattr(Image, "Resampling", Image).LANCZOS


def is_heif(filename: str) -> bool:
    return filename.lower().endswith(HEIF_EXTENSIONS)


def _validate_filename(filename: str) -> str:
    if (
        not filename
        or filename in (".", "..")
        or "/" in filename
        or "\\" in filename
        or "\x00" in filename
        or os.path.basename(filename) != filename
    ):
        raise ValueError(f"invalid filename: {filename!r}")
    base, _ = os.path.splitext(filename)
    if not base or base in (".", ".."):
        raise ValueError(f"invalid base name for filename: {filename!r}")
    return base


def _prepare_image(image: Image.Image) -> Image.Image:
    prepared = ImageOps.exif_transpose(image)
    if prepared.mode == "LA":
        return prepared.convert("RGBA")
    if prepared.mode == "P":
        if "transparency" in prepared.info:
            return prepared.convert("RGBA")
        return prepared.convert("RGB")
    if prepared.mode in ("RGB", "RGBA", "L"):
        return prepared
    return prepared.convert("RGB")


def _resize_box(image: Image.Image, max_size: tuple[int, int]) -> Image.Image:
    out = image.copy()
    out.thumbnail(max_size, LANCZOS)
    return out


def _resize_width(image: Image.Image, max_width: int) -> Image.Image:
    w, h = image.size
    if w <= max_width:
        return image.copy()
    new_height = max(1, round(h * max_width / w))
    return image.resize((max_width, new_height), LANCZOS)


def _save_webp_temp(image: Image.Image, target_dir: str, base: str, quality: int) -> str:
    os.makedirs(target_dir, mode=DIR_MODE, exist_ok=True)
    os.chmod(target_dir, DIR_MODE)
    fd, tmp_path = tempfile.mkstemp(prefix=f".{base}.", suffix=".webp.tmp", dir=target_dir)
    os.close(fd)
    try:
        image.save(tmp_path, "WEBP", quality=quality, method=WEBP_METHOD)
        os.chmod(tmp_path, FILE_MODE)
        if os.path.getsize(tmp_path) <= 0:
            raise OSError(f"empty webp output generated at {tmp_path}")
        return tmp_path
    except Exception:
        try:
            os.unlink(tmp_path)
        except OSError:
            pass
        raise


def generate_derivatives(media_root: str, filename: str) -> None:
    base = _validate_filename(filename)

    if not os.path.isdir(media_root):
        raise FileNotFoundError(f"media root does not exist: {media_root}")

    real_root = os.path.realpath(media_root)
    source_path = os.path.realpath(os.path.join(media_root, filename))
    if os.path.commonpath([real_root, source_path]) != real_root or source_path == real_root:
        raise ValueError(f"path escapes media root: {filename!r}")
    if not os.path.isfile(source_path):
        raise FileNotFoundError(f"source image not found: {source_path}")

    try:
        with Image.open(source_path) as source:
            if source.width <= 0 or source.height <= 0:
                raise ValueError(f"invalid image dimensions: {source.size}")
            if source.width * source.height > MAX_PIXELS:
                raise ValueError(
                    f"image pixel count {source.width * source.height} exceeds limit {MAX_PIXELS}"
                )
            prepared = _prepare_image(source)
            prepared.load()
    except UnidentifiedImageError as exc:
        if is_heif(filename) and not HEIF_SUPPORTED:
            raise RuntimeError("pillow-heif is not installed; cannot decode HEIC/HEIF") from exc
        raise

    out_name = f"{base}.webp"
    specs = [
        (
            os.path.join(real_root, "compressed"),
            _resize_box(prepared, COMPRESSED_MAX_SIZE),
            COMPRESSED_QUALITY,
        ),
        (
            os.path.join(real_root, "previews"),
            _resize_box(prepared, PREVIEW_MAX_SIZE),
            PREVIEW_QUALITY,
        ),
        (
            os.path.join(real_root, "thumbnails"),
            _resize_box(prepared, THUMBNAIL_MAX_SIZE),
            THUMBNAIL_QUALITY,
        ),
        (
            os.path.join(real_root, "thumbs-mid"),
            _resize_box(prepared, MID_THUMB_MAX_SIZE),
            MID_THUMB_QUALITY,
        ),
        (
            os.path.join(real_root, "thumbs-small"),
            _resize_width(prepared, SMALL_THUMB_WIDTH),
            SMALL_THUMB_QUALITY,
        ),
        (
            os.path.join(real_root, "thumbs-tiny"),
            _resize_width(prepared, TINY_THUMB_WIDTH),
            TINY_THUMB_QUALITY,
        ),
        (
            os.path.join(real_root, "thumbs-card"),
            _resize_width(prepared, CARD_THUMB_WIDTH),
            CARD_THUMB_QUALITY,
        ),
        (
            os.path.join(real_root, "thumbs-grid"),
            _resize_width(prepared, GRID_THUMB_WIDTH),
            GRID_THUMB_QUALITY,
        ),
    ]

    staged: list[tuple[str, str]] = []
    try:
        for target_dir, variant, quality in specs:
            tmp_path = _save_webp_temp(variant, target_dir, base, quality)
            dst_path = os.path.join(target_dir, out_name)
            staged.append((tmp_path, dst_path))

        for tmp_path, dst_path in staged:
            os.replace(tmp_path, dst_path)
    except Exception:
        for tmp_path, _ in staged:
            try:
                os.unlink(tmp_path)
            except OSError:
                pass
        raise


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        print(f"Usage: {argv[0]} <media_root> <filename>", file=sys.stderr)
        return 2

    media_root, filename = argv[1], argv[2]
    try:
        generate_derivatives(media_root, filename)
    except Exception as exc:  # noqa: BLE001
        print(f"Failed to generate derivatives for {filename}: {exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
