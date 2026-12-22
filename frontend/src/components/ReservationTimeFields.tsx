import { useEffect, useRef, useState } from 'react'
import {
  type Availability, type LoadAvailability, type ReservationTimes, type SlotState, reservationKinds,
} from '../api/reservations'
import DateField from './DateField'
import TimeSelect from './TimeSelect'
import styles from './ReservationForm.module.scss'

/** 비어 있으면 폼 제출을 막는 보이지 않는 칸. 달력·목록은 기본 입력 칸이 아니라 required를 쓸 수 없다. */
function RequiredMark({ value, message }: { value: string; message: string }) {
  return (
    <input className={styles.requiredMark} tabIndex={-1} aria-hidden="true" required value={value}
      onChange={() => {}} onInvalid={(event) => event.currentTarget.setCustomValidity(message)}
      onInput={(event) => event.currentTarget.setCustomValidity('')} />
  )
}

const shortTime = (time: string) => time.slice(0, 5)

/**
 * 예약 시각 입력. 업종(category) 규칙에 따라 끝 시각 칸(호텔 체크아웃 등)을 보여 준다.
 * 날짜는 달력에서, 시각은 목록에서 고른다.
 *
 * availability가 있으면(병원) 그날의 예약 칸을 불러와 마감·막은 시각을 고를 수 없게 한다.
 * - slots: 'only'(보호자) 운영시간 안의 칸만 보여 주고, 휴무 요일은 달력에서 막는다.
 * - slots: 'mark'(병원) 평소엔 보호자와 같은 운영시간 안의 칸만 보여 주고, '운영시간 밖 시간도 보기'를 켜면
 *   하루 전체 시각을 보여 준다(운영시간 밖에 받은 전화 예약 등을 넣을 수 있게). 지난 시각도 고를 수 있다.
 */
export default function ReservationTimeFields({ category, times, onChange, minDate, availability, slots = 'only' }: {
  category: string
  times: ReservationTimes
  onChange: (times: ReservationTimes) => void
  minDate?: string
  availability?: LoadAvailability
  slots?: 'only' | 'mark'
}) {
  const kind = reservationKinds[category] ?? reservationKinds.hospital
  const set = (change: Partial<ReservationTimes>) => onChange({ ...times, ...change })
  const endRequired = kind.end === 'required'

  const latest = useRef({ times, onChange })
  useEffect(() => {
    latest.current = { times, onChange }
  })
  const [loaded, setLoaded] = useState<{ date: string; data: Availability | null } | null>(null)
  const [openDays, setOpenDays] = useState<{ days: number[]; dates: string[] } | null>(null)
  const [showAll, setShowAll] = useState(false)
  // 운영시간 안의 칸만 보여 주는지(보호자는 늘, 병원은 '운영시간 밖 시간도 보기'를 끄면)
  const restrict = slots === 'only' || !showAll
  const restrictRef = useRef(restrict)
  useEffect(() => {
    restrictRef.current = restrict
  })
  // 병원은 지난 시각(방문 뒤에 기록하는 예약)도 넣을 수 있다.
  const usableState = (state: SlotState) => state === 'open' || (slots === 'mark' && state === 'past')

  useEffect(() => {
    if (!availability || !times.startDate) return
    const date = times.startDate
    const controller = new AbortController()
    availability(date, controller.signal).then((data) => {
      setLoaded({ date, data })
      setOpenDays({ days: data.openDays, dates: data.closedDates ?? [] })
      // 고른 시각이 그날 고를 수 없는 시각이면 비운다.
      const current = latest.current.times
      const chosen = data.slots.find((slot) => shortTime(slot.time) === current.startTime)
      const usable = chosen ? usableState(chosen.state) : !restrictRef.current
      if (current.startDate === date && current.startTime && !usable) {
        latest.current.onChange({ ...current, startTime: '' })
      }
    }).catch(() => {
      if (!controller.signal.aborted) setLoaded({ date, data: null })
    })
    return () => controller.abort()
    // usableState는 slots에서만 나온다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [availability, times.startDate, slots])

  // '운영시간 밖 시간도 보기'를 끄면 운영시간 밖에서 고른 시각은 비운다.
  const toggleShowAll = (on: boolean) => {
    setShowAll(on)
    const data = loaded?.date === times.startDate ? loaded?.data : null
    if (!on && data && times.startTime && !data.slots.some((slot) => shortTime(slot.time) === times.startTime)) {
      onChange({ ...times, startTime: '' })
    }
  }

  const ready = loaded?.date === times.startDate ? loaded : null
  const states = ready?.data
    ? Object.fromEntries(ready.data.slots
      // 병원은 지난 시각도 고를 수 있게 past 표시를 뺀다.
      .filter((slot) => slots === 'only' || slot.state !== 'past')
      .map((slot) => [shortTime(slot.time), slot.state])) as Record<string, SlotState>
    : undefined
  const only = restrict && ready?.data ? ready.data.slots.map((slot) => shortTime(slot.time)) : undefined
  const step = ready?.data?.slotMinutes ?? 30
  // ISO(월=1 … 일=7) → 달력(일=0 … 토=6)
  const closedWeekdays = restrict && openDays
    ? [0, 1, 2, 3, 4, 5, 6].filter((day) => !openDays.days.includes(day === 0 ? 7 : day)) : undefined
  const closedDates = restrict ? openDays?.dates : undefined
  const waiting = Boolean(availability && times.startDate && !ready)
  const noSlots = restrict && ready?.data && !ready.data.slots.some((slot) => usableState(slot.state))

  return (
    <>
      <fieldset className={styles.timeRow}>
        <legend>{kind.startLabel}</legend>
        <DateField label={`${kind.startLabel} 날짜`} min={minDate} value={times.startDate} closedWeekdays={closedWeekdays}
          closedDates={closedDates}
          onChange={(startDate) => set({ startDate })} />
        <TimeSelect label={`${kind.startLabel} 시각`} from="06:00" to="23:30" step={step} only={only} states={states}
          value={times.startTime} disabled={waiting}
          placeholder={waiting ? '시간 불러오는 중' : noSlots ? '예약 가능한 시간 없음' : '시각 선택'}
          onChange={(startTime) => set({ startTime })} />
        <RequiredMark value={times.startDate && times.startTime} message={`${kind.startLabel} 날짜와 시각을 골라 주세요.`} />
        {noSlots && (
          <p className={styles.slotNote}>
            이 날은 예약 가능한 시간이 없어요. 다른 날을 골라 주세요.
          </p>
        )}
        {slots === 'mark' && availability && (
          <label className={styles.outsideHours}>
            <input type="checkbox" checked={showAll} onChange={(event) => toggleShowAll(event.target.checked)} />
            운영시간 밖 시간도 보기
          </label>
        )}
        {ready && !ready.data && <p className={styles.slotNote}>예약 가능한 시간을 불러오지 못했어요.</p>}
      </fieldset>
      {kind.end !== 'none' && (
        <fieldset className={styles.timeRow}>
          <legend>{kind.endLabel}{kind.end === 'optional' && <small> (선택)</small>}</legend>
          <DateField label={`${kind.endLabel} 날짜`} min={times.startDate || minDate} value={times.endDate}
            onChange={(endDate) => set({ endDate })} />
          <TimeSelect label={`${kind.endLabel} 시각`} from="06:00" to="23:30" value={times.endTime}
            onChange={(endTime) => set({ endTime })} />
          {(endRequired || times.endDate || times.endTime) && (
            <RequiredMark value={times.endDate && times.endTime} message={`${kind.endLabel} 날짜와 시각을 골라 주세요.`} />
          )}
        </fieldset>
      )}
    </>
  )
}
