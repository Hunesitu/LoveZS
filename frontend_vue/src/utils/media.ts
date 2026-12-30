const API_BASE_URL = import.meta.env.VITE_API_URL || '/api'

const getBackendBaseUrl = () => API_BASE_URL.replace(/\/api\/?$/, '')

const isAbsoluteUrl = (value: string) => /^https?:\/\//i.test(value)

const normalizeMediaPath = (value: string) => {
  const normalizedSlashes = value.replace(/\\/g, '/').trim()
  if (!normalizedSlashes) {
    return ''
  }

  if (isAbsoluteUrl(normalizedSlashes)) {
    return normalizedSlashes
  }

  const withLeadingSlash = normalizedSlashes.startsWith('/')
    ? normalizedSlashes
    : `/${normalizedSlashes}`

  if (withLeadingSlash === '/uploads' || withLeadingSlash.startsWith('/uploads/')) {
    return withLeadingSlash.replace(/^\/uploads(?=\/|$)/, '/media')
  }

  return withLeadingSlash
}

export const isVideo = (media: { mimetype?: string }) =>
  media.mimetype?.startsWith('video/') ?? false

export const resolveMediaUrl = (url?: string) => {
  if (!url) {
    return ''
  }

  const normalizedUrl = normalizeMediaPath(url)
  if (!normalizedUrl) {
    return ''
  }

  if (isAbsoluteUrl(normalizedUrl)) {
    return normalizedUrl
  }

  if (normalizedUrl === '/media' || normalizedUrl.startsWith('/media/')) {
    return `${getBackendBaseUrl()}${normalizedUrl}`
  }

  return normalizedUrl
}

type MediaVariant = 'thumbnail' | 'preview' | 'display' | 'original'

interface MediaLike {
  url?: string
  thumbnail_url?: string
  compressed_url?: string
  preview_url?: string
  mimetype?: string
}

const HEIF_PATTERN = /\.(heic|heif|hif)$/i

/** 浏览器无法解码 HEIC/HEIF，这类地址不能直接放进 <img> */
export const isUndecodableImageUrl = (url: string) => HEIF_PATTERN.test(url.split('?')[0] ?? '')

/**
 * 小格子专用的小尺寸缩略图（200px 宽，约 3–10KB/张，`/media/thumbs-small/`）。
 * 爱心格子、最近照片、日记封面等显示尺寸只有 40–110px，标准 thumbnail（720–960px、约 80KB）
 * 太大（照片墙 148 格要 11MB）。小图缺失时返回空串，调用方应回退到 thumbnail。
 */
export const getSmallThumbUrl = (media?: MediaLike | null) => {
  if (!media || isVideo(media)) return ''
  const t = media.thumbnail_url || ''
  if (media.compressed_url && t.startsWith('/media/thumbnails/')) {
    return resolveMediaUrl(t.replace('/media/thumbnails/', '/media/thumbs-small/'))
  }
  return ''
}

/**
 * 网格缩略图中档（640px 宽，约 34KB/张，`/media/thumbs-mid/`）。
 * 日记详情页照片网格每格 283px（2x 屏需要 566px）、编辑页 113px：
 * 标准 thumbnail(960px) 过配 3.4–8.5 倍，thumbs-small(200px) 又不够清晰 → 640 兼顾清晰与带宽。
 * 缺失时返回空串，调用方回退 thumbnail。
 */
export const getMidThumbUrl = (media?: MediaLike | null) => {
  if (!media || isVideo(media)) return ''
  const t = media.thumbnail_url || ''
  if (media.compressed_url && t.startsWith('/media/thumbnails/')) {
    return resolveMediaUrl(t.replace('/media/thumbnails/', '/media/thumbs-mid/'))
  }
  return ''
}

/**
 * 预览档（1600px WebP q80，约 164KB，`/media/previews/<base>.webp`）—— 日记详情点开大图用。
 * 原来直接用原图（平均 2.8MB、最大 10MB），服务器出口 ~450KB/s 要 6–15 秒。
 * 有 preview_url 字段就用它；后端还没输出该字段时按 compressed_url 同 basename 推导。
 * 没有 compressed_url 或非图片返回空串，调用方应回退 getMediaUrl(media, 'display')。
 */
export const getPreviewUrl = (media?: MediaLike | null) => {
  if (!media || isVideo(media)) return ''
  if (media.preview_url) return resolveMediaUrl(media.preview_url)
  const c = media.compressed_url || ''
  if (c.startsWith('/media/compressed/') && c.toLowerCase().endsWith('.webp')) {
    return resolveMediaUrl(c.replace('/media/compressed/', '/media/previews/'))
  }
  return ''
}

/** 由 thumbnail_url 推导同名的另一档派生图目录（如 thumbs-tiny） */
const deriveThumbVariant = (media: MediaLike | null | undefined, dir: string) => {
  if (!media || isVideo(media)) return ''
  const t = media.thumbnail_url || ''
  if (media.compressed_url && t.startsWith('/media/thumbnails/')) {
    return resolveMediaUrl(t.replace('/media/thumbnails/', `/media/${dir}/`))
  }
  return ''
}

/**
 * 照片墙爱心格子专用小微缩略图（128px 宽，约 3.4KB/张，`/media/thumbs-tiny/`）。
 * 格子实际只有 17–46px（DPR2 也才 92px），thumbs-small(200px) 仍过配 2–4 倍（148 格约 1MB）。
 * 缺失时返回空串，调用方回退 thumbs-small → thumbnail。
 */
export const getTinyThumbUrl = (media?: MediaLike | null) => deriveThumbVariant(media, 'thumbs-tiny')

/** 日记列表封面（635px 宽、DPR1 需要 635px）：640px 宽档，`/media/thumbs-card/`。缺失回退 thumbnail */
export const getCardThumbUrl = (media?: MediaLike | null) => deriveThumbVariant(media, 'thumbs-card')

/** 日记详情照片网格（DPR1 格子 283px）：320px 宽档，`/media/thumbs-grid/`。缺失回退 thumbs-mid */
export const getGridThumbUrl = (media?: MediaLike | null) => deriveThumbVariant(media, 'thumbs-grid')

export const getMediaUrl = (media?: MediaLike | null, variant: MediaVariant = 'display') => {
  if (!media) {
    return ''
  }

  if (isVideo(media)) {
    return resolveMediaUrl(media.url || '')
  }

  // 派生图（compressed / thumbnail）由后端一并生成：compressed 缺失时 thumbnail 必然也不存在，
  // 但后端仍会返回一个不存在的 thumbnails 猜测路径，直接选用会 404 白图。
  // 故 compressed 为空时跳过 thumbnail，回退到真实存在的原图。
  const thumbUsable = !!media.compressed_url

  const candidates =
    variant === 'thumbnail'
      ? [thumbUsable ? media.thumbnail_url : undefined, media.compressed_url, media.url]
      : variant === 'original'
        ? [media.url, media.compressed_url, thumbUsable ? media.thumbnail_url : undefined]
        : variant === 'preview'
          ? [getPreviewUrl(media), media.compressed_url, media.url, thumbUsable ? media.thumbnail_url : undefined]
          : // display：首页大图等场景，用高质量转码图，避免直接拉原图
            [media.compressed_url, media.url, thumbUsable ? media.thumbnail_url : undefined]

  for (const candidate of candidates) {
    if (!candidate) continue
    const resolved = resolveMediaUrl(candidate)
    // 跳过浏览器解不了的 HEIC 原图，继续找下一张能显示的派生图
    if (resolved && !isUndecodableImageUrl(resolved)) {
      return resolved
    }
  }
  return ''
}
