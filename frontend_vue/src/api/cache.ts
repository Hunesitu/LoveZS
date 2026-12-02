/**
 * 轻量请求缓存：stale-while-revalidate
 *
 * - 缓存新鲜（未过 TTL）：直接返回，零网络请求
 * - 缓存过期：先返回旧数据，后台静默刷新，失败则保留旧数据
 * - 同一 key 的并发刷新去重
 * - 返回深拷贝：组件会就地修改 diary.is_favorited 等字段，
 *   直接返回引用会污染缓存
 */

interface CacheEntry<T = unknown> {
  data: T
  at: number
}

const store = new Map<string, CacheEntry>()
const inflight = new Map<string, Promise<unknown>>()

const clone = <T>(value: T): T =>
  value === undefined || value === null ? value : (JSON.parse(JSON.stringify(value)) as T)

export async function swr<T>(key: string, ttlMs: number, loader: () => Promise<T>): Promise<T> {
  const now = Date.now()
  const hit = store.get(key) as CacheEntry<T> | undefined

  if (hit && now - hit.at < ttlMs) {
    return clone(hit.data)
  }

  const pending = inflight.get(key) as Promise<T> | undefined
  if (pending) {
    return hit ? clone(hit.data) : pending
  }

  if (hit) {
    const task = loader().then(
      (fresh) => {
        store.set(key, { data: fresh, at: Date.now() })
        return fresh
      },
      () => hit.data as T,
    ).finally(() => {
      inflight.delete(key)
    })
    inflight.set(key, task)
    return clone(hit.data)
  }

  const task = loader().then((fresh) => {
    store.set(key, { data: fresh, at: Date.now() })
    return fresh
  }).finally(() => {
    inflight.delete(key)
  })
  inflight.set(key, task)
  try {
    return clone(await task)
  } catch (error) {
    store.delete(key)
    throw error
  }
}

/** 按前缀失效缓存，写操作后调用 */
export function invalidateCache(prefix: string): void {
  for (const key of store.keys()) {
    if (key.startsWith(prefix)) store.delete(key)
  }
}

export function clearCache(): void {
  store.clear()
}

/**
 * 用外部持久化数据（如 localStorage）预热缓存，实现整页刷新后的秒开。
 * at 为该数据的产生时间戳，swr 据此判断新鲜/过期；已有内存缓存时不覆盖。
 */
export function primeCache<T>(key: string, data: T, at: number): void {
  if (!store.has(key)) {
    store.set(key, { data: clone(data), at })
  }
}