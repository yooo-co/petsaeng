import { localDate, visitCategory } from '../../api/petNotebook'
import type { Notebook, NotebookEntry, ScheduledReservation } from '../../api/petNotebook'

/** 수첩 목록의 한 줄: 직접 적은 기록·일정이거나, 펫생으로 잡아 확정된 예약 */
export type NotebookItem = { type: 'entry'; at: string; entry: NotebookEntry }
  | { type: 'reservation'; at: string; reservation: ScheduledReservation }

/** 병원이 방문 기록을 남긴 예약은 그 기록으로 대신한다(같은 방문이 두 줄로 보이지 않게). */
function unrecorded({ entries, reservations }: Notebook) {
  const recorded = new Set(entries.map((entry) => entry.reservationId).filter(Boolean))
  return reservations.filter(({ id }) => !recorded.has(id))
}

const entryItem = (entry: NotebookEntry): NotebookItem => ({ type: 'entry', at: entry.date, entry })
const reservationItem = (reservation: ScheduledReservation): NotebookItem =>
  ({ type: 'reservation', at: reservation.startsAt, reservation })

/**
 * 다가오는 일정: 아직 '했어요'를 누르지 않은 일정과 오늘부터의 확정 예약을 가까운 날짜부터. petId가 없으면 모든 반려동물.
 * 날짜가 지난 일정은 실제로 했는지 알 수 없어서 과거 이력에 넣지 않고 여기 맨 위에 남겨 둔다.
 */
export function upcomingItems(notebook: Notebook, petId = ''): NotebookItem[] {
  const today = localDate()
  return [
    ...notebook.entries.filter((entry) => entry.kind === 'schedule' && (!petId || entry.petId === petId))
      .map(entryItem),
    ...unrecorded(notebook).filter((item) => item.startsAt.slice(0, 10) >= today && (!petId || item.petId === petId))
      .map(reservationItem),
  ].sort((left, right) => left.at.localeCompare(right.at))
}

/** 과거 이력: 기록과 지난 확정 예약을 최근 것부터. petId가 없으면 모든 반려동물 */
export function pastItems(notebook: Notebook, petId = ''): NotebookItem[] {
  const today = localDate()
  return [
    ...notebook.entries.filter((entry) => entry.kind === 'record' && (!petId || entry.petId === petId))
      .map(entryItem),
    ...unrecorded(notebook).filter((item) => item.startsAt.slice(0, 10) < today && (!petId || item.petId === petId))
      .map(reservationItem),
  ].sort((left, right) => right.at.localeCompare(left.at))
}

/** 과거 이력의 분류 고르기에 쓰는 분류. 예약에는 분류가 없어서 업종과 예약 종류로 정한다. */
export function itemCategory(item: NotebookItem) {
  if (item.type === 'entry') return item.entry.category
  const { category, serviceName } = item.reservation
  if (category === 'hospital') return visitCategory(serviceName)
  return category === 'grooming' ? 'grooming' : 'other'
}

/**
 * 검색어가 날짜면 그 날짜인지. '12.23', '12/23', '12월 23일', '2026.12.23', '12월'처럼 여러 모양으로 찾을 수 있다.
 * 쓰는 도중에도 걸러지게 일은 앞자리만 맞아도 된다('12.2' → 2일, 20~29일).
 */
export function matchesDate(date: string, query: string) {
  const found = query.replace(/\s/g, '').match(/^(?:(\d{4})[.\-/년])?(\d{1,2})(?:([.\-/월])(\d{0,2})[.일]?)?$/)
  if (!found) return false
  const [, year, month, separator, day = ''] = found
  if (!year && !separator) return false
  const [dateYear, dateMonth, dateDay] = date.split('-').map(Number)
  return (!year || Number(year) === dateYear) && Number(month) === dateMonth
    && String(dateDay).startsWith(day.replace(/^0/, ''))
}
