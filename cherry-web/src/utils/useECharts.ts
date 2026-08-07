import { onMounted, onBeforeUnmount, shallowRef, type Ref } from 'vue'
import * as echarts from 'echarts'

/**
 * echarts 组合式封装（§13 P7 dashboard）：挂载 init + resize 监听 + 卸载 dispose。
 * shallowRef 持实例（非深响应、echarts 自管状态）。
 */
export function useECharts(el: Ref<HTMLElement | null>) {
  const chart = shallowRef<echarts.ECharts | null>(null)

  function setOption(option: echarts.EChartsOption, notMerge = true): void {
    chart.value?.setOption(option, notMerge)
  }

  function resize(): void {
    chart.value?.resize()
  }

  onMounted(() => {
    if (el.value) {
      chart.value = echarts.init(el.value)
      window.addEventListener('resize', resize)
    }
  })

  onBeforeUnmount(() => {
    window.removeEventListener('resize', resize)
    chart.value?.dispose()
    chart.value = null
  })

  return { setOption, resize }
}
