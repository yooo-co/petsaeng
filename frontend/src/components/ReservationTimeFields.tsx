import { type ReservationTimes, reservationKinds } from '../api/reservations'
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

/**
 * 예약 시각 입력. 업종(category) 규칙에 따라 끝 시각 칸(호텔 체크아웃 등)을 보여 준다.
 * 날짜는 달력에서, 시각은 30분 단위 목록에서 고른다.
 */
export default function ReservationTimeFields({ category, times, onChange, minDate }: {
  category: string
  times: ReservationTimes
  onChange: (times: ReservationTimes) => void
  minDate?: string
}) {
  const kind = reservationKinds[category] ?? reservationKinds.hospital
  const set = (change: Partial<ReservationTimes>) => onChange({ ...times, ...change })
  const endRequired = kind.end === 'required'
  return (
    <>
      <fieldset className={styles.timeRow}>
        <legend>{kind.startLabel}</legend>
        <DateField label={`${kind.startLabel} 날짜`} min={minDate} value={times.startDate}
          onChange={(startDate) => set({ startDate })} />
        <TimeSelect label={`${kind.startLabel} 시각`} from="06:00" to="23:30" value={times.startTime}
          onChange={(startTime) => set({ startTime })} />
        <RequiredMark value={times.startDate && times.startTime} message={`${kind.startLabel} 날짜와 시각을 골라 주세요.`} />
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
