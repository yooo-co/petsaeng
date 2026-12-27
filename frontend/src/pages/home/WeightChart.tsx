import { useState } from 'react'
import { formatDate } from '../../api/petNotebook'
import type { PetWeight } from '../../api/petWeights'
import styles from './PetWeights.module.scss'

const width = 320
const height = 150
const left = 34
const right = width - 14
const top = 14
const bottom = height - 24

/** 눈금 간격: 1, 2, 5의 배수 가운데 눈금이 2~4개 나오는 것 */
function tickStep(range: number) {
  const size = 10 ** Math.floor(Math.log10(range / 3))
  return [1, 2, 5, 10].map((unit) => unit * size).find((step) => range / step <= 3.5) ?? size * 10
}

/** 몸무게 변화 그래프. 날짜 간격대로 놓는다. 값은 아래 목록에도 그대로 있다. */
export default function WeightChart({ weights }: { weights: PetWeight[] }) {
  // 오래된 것부터
  const points = weights.toReversed()
  const [picked, setPicked] = useState<string | null>(null)
  const time = (date: string) => Date.parse(date)
  const first = time(points[0].date)
  const span = time(points[points.length - 1].date) - first
  const kgs = points.map(({ kg }) => kg)
  const low = Math.min(...kgs)
  const high = Math.max(...kgs)
  // 조금 바뀐 것이 크게 바뀐 것처럼 보이지 않게, 세로 폭은 몸무게의 10%보다 좁히지 않는다.
  const range = Math.max((high - low) * 1.3, high * 0.1)
  const base = Math.max(0, (high + low) / 2 - range / 2)
  const step = tickStep(range)
  const ticks: number[] = []
  for (let n = Math.ceil(base / step); n * step <= base + range; n += 1) ticks.push(Math.round(n * step * 100) / 100)
  const x = (date: string) => left + 8 + (time(date) - first) / span * (right - left - 16)
  const y = (kg: number) => bottom - (kg - base) / range * (bottom - top)
  const active = points.find(({ id }) => id === picked) ?? points[points.length - 1]

  function pick(clientX: number, box: DOMRect) {
    const at = (clientX - box.left) / box.width * width
    setPicked(points.reduce((near, point) => Math.abs(x(point.date) - at) < Math.abs(x(near.date) - at) ? point : near).id)
  }

  return (
    <figure className={styles.chart}>
      <figcaption><strong>{active.kg}kg</strong> {formatDate(active.date)}</figcaption>
      <svg viewBox={`0 0 ${width} ${height}`} role="img"
        aria-label={`몸무게 변화: ${formatDate(points[0].date)} ${points[0].kg}kg에서 ${formatDate(weights[0].date)} ${weights[0].kg}kg`}
        onPointerMove={(event) => pick(event.clientX, event.currentTarget.getBoundingClientRect())}
        onPointerDown={(event) => pick(event.clientX, event.currentTarget.getBoundingClientRect())}
        onPointerLeave={(event) => { if (event.pointerType === 'mouse') setPicked(null) }}>
        {ticks.map((tick) => (
          <g key={tick}>
            <line className={styles.grid} x1={left} x2={right} y1={y(tick)} y2={y(tick)} />
            <text x={left - 6} y={y(tick) + 4} textAnchor="end">{tick}</text>
          </g>
        ))}
        <text x={left} y={height - 5}>{formatDate(points[0].date)}</text>
        <text x={right} y={height - 5} textAnchor="end">{formatDate(weights[0].date)}</text>
        <line className={styles.guide} x1={x(active.date)} x2={x(active.date)} y1={top} y2={bottom} />
        <polyline className={styles.line} points={points.map(({ date, kg }) => `${x(date)},${y(kg)}`).join(' ')} />
        {points.map((point) => (
          <circle key={point.id} className={styles.dot} cx={x(point.date)} cy={y(point.kg)} r={point === active ? 5.5 : 4} />
        ))}
      </svg>
    </figure>
  )
}
