import { apiError, apiFetch } from './http'
import type { Reservation } from './reservations'

/** 병원이 다녀간 예약에 남기는 방문 기록. 보호자 수첩의 기록으로 저장된다. */
export type VisitRecord = {
  id: string
  category: string
  title: string
  notes: string
  /** 집에서 주의할 점 */
  careGuide: string | null
  date: string
}

export type VisitRecordInput = Pick<VisitRecord, 'category' | 'title' | 'notes' | 'careGuide'>

const path = ({ businessNumber, id }: Reservation) => `/api/me/businesses/${businessNumber}/reservations/${id}/records`

export async function listVisitRecords(reservation: Reservation, signal: AbortSignal): Promise<VisitRecord[]> {
  const response = await apiFetch(path(reservation), { signal, cache: 'no-store' })
  if (!response.ok) throw await apiError(response, '보낸 기록을 불러오지 못했어요.')
  return response.json()
}

/** recordId가 있으면 고치고, 없으면 새로 보낸다. 이 예약에 보낸 기록 전체를 돌려받는다. */
export async function sendVisitRecord(reservation: Reservation, input: VisitRecordInput, recordId?: string):
  Promise<VisitRecord[]> {
  const response = await apiFetch(recordId ? `${path(reservation)}/${recordId}` : path(reservation), {
    method: recordId ? 'PUT' : 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(input),
  })
  if (!response.ok) throw await apiError(response, '기록을 보내지 못했어요. 다시 시도해 주세요.')
  return response.json()
}
