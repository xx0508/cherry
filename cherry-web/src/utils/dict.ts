import { onMounted, reactive } from 'vue'
import { dictDataByType } from '@/api/system/dict'
import type { SysDictDataVo } from '@/api/types'

// 字典参考数据缓存（按 dictType；auth-only 端点 /system/dict/data/type/{dictType}，§8）。
// 进程内复用：同一 dictType 多页共享、仅首次请求后端。
const cache = new Map<string, SysDictDataVo[]>()

/**
 * 按需加载字典并在 onMounted 自动拉取（缓存命中免请求）。
 * @example const { dicts, label } = useDict('sys_user_sex', 'sys_normal_disable')
 */
export function useDict(...types: string[]) {
  const dicts = reactive<Record<string, SysDictDataVo[]>>({})

  onMounted(async () => {
    await Promise.all(
      types.map(async (t) => {
        if (!cache.has(t)) {
          try {
            cache.set(t, await dictDataByType(t))
          } catch {
            cache.set(t, [])
          }
        }
        dicts[t] = cache.get(t)!
      })
    )
  })

  /** 取字典值->标签（缓存未命中回退原值） */
  function label(type: string, value: string | number | null | undefined): string {
    if (value === null || value === undefined) return ''
    const list = dicts[type] ?? cache.get(type) ?? []
    return list.find((d) => d.dictValue === String(value))?.dictLabel ?? String(value)
  }

  return { dicts, label }
}
