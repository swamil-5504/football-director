import { BarChart, LineChart, RadarChart, ScatterChart } from 'echarts/charts'
import { GridComponent, LegendComponent, MarkLineComponent, RadarComponent, TooltipComponent } from 'echarts/components'
import * as echarts from 'echarts/core'
import { CanvasRenderer } from 'echarts/renderers'
import type { EChartsCoreOption } from 'echarts/core'
import { useEffect, useRef } from 'react'

echarts.use([LineChart, BarChart, ScatterChart, RadarChart, GridComponent, TooltipComponent, LegendComponent, RadarComponent, MarkLineComponent, CanvasRenderer])

export const HOME = '#3987e5', AWAY = '#c9781d', INK = '#e6ebf3', DIM = '#93a1b8', GRID = '#1b2942'
export const axis = { axisLine: { lineStyle: { color: '#2a3b5a' } }, axisTick: { show: false }, axisLabel: { color: DIM, fontSize: 11 }, splitLine: { lineStyle: { color: GRID } }, nameTextStyle: { color: DIM, fontSize: 11 } }
export const tooltip = { backgroundColor: '#16233a', borderColor: '#2a3b5a', textStyle: { color: INK, fontSize: 12 }, extraCssText: 'border-radius:3px;box-shadow:none' }

export function Chart({ option, height = 220, label, onClick }: { option: EChartsCoreOption; height?: number; label: string; onClick?: (data: unknown) => void }) {
  const el = useRef<HTMLDivElement>(null), chart = useRef<echarts.ECharts>(null)
  useEffect(() => {
    const c = echarts.init(el.current!, undefined, { renderer: 'canvas' })
    chart.current = c
    const o = new ResizeObserver(() => c.resize())
    o.observe(el.current!)
    return () => { o.disconnect(); c.dispose() }
  }, [])
  useEffect(() => { chart.current?.setOption({ animationDuration: 250, textStyle: { fontFamily: 'Inter Variable, sans-serif' }, ...option }, true) }, [option])
  useEffect(() => { const c = chart.current; if (!c || !onClick) return; const f = (p: { data: unknown }) => onClick(p.data); c.on('click', f as never); return () => { c.off('click', f as never) } }, [onClick])
  return <div ref={el} role="img" aria-label={label} style={{ height }} className="w-full" />
}
