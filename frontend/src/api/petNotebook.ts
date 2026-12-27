import { apiFetch } from './http'
import type { PetWeight } from './petWeights'

export const notebookEndpoint = '/api/pet-notebook'

export const speciesLabels: Record<string, string> = {
  dog: '강아지', cat: '고양이', other: '기타',
}

export const categoryLabels: Record<string, string> = {
  medical: '진료', checkup: '건강검진', vaccine: '예방접종', medication: '투약', grooming: '미용', other: '기타',
}

/** 병원 예약 종류에 맞는 기록 분류 */
export function visitCategory(serviceName: string | null) {
  return serviceName === '예방접종' ? 'vaccine' : serviceName === '건강검진' ? 'checkup' : 'medical'
}

export const sexLabels: Record<string, string> = { male: '수컷', female: '암컷' }

export const neuterLabels = { yes: '중성화', no: '미중성화', unknown: '확인 필요' }

export function neuterOption(neutered: boolean | null) {
  if (neutered === null) return 'unknown'
  return neutered ? 'yes' : 'no'
}

export function parseNeutered(value: FormDataEntryValue | null) {
  return value === 'yes' ? true : value === 'no' ? false : null
}

export type RegistryAnimal = {
  name: string | null
  birthDate: string | null
  sex: string | null
  species: string | null
  breed: string | null
  neutered: boolean | null
}

/** 특이사항 종류. 화면에 보이는 순서와 같다(서버 CareNotes.LABELS와 맞춘다). */
export const careNoteKinds = [
  { value: 'allergy', label: '알레르기', example: '예: 닭고기를 먹으면 귀를 많이 긁어요' },
  { value: 'health', label: '질병·약', example: '예: 심장약을 아침저녁으로 먹어요' },
  { value: 'behavior', label: '성격·주의', example: '예: 낯선 사람이 만지면 놀라요' },
  { value: 'other', label: '기타', example: '예: 간식은 잘게 잘라 주세요' },
] as const

export type CareNoteKind = typeof careNoteKinds[number]['value']

export type CareNote = { id: string; petId: string; category: CareNoteKind; content: string }

export type Pet = {
  id: string
  name: string
  species: string
  birthDate: string | null
  owned: boolean
  registrationNumber: string | null
  photoVersion: string | null
  careNotes: CareNote[]
  /** 최근 것부터 */
  weights: PetWeight[]
  canManagePet: boolean
  sex: string | null
  breed: string | null
  neutered: boolean | null
}

export type NotebookEntry = {
  id: string
  petId: string
  kind: 'record' | 'schedule'
  category: string
  title: string
  notes: string
  date: string
  /** 아래는 병원이 보낸 방문 기록에만 있다 */
  reservationId?: string | null
  /** 기록을 남긴 병원 이름. 있으면 보호자는 고치거나 지울 수 없다 */
  writtenBy?: string | null
  writtenAt?: string | null
  /** 집에서 주의할 점 */
  careGuide?: string | null
}

/** 다가오는 일정과 과거 이력에 함께 보여 주는 확정 예약. 시각은 한국 시간 "2026-12-20T10:30:00" */
export type ScheduledReservation = {
  id: string
  /** 반려동물을 골라 예약했으면 그 id, 이름만 적었으면 null */
  petId: string | null
  petName: string | null
  businessName: string
  placeId: string | null
  category: string
  serviceName: string | null
  startsAt: string
  endsAt: string | null
}

export type Notebook = { pets: Pet[]; entries: NotebookEntry[]; reservations: ScheduledReservation[] }

export function petPhotoUrl(pet: Pet) {
  return pet.photoVersion ? `${notebookEndpoint}/pets/${pet.id}/photo?v=${pet.photoVersion}` : null
}

export function postNotebook(path: string, data: object) {
  return apiFetch(notebookEndpoint + path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  })
}

/** 기록·일정을 고친다(종류와 반려동물은 그대로). */
export function updateEntry(id: string, data: object) {
  return apiFetch(`${notebookEndpoint}/entries/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  })
}

/** '했어요': 오늘이거나 지난 일정을 기록으로 바꾼다. */
export function completeEntry(id: string) {
  return apiFetch(`${notebookEndpoint}/entries/${id}/complete`, { method: 'POST' })
}

export function deleteEntry(id: string) {
  return apiFetch(`${notebookEndpoint}/entries/${id}`, { method: 'DELETE' })
}

/** 특이사항을 고친다. */
export function updateCareNote(id: string, data: object) {
  return apiFetch(`${notebookEndpoint}/care-notes/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  })
}

export function deleteCareNote(id: string) {
  return apiFetch(`${notebookEndpoint}/care-notes/${id}`, { method: 'DELETE' })
}

export function localDate() {
  const today = new Date()
  const pad = (part: number) => String(part).padStart(2, '0')
  return `${today.getFullYear()}-${pad(today.getMonth() + 1)}-${pad(today.getDate())}`
}

/** date("2026-12-24")에서 며칠 뒤인지 더한 날짜 */
export function addDays(date: string, days: number) {
  const [year, month, day] = date.split('-').map(Number)
  return new Date(Date.UTC(year, month - 1, day + days)).toISOString().slice(0, 10)
}

export function formatDate(date: string) {
  return date.split('-').map(Number).join('. ')
}

/** 로그인해야 열 수 있는 링크: 가족 초대, 기록 넘겨받기. 주소의 토큰은 서버에 남지 않게 # 뒤에 둔다. */
const linkPages = ['family-invite', 'pet-transfer']
const pendingLinkKey = 'pet-lifecycle.pending-link'

export const isLinkPage = (next: string | null) => !!next && linkPages.includes(next)

/** 로그인이나 가입을 마치면 돌아갈 수 있게 링크를 기억한다. */
export function rememberLink(next: string | null, hash: string) {
  if (isLinkPage(next) && /^#[0-9a-f-]{36}$/.test(hash)) sessionStorage.setItem(pendingLinkKey, `/${next}${hash}`)
}

export function takeLinkPath() {
  const path = sessionStorage.getItem(pendingLinkKey)
  sessionStorage.removeItem(pendingLinkKey)
  return path && /^\/[a-z-]+#[0-9a-f-]{36}$/.test(path) ? path : null
}

/** 드롭다운(components/Select)에 넣는 목록 */
export const categoryOptions = Object.entries(categoryLabels).map(([value, label]) => ({ value, label }))
export const neuterOptions = Object.entries(neuterLabels).map(([value, label]) => ({ value, label }))
