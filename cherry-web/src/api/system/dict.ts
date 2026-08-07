import request from '@/api/request'
import type {
  DictDataBody, DictDataQuery, DictTypeBody, DictTypeQuery, PageData, SysDictDataVo, SysDictTypeVo
} from '@/api/types'

// ---- 字典类型 ----
export function listDictTypes(params: DictTypeQuery) {
  return request.get<PageData<SysDictTypeVo>, PageData<SysDictTypeVo>>('/system/dict/type/list', { params })
}
export function getDictType(id: number) {
  return request.get<SysDictTypeVo, SysDictTypeVo>(`/system/dict/type/${id}`)
}
export function addDictType(data: DictTypeBody) {
  return request.post<number, number>('/system/dict/type', data)
}
export function updateDictType(data: DictTypeBody) {
  return request.put<void, void>('/system/dict/type', data)
}
export function removeDictTypes(ids: number[]) {
  return request.delete<void, void>(`/system/dict/type/${ids.join(',')}`)
}
export function refreshDictCache() {
  return request.put<void, void>('/system/dict/type/refreshCache')
}

// ---- 字典数据 ----
export function listDictData(params: DictDataQuery) {
  return request.get<PageData<SysDictDataVo>, PageData<SysDictDataVo>>('/system/dict/data/list', { params })
}
export function getDictData(id: number) {
  return request.get<SysDictDataVo, SysDictDataVo>(`/system/dict/data/${id}`)
}
export function addDictData(data: DictDataBody) {
  return request.post<number, number>('/system/dict/data', data)
}
export function updateDictData(data: DictDataBody) {
  return request.put<void, void>('/system/dict/data', data)
}
export function removeDictData(ids: number[]) {
  return request.delete<void, void>(`/system/dict/data/${ids.join(',')}`)
}
/** 按 dictType 取参考数据（鉴权即可、无 perm；下拉/标签映射用，§8） */
export function dictDataByType(dictType: string) {
  return request.get<SysDictDataVo[], SysDictDataVo[]>(`/system/dict/data/type/${dictType}`)
}
