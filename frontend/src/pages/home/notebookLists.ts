import { localDate } from '../../api/petNotebook'
import type { Notebook, NotebookEntry, ScheduledReservation } from '../../api/petNotebook'

export type UpcomingItem = { type: 'entry'; at: string; entry: NotebookEntry }
  | { type: 'reservation'; at: string; reservation: ScheduledReservation }

/** 다가오는 일정: 직접 적은 일정과 병원이 확정한 예약을 가까운 날짜부터. petId가 없으면 모든 반려동물 */
export function upcomingItems({ entries, reservations }: Notebook, petId = ''): UpcomingItem[] {
  const today = localDate()
  return [
    ...entries.filter((entry) => entry.kind === 'schedule' && entry.date >= today && (!petId || entry.petId === petId))
      .map((entry) => ({ type: 'entry' as const, at: entry.date, entry })),
    ...reservations.filter((reservation) => !petId || reservation.petId === petId)
      .map((reservation) => ({ type: 'reservation' as const, at: reservation.startsAt, reservation })),
  ].sort((left, right) => left.at.localeCompare(right.at))
}

/** 과거 이력: 기록과 지난 일정을 최근 것부터. petId가 없으면 모든 반려동물 */
export function pastEntries({ entries }: Notebook, petId = '') {
  const today = localDate()
  return entries.filter((entry) => (entry.kind === 'record' || entry.date < today) && (!petId || entry.petId === petId))
    .sort((left, right) => right.date.localeCompare(left.date))
}
