/** 扁平数组 -> 树（按 id/parentId，§8 menu/dept 树表/树选择） */
export interface TreeLike {
  id: number
  parentId: number
}

export function buildTree<T extends TreeLike>(list: T[]): (T & { children?: (T & { children?: unknown[] })[] })[] {
  const map = new Map<number, T & { children?: (T & { children?: unknown[] })[] }>()
  list.forEach((item) => map.set(item.id, { ...item }))
  const roots: (T & { children?: (T & { children?: unknown[] })[] })[] = []
  list.forEach((item) => {
    const node = map.get(item.id)!
    if (item.parentId && map.has(item.parentId)) {
      const parent = map.get(item.parentId)!
      ;(parent.children ??= []).push(node)
    } else {
      roots.push(node)
    }
  })
  return roots
}
