import { reactive, ref } from 'vue'
import type { PageData, PageQuery } from '@/api/types'

/**
 * 列表分页加载组合式（§8 PageQuery）。
 * 泛型 Q（业务查询字段 + pageNum/pageSize）约束查询为强类型；T 为行类型。
 * fetcher 绑 API list（返回拦截器解包后的 {rows,total}）。
 * 表格/表单态属页面局部、不入全局 store（仅 auth/user/dict 等跨页态进 Pinia）。
 */
export function useTable<Q extends PageQuery, T>(
  fetcher: (params: Q) => Promise<PageData<T>>,
  defaultQuery: Q
) {
  const loading = ref(false)
  const rows = ref<T[]>([])
  const total = ref(0)
  const query = reactive({ ...defaultQuery }) as Q

  async function load(): Promise<void> {
    loading.value = true
    try {
      const res = await fetcher(query)
      rows.value = res.rows
      total.value = res.total
    } catch {
      // 错误已由拦截器归一化（ApiError）；组件层按需 ElMessage 展示
    } finally {
      loading.value = false
    }
  }

  function search(): void {
    query.pageNum = 1
    load()
  }

  function reset(): void {
    Object.assign(query, defaultQuery)
    query.pageNum = 1
    load()
  }

  /** 翻页/改页大小 */
  function onPageChange(pageNum: number, pageSize: number): void {
    query.pageNum = pageNum
    query.pageSize = pageSize
    load()
  }

  return { loading, rows, total, query, load, search, reset, onPageChange }
}
