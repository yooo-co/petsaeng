import { useRef, useState } from 'react'
import * as Popover from '@radix-ui/react-popover'
import { DayPicker } from '@daypicker/react'
import { ko } from '@daypicker/react/locale'
import { CalendarDays } from 'lucide-react'
import '@daypicker/react/style.css'
import styles from './DateField.module.scss'

type Props = {
  /** 'YYYY-MM-DD' 또는 빈 문자열 */
  value: string
  onChange: (value: string) => void
  /** 스크린리더가 읽을 이름 */
  label?: string
  placeholder?: string
  /** 고를 수 있는 가장 이른 날·늦은 날('YYYY-MM-DD') */
  min?: string
  max?: string
  /** 폼(FormData)으로 보낼 때의 이름. 숨은 칸으로 값이 같이 제출된다. */
  name?: string
  disabled?: boolean
  /** 고를 수 없는 요일(JS 기준 일=0 … 토=6). 예: 병원 휴무 요일 */
  closedWeekdays?: number[]
  /** 고를 수 없는 날('YYYY-MM-DD'). 예: 공휴일 휴진 */
  closedDates?: string[]
}

const weekdays = ['일', '월', '화', '수', '목', '금', '토']

function toDate(value?: string) {
  if (!value) return undefined
  const [year, month, day] = value.split('-').map(Number)
  return new Date(year, month - 1, day)
}

function toValue(date: Date) {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

function formatDateLabel(value: string) {
  const date = toDate(value)
  if (!date) return ''
  return `${date.getFullYear()}년 ${date.getMonth() + 1}월 ${date.getDate()}일 (${weekdays[date.getDay()]})`
}

/**
 * 날짜 고르기. 브라우저 기본 달력 대신 화면 디자인에 맞춘 달력(DayPicker)을 버튼 아래에 띄운다.
 * 모달(<dialog>) 안에서 열릴 때는 그 모달 안에 붙여 모달 뒤로 숨지 않게 한다.
 */
export default function DateField({ value, onChange, label, placeholder = '날짜 선택', min, max, name, disabled,
  closedWeekdays, closedDates }: Props) {
  const trigger = useRef<HTMLButtonElement>(null)
  const [open, setOpen] = useState(false)
  const [container, setContainer] = useState<HTMLElement | null>(null)
  const selected = toDate(value)
  const minDate = toDate(min)
  const maxDate = toDate(max)
  const blocked = [
    ...(minDate ? [{ before: minDate }] : []),
    ...(maxDate ? [{ after: maxDate }] : []),
    ...(closedWeekdays?.length ? [{ dayOfWeek: closedWeekdays }] : []),
    ...(closedDates ?? []).map((date) => toDate(date)!),
  ]

  return (
    <Popover.Root open={open} onOpenChange={(next) => {
      if (next) setContainer(trigger.current?.closest('dialog') ?? null)
      setOpen(next)
    }}>
      <Popover.Trigger ref={trigger} className={styles.trigger} aria-label={label} disabled={disabled}
        data-placeholder={value ? undefined : ''}>
        <span>{value ? formatDateLabel(value) : placeholder}</span>
        <CalendarDays size={16} aria-hidden="true" className={styles.icon} />
      </Popover.Trigger>
      {name && <input type="hidden" name={name} value={value} />}
      <Popover.Portal container={container ?? undefined}>
        <Popover.Content className={styles.content} align="start" sideOffset={6} collisionPadding={12}>
          <DayPicker mode="single" required locale={ko} selected={selected} defaultMonth={selected ?? minDate ?? maxDate}
            startMonth={minDate} endMonth={maxDate} disabled={blocked} showOutsideDays
            onSelect={(date) => {
              onChange(toValue(date))
              setOpen(false)
            }}
            formatters={{ formatCaption: (month) => `${month.getFullYear()}년 ${month.getMonth() + 1}월` }} />
        </Popover.Content>
      </Popover.Portal>
    </Popover.Root>
  )
}
