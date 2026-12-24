import { localDate } from '../../api/petNotebook'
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

/** 다가오는 일정: 오늘부터의 일정과 확정 예약을 가까운 날짜부터. petId가 없으면 모든 반려동물 */
export function upcomingItems(notebook: Notebook, petId = ''): NotebookItem[] {
  const today = localDate()
  return [
    ...notebook.entries.filter((entry) => entry.kind === 'schedule' && entry.date >= today && (!petId || entry.petId === petId))
      .map(entryItem),
    ...unrecorded(notebook).filter((item) => item.startsAt.slice(0, 10) >= today && (!petId || item.petId === petId))
      .map(reservationItem),
  ].sort((left, right) => left.at.localeCompare(right.at))
}

/** 과거 이력: 기록, 지난 일정, 지난 확정 예약을 최근 것부터. petId가 없으면 모든 반려동물 */
export function pastItems(notebook: Notebook, petId = ''): NotebookItem[] {
  const today = localDate()
  return [
    ...notebook.entries.filter((entry) => (entry.kind === 'record' || entry.date < today) && (!petId || entry.petId === petId))
      .map(entryItem),
    ...unrecorded(notebook).filter((item) => item.startsAt.slice(0, 10) < today && (!petId || item.petId === petId))
      .map(reservationItem),
  ].sort((left, right) => right.at.localeCompare(left.at))
}

/** 과거 이력의 분류 고르기에 쓰는 분류. 예약에는 분류가 없어서 업종과 예약 종류로 정한다. */
export function itemCategory(item: NotebookItem) {
  if (item.type === 'entry') return item.entry.category
  const { category, serviceName } = item.reservation
  if (category === 'hospital') return serviceName === '예방접종' ? 'vaccine' : 'medical'
  return category === 'grooming' ? 'grooming' : 'other'
}
