import { formatDate, localDate } from '../../api/petNotebook'
import styles from './PetNotebook.module.scss'

const weekdays = ['일', '월', '화', '수', '목', '금', '토']

/** date("2026-12-24")에서 며칠 뒤인지 더한 날짜 */
function addDays(date: string, days: number) {
  const [year, month, day] = date.split('-').map(Number)
  return new Date(Date.UTC(year, month - 1, day + days)).toISOString().slice(0, 10)
}

/**
 * 수첩 목록의 날짜. 넓은 화면은 '2026. 12. 24', 휴대폰은 달력처럼 '12.24'와 요일(어제·오늘·내일)로 좁게 보여 준다.
 * 휴대폰에서 빠지는 연도는 NotebookList가 해가 바뀌는 곳에 한 번 보여 준다.
 */
export default function EntryDate({ date }: { date: string }) {
  const today = localDate()
  const [, month, day] = date.split('-').map(Number)
  const weekday = weekdays[new Date(`${date}T00:00:00Z`).getUTCDay()]
  return (
    <time dateTime={date} data-today={date === today || undefined}>
      <span className={styles.fullDate}>{formatDate(date)}</span>
      <span className={styles.shortDate} aria-hidden="true">
        <b>{month}.{day}</b>
        <small>{date === today ? '오늘' : date === addDays(today, 1) ? '내일'
          : date === addDays(today, -1) ? '어제' : weekday}</small>
      </span>
    </time>
  )
}
