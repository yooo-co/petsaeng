import Select from './Select'

type Props = {
  /** 'HH:MM' 또는 빈 문자열 */
  value: string
  onChange: (value: string) => void
  label?: string
  placeholder?: string
  /** 목록의 처음·끝 시각('HH:MM')과 간격(분) */
  from?: string
  to?: string
  step?: number
  disabled?: boolean
}

const minutesOf = (time: string) => {
  const [hour, minute] = time.split(':').map(Number)
  return hour * 60 + minute
}

const toTime = (minutes: number) =>
  `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`

/** '14:30' → '오후 2:30' */
function formatTimeLabel(time: string) {
  const minutes = minutesOf(time)
  const hour = Math.floor(minutes / 60)
  const half = hour < 12 ? '오전' : '오후'
  const shown = hour % 12 === 0 ? 12 : hour % 12
  return `${half} ${shown}:${String(minutes % 60).padStart(2, '0')}`
}

/**
 * 시각 고르기. 브라우저 기본 시간 칸은 오전·오후를 바꾸기 어렵고 목록도 뜨지 않아서,
 * "오전 10:00"처럼 읽히는 목록에서 고르게 한다. 목록에 없는 기존 값도 그대로 보여 준다.
 */
export default function TimeSelect({ value, onChange, label, placeholder = '시각 선택',
  from = '00:00', to = '23:30', step = 30, disabled }: Props) {
  const times: string[] = []
  for (let minutes = minutesOf(from); minutes <= minutesOf(to); minutes += step) times.push(toTime(minutes))
  if (value && !times.includes(value)) {
    times.push(value)
    times.sort((a, b) => minutesOf(a) - minutesOf(b))
  }
  return (
    <Select label={label} placeholder={placeholder} value={value} onChange={onChange} disabled={disabled}
      options={times.map((time) => ({ value: time, label: formatTimeLabel(time) }))} />
  )
}
