import { careNoteKinds, categoryLabels } from './petNotebook'
import type { Notebook } from './petNotebook'
import { apiError, apiFetch } from './http'
import type { Reservation } from './reservations'

/**
 * 예약한 업체에 보여 줄 수 있는 반려동물 정보(서버 PetSharing.ITEMS와 맞춘다).
 * basic: 병원 진료에 필요해 처음부터 골라 두는 항목(서버 ShareRangeController의 처음 값과 같다). 나머지는 보호자가 켜야 보인다.
 */
export const shareItems = [
  { value: 'profile', label: '기본 정보', basic: true },
  { value: 'weight', label: '최근 몸무게', basic: true },
  { value: 'allergy', label: '알레르기', basic: true },
  { value: 'health', label: '질병·약', basic: true },
  { value: 'behavior', label: '성격·주의', basic: true },
  { value: 'vaccine', label: '예방접종 기록', basic: true },
  { value: 'medical', label: '진료·건강검진·투약 기록', basic: false },
  { value: 'daily', label: '미용·기타 기록', basic: false },
  { value: 'care_other', label: '기타 특이사항', basic: false },
  { value: 'registration', label: '등록번호', basic: false },
] as const

export type ShareItem = typeof shareItems[number]['value']

export const basicShareItems: ShareItem[] = shareItems.filter((item) => item.basic).map((item) => item.value)

/** 항목마다 수첩에 적힌 개수. 비어 있는 항목을 미리 알 수 있게 한다. 개수로 세지 않는 항목은 없다. */
export function shareCounts(notebook: Notebook, petId: string): Partial<Record<ShareItem, number>> {
  const pet = notebook.pets.find(({ id }) => id === petId)
  const notes = pet?.careNotes ?? []
  const noteCount = (kind: string) => notes.filter((note) => note.category === kind).length
  const recordCount = (...categories: string[]) => notebook.entries.filter((entry) =>
    entry.petId === petId && entry.kind === 'record' && categories.includes(entry.category)).length
  return {
    // 가장 최근 것만 보여 주므로 개수 대신 없을 때만 알린다.
    ...(!pet?.weights?.length && { weight: 0 }),
    allergy: noteCount('allergy'), health: noteCount('health'), behavior: noteCount('behavior'),
    care_other: noteCount('other'), vaccine: recordCount('vaccine'),
    medical: recordCount('medical', 'checkup', 'medication'), daily: recordCount('grooming', 'other'),
  }
}

export const shareItemLabels = (items: ShareItem[]) =>
  shareItems.filter((item) => items.includes(item.value)).map((item) => item.label).join(', ')

/** 업종마다 정해 둔 범위(설정 > 정보 공유). 예약할 때 처음 값으로 쓴다. */
export type ShareRanges = Record<string, ShareItem[]>

const rangesPath = '/api/me/share-ranges'

export async function getShareRanges(signal: AbortSignal): Promise<ShareRanges> {
  const response = await apiFetch(rangesPath, { signal, cache: 'no-store' })
  if (!response.ok) throw await apiError(response, '정해 둔 범위를 불러오지 못했어요.')
  return response.json()
}

export async function saveShareRange(category: string, items: ShareItem[]): Promise<ShareRanges> {
  const response = await apiFetch(`${rangesPath}/${category}`, {
    method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ items }),
  })
  if (!response.ok) throw await apiError(response, '저장하지 못했어요. 다시 시도해 주세요.')
  return response.json()
}

/** 이 예약에서 업체에 보여 줄 항목을 바꾼다. 빈 목록이면 더는 보여 주지 않는다. */
export async function updateSharing(reservationId: string, items: ShareItem[]): Promise<Reservation> {
  const response = await apiFetch(`/api/me/reservations/${reservationId}/sharing`, {
    method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ items }),
  })
  if (!response.ok) throw await apiError(response, '바꾸지 못했어요. 다시 시도해 주세요.')
  return response.json()
}

/** 업체가 보는 반려동물 정보. 보호자가 고르지 않은 값은 null이거나 빈 목록이다. */
export type SharedPet = {
  items: ShareItem[]
  /** 볼 수 있는 마지막 날 */
  until: string | null
  name: string
  species: string
  breed: string | null
  ageMonths: number | null
  birthDate: string | null
  sex: string | null
  neutered: boolean | null
  photo: boolean
  registrationNumber: string | null
  /** 가장 최근에 잰 몸무게 */
  weight?: { kg: number; date: string } | null
  careNotes: { category: string; content: string }[]
  /** byBusiness: 병원이 남긴 기록(어느 병원인지는 오지 않는다) */
  records: { category: string; title: string; notes: string; date: string; careGuide: string | null; byBusiness: boolean }[]
}

const sharedPetPath = (reservation: Pick<Reservation, 'id' | 'businessNumber'>) =>
  `/api/me/businesses/${reservation.businessNumber}/reservations/${reservation.id}/pet`

export async function getSharedPet(reservation: Reservation, signal: AbortSignal): Promise<SharedPet> {
  const response = await apiFetch(sharedPetPath(reservation), { signal, cache: 'no-store' })
  if (!response.ok) throw await apiError(response, '반려동물 정보를 불러오지 못했어요.')
  return response.json()
}

export const sharedPetPhotoUrl = (reservation: Reservation) => `${sharedPetPath(reservation)}/photo`

export const careNoteLabel = (category: string) =>
  careNoteKinds.find((kind) => kind.value === category)?.label ?? '기타'

export const recordLabel = (category: string) => categoryLabels[category] ?? '기타'

/** 100 → "만 8세", 5 → "5개월" */
export function formatAge(months: number) {
  return months >= 12 ? `만 ${Math.floor(months / 12)}세` : `${months}개월`
}
