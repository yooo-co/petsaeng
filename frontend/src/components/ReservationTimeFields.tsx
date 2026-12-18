import { type ReservationTimes, reservationKinds } from '../api/reservations'
import styles from './ReservationForm.module.scss'

/**
 * 예약 시각 입력. 업종(category) 규칙에 따라 끝 시각 칸(호텔 체크아웃 등)을 보여 준다.
 * 시각은 10분 단위로 고른다.
 */
export default function ReservationTimeFields({ category, times, onChange, minDate }: {
  category: string
  times: ReservationTimes
  onChange: (times: ReservationTimes) => void
  minDate?: string
}) {
  const kind = reservationKinds[category] ?? reservationKinds.hospital
  const set = (change: Partial<ReservationTimes>) => onChange({ ...times, ...change })
  return (
    <>
      <fieldset className={styles.timeRow}>
        <legend>{kind.startLabel}</legend>
        <input type="date" aria-label={`${kind.startLabel} 날짜`} required min={minDate} value={times.startDate}
          onChange={(event) => set({ startDate: event.target.value })} />
        <input type="time" aria-label={`${kind.startLabel} 시각`} required step={600} value={times.startTime}
          onChange={(event) => set({ startTime: event.target.value })} />
      </fieldset>
      {kind.end !== 'none' && (
        <fieldset className={styles.timeRow}>
          <legend>{kind.endLabel}{kind.end === 'optional' && <small> (선택)</small>}</legend>
          <input type="date" aria-label={`${kind.endLabel} 날짜`} required={kind.end === 'required'}
            min={times.startDate || minDate} value={times.endDate}
            onChange={(event) => set({ endDate: event.target.value })} />
          <input type="time" aria-label={`${kind.endLabel} 시각`} required={kind.end === 'required' || !!times.endDate}
            step={600} value={times.endTime} onChange={(event) => set({ endTime: event.target.value })} />
        </fieldset>
      )}
    </>
  )
}
