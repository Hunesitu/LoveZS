/**
 * 日记 API 服务
 * 对应原: frontend/src/services/diary.ts
 *
 * 读取走 30s stale-while-revalidate 缓存；写操作后失效日记缓存，
 * 避免收藏/置顶/评论后旧数据继续命中。
 */

import { api } from './client'
import { swr, invalidateCache } from './cache'
import { useUserStore } from '@/stores/user'
import type {
  Diary,
  CreateDiaryRequest,
  UpdateDiaryRequest,
  DiaryQueryParams,
} from '../types'

const CACHE_TTL = 30_000

/** 缓存按用户隔离：is_favorited 与私密日记可见性依赖当前登录者 */
const cacheScope = (): string => {
  try {
    return String(useUserStore().user?.id ?? 'anon')
  } catch {
    return 'anon'
  }
}

const bump = () => invalidateCache('diary:')

/**
 * Django REST Framework 分页响应
 */
interface DjangoPaginatedResponse<T> {
  count: number
  next: string | null
  previous: string | null
  results: T
}

/**
 * 日记列表结果
 */
interface DiariesResult {
  diaries: Diary[]
}

/**
 * 获取日记列表
 */
export const getDiaries = async (params?: DiaryQueryParams): Promise<{ diaries: Diary[]; total: number }> => {
  const key = `diary:list:${cacheScope()}:${JSON.stringify(params ?? {})}`
  return swr(key, CACHE_TTL, async () => {
    const response = await api.get<DjangoPaginatedResponse<DiariesResult>>('/diaries/', { params })
    const result = response.data.results
    return {
      diaries: result?.diaries ?? [],
      total: response.data.count ?? 0,
    }
  })
}

/**
 * 获取单篇日记
 */
export const getDiary = async (id: number): Promise<{ diary: Diary }> => {
  const key = `diary:detail:${cacheScope()}:${id}`
  return swr(key, CACHE_TTL, async () => {
    const response = await api.get<{ diary: Diary }>(`/diaries/${id}/`)
    return response.data
  })
}

/**
 * 创建日记
 */
export const createDiary = async (data: CreateDiaryRequest): Promise<{ diary: Diary }> => {
  const response = await api.post<{ diary: Diary }>('/diaries/', data)
  bump()
  return response.data
}

/**
 * 更新日记
 */
export const updateDiary = async (
  id: number,
  data: UpdateDiaryRequest
): Promise<{ diary: Diary }> => {
  const response = await api.put<{ diary: Diary }>(`/diaries/${id}/`, data)
  bump()
  return response.data
}

/**
 * 删除日记
 */
export const deleteDiary = async (id: number): Promise<void> => {
  await api.delete(`/diaries/${id}/`)
  bump()
}

/**
 * 关联照片到日记
 */
export const attachPhotos = async (id: number, photoIds: number[]): Promise<void> => {
  await api.post(`/diaries/${id}/photos/`, { photoIds })
  bump()
}

/**
 * 从日记移除照片
 */
export const removePhoto = async (diaryId: number, photoId: number): Promise<void> => {
  await api.delete(`/diaries/${diaryId}/photos/${photoId}/`)
  bump()
}

/**
 * 获取所有分类
 */
export const getCategories = async (): Promise<{ categories: string[] }> => {
  const response = await api.get<{ categories: string[] }>('/diaries/meta/categories/')
  return response.data
}

/**
 * 置顶日记
 */
export const pinDiary = async (id: number): Promise<{ diary: Diary }> => {
  const response = await api.post<{ diary: Diary }>(`/diaries/${id}/pin/`)
  bump()
  return response.data
}

/**
 * 取消置顶日记
 */
export const unpinDiary = async (id: number): Promise<{ diary: Diary }> => {
  const response = await api.post<{ diary: Diary }>(`/diaries/${id}/unpin/`)
  bump()
  return response.data
}

export const favoriteDiary = async (id: number): Promise<{ diary_id: number; is_favorited: boolean }> => {
  const response = await api.post<{ diary_id: number; is_favorited: boolean }>(`/diaries/${id}/favorite/`)
  bump()
  return response.data
}

export const unfavoriteDiary = async (id: number): Promise<{ diary_id: number; is_favorited: boolean }> => {
  const response = await api.delete<{ diary_id: number; is_favorited: boolean }>(`/diaries/${id}/favorite/`)
  bump()
  return response.data
}

// 默认导出
const diaryService = {
  getDiaries,
  getDiary,
  createDiary,
  updateDiary,
  deleteDiary,
  attachPhotos,
  removePhoto,
  getCategories,
  pinDiary,
  unpinDiary,
  favoriteDiary,
  unfavoriteDiary,
}

export default diaryService
