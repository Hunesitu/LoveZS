"""
图片派生图（缩略图 / 压缩图）生成

浏览器普遍不支持 HEIC/HEIF（iPhone 默认格式），所以上传后统一转成 WebP：
- thumbnails/<base>.webp  480x480，用于列表
- compressed/<base>.webp  1600x1200，用于详情页大图

pillow-heif 让 Pillow 能直接打开 HEIC；没装时其它格式照常工作。
"""

import os
from dataclasses import dataclass

from django.conf import settings
from PIL import Image, ImageOps, UnidentifiedImageError

try:  # pragma: no cover - 依赖是否安装由环境决定
    from pillow_heif import register_heif_opener

    register_heif_opener()
    HEIF_SUPPORTED = True
except ImportError:  # pragma: no cover
    HEIF_SUPPORTED = False

# HEIC 常见的几种后缀
HEIF_EXTENSIONS = ('.heic', '.heif', '.hif')

# 单张图片转码时的像素上限，避免超大图把内存吃满
MAX_PIXELS = 80_000_000

# 派生图规格
# - 缩略图：列表/网格里用，控制在几百 KB 以内
# - 详情图：详情页大图与预览用，尽量接近原图，不做明显降采样
THUMBNAIL_SIZE = (960, 960)
THUMBNAIL_QUALITY = 82
DETAIL_MAX_SIZE = (3840, 3840)
DETAIL_QUALITY = 90


@dataclass(frozen=True)
class MediaDerivatives:
    compressed_url: str
    thumbnail_url: str


def _media_url(path: str) -> str:
    return f"{settings.MEDIA_URL}{path.replace(os.sep, '/')}"


def _prepare_image(image: Image.Image) -> Image.Image:
    prepared = ImageOps.exif_transpose(image)
    if prepared.mode in ('RGBA', 'LA'):
        return prepared
    if prepared.mode != 'RGB':
        return prepared.convert('RGB')
    return prepared


def _save_webp(image: Image.Image, path: str, max_size: tuple[int, int], quality: int) -> None:
    output = image.copy()
    output.thumbnail(max_size, Image.Resampling.LANCZOS)
    output.save(path, 'WEBP', quality=quality, method=6)


def is_heif(filename: str) -> bool:
    return filename.lower().endswith(HEIF_EXTENSIONS)


def generate_image_derivatives(filename: str) -> MediaDerivatives | None:
    """为一张已保存到 MEDIA_ROOT 的图片生成 webp 派生图。

    打不开（包括没装 pillow-heif 时的 HEIC）返回 None，调用方据此回退到原图。
    """
    original_path = os.path.join(settings.MEDIA_ROOT, filename)
    if not os.path.exists(original_path):
        return None

    base_name = os.path.splitext(os.path.basename(filename))[0]
    thumbnails_dir = os.path.join(settings.MEDIA_ROOT, 'thumbnails')
    compressed_dir = os.path.join(settings.MEDIA_ROOT, 'compressed')
    os.makedirs(thumbnails_dir, exist_ok=True)
    os.makedirs(compressed_dir, exist_ok=True)

    thumbnail_filename = f'{base_name}.webp'
    compressed_filename = f'{base_name}.webp'
    thumbnail_path = os.path.join(thumbnails_dir, thumbnail_filename)
    compressed_path = os.path.join(compressed_dir, compressed_filename)

    try:
        with Image.open(original_path) as source:
            if source.width * source.height > MAX_PIXELS:
                return None
            image = _prepare_image(source)
            _save_webp(image, thumbnail_path, THUMBNAIL_SIZE, THUMBNAIL_QUALITY)
            _save_webp(image, compressed_path, DETAIL_MAX_SIZE, DETAIL_QUALITY)
    except (UnidentifiedImageError, OSError, ValueError):
        return None

    return MediaDerivatives(
        compressed_url=_media_url(f'compressed/{compressed_filename}'),
        thumbnail_url=_media_url(f'thumbnails/{thumbnail_filename}'),
    )
