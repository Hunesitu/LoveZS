/**
 * 照片 API 服务
 */

import { api } from './client'
import { swr, invalidateCache, primeCache } from './cache'
import type { Photo } from '../types'

interface DjangoPaginatedResponse<T> {
  count: number
  next: string | null
  previous: string | null
  results: T
}

interface PhotosResult {
  photos: Photo[]
}

export const getPhotos = async (): Promise<{ photos: Photo[]; count: number }> => {
  const response = await api.get<DjangoPaginatedResponse<PhotosResult>>('/photos/')
  return { photos: response.data.results?.photos ?? [], count: response.data.count ?? 0 }
}

/**
 * 拉取全部照片（后端单页上限 50，按 count 翻页）。
 * 首页爱心照片墙需要沿完整时间线精选，故一次性取回所有分页。
 */
const fetchAllPhotos = async (): Promise<Photo[]> => {
  const pageSize = 50
  const first = await api.get<DjangoPaginatedResponse<PhotosResult>>('/photos/', {
    params: { page: 1, page_size: pageSize },
  })
  const collected: Photo[] = [...(first.data.results?.photos || [])]
  const total = first.data.count ?? collected.length
  const pages = Math.ceil(total / pageSize)
  for (let page = 2; page <= pages; page += 1) {
    const res = await api.get<DjangoPaginatedResponse<PhotosResult>>('/photos/', {
      params: { page, page_size: pageSize },
    })
    collected.push(...(res.data.results?.photos || []))
  }
  return collected
}

/** 兼容旧调用：直接走网络的全量拉取 */
export const getAllPhotos = fetchAllPhotos

const ALL_KEY = 'photos:all'
const ALL_TTL = 5 * 60 * 1000 // 5 分钟内视为新鲜，零网络请求
const LS_KEY = 'lovezs.photos.all.v1'

const readLocal = (): { at: number; data: Photo[] } | null => {
  try {
    const raw = localStorage.getItem(LS_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as { at?: number; data?: Photo[] }
    if (typeof parsed.at === 'number' && Array.isArray(parsed.data)) {
      return { at: parsed.at, data: parsed.data }
    }
  } catch {
    /* 隐私模式 / 配额不足时忽略 */
  }
  return null
}

const writeLocal = (data: Photo[]) => {
  try {
    localStorage.setItem(LS_KEY, JSON.stringify({ at: Date.now(), data }))
  } catch {
    /* 忽略写入失败 */
  }
}

// 整页刷新后先用本地快照秒开，再由 swr 后台静默刷新
const localSnapshot = readLocal()
if (localSnapshot) {
  primeCache(ALL_KEY, localSnapshot.data, localSnapshot.at)
}

/**
 * 带缓存的全量照片：
 * - 新鲜缓存直接返回（零请求）；过期先返回旧数据再后台刷新
 * - 并发去重；成功后写入 localStorage 供下次整页刷新秒开
 */
export const getAllPhotosCached = (): Promise<Photo[]> =>
  swr(ALL_KEY, ALL_TTL, async () => {
    const fresh = await fetchAllPhotos()
    writeLocal(fresh)
    return fresh
  })

export const getPhoto = async (id: number): Promise<{ photo: Photo }> => {
  const response = await api.get<{ photo: Photo }>(`/photos/${id}/`)
  return response.data
}

export const deletePhoto = async (id: number): Promise<void> => {
  await api.delete(`/photos/${id}/`)
  invalidateCache('photos:')
}

export const uploadPhotos = async (
  formData: FormData
): Promise<{ photos: Photo[] }> => {
  const response = await api.post<{ photos: Photo[] }>(
    '/photos/upload/',
    formData,
    {
      headers: {
        'Content-Type': 'multipart/form-data',
      },
      timeout: 300000, // 5分钟，视频文件较大
    }
  )
  invalidateCache('photos:')
  return response.data
}

const photoService = {
  getPhotos,
  getAllPhotos,
  getAllPhotosCached,
  getPhoto,
  deletePhoto,
  uploadPhotos,
}

export default photoService