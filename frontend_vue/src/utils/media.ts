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

type MediaVariant = 'thumbnail' | 'display' | 'original'

interface MediaLike {
  url?: string
  thumbnail_url?: string
  compressed_url?: string
  mimetype?: string
}

const HEIF_PATTERN = /\.(heic|heif|hif)$/i

/** 浏览器无法解码 HEIC/HEIF，这类地址不能直接放进 <img> */
export const isUndecodableImageUrl = (url: string) => HEIF_PATTERN.test(url.split('?')[0] ?? '')

export const getMediaUrl = (media?: MediaLike | null, variant: MediaVariant = 'display') => {
  if (!media) {
    return ''
  }

  if (isVideo(media)) {
    return resolveMediaUrl(media.url || '')
  }

  const candidates =
    variant === 'thumbnail'
      ? [media.thumbnail_url, media.compressed_url, media.url]
      : variant === 'original'
        ? [media.url, media.compressed_url, media.thumbnail_url]
        : // display：首页大图等场景，用高质量转码图，避免直接拉原图
          [media.compressed_url, media.url, media.thumbnail_url]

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
