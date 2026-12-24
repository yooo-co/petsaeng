import { apiFetch } from './http'
import { notebookEndpoint, postNotebook } from './petNotebook'

/** 뺄 수 있는 항목. 건강에 필요한 기록은 늘 함께 넘어간다(서버 PetTransferController.OPTIONAL과 맞춘다). */
export const optionalItems = [
  { value: 'daily', label: '직접 적은 미용·기타 기록' },
  { value: 'care_other', label: '특이사항의 기타 메모' },
] as const

export type OptionalItem = typeof optionalItems[number]['value']

export type TransferState = {
  /** 아직 받지 않은 링크가 끝나는 때. 없으면 null */
  expiresAt: string | null
  family: number
  upcoming: number
}

/** 받는 사람이 수락하기 전에 보는 내용 */
export type TransferPreview = {
  name: string
  species: string
  breed: string | null
  sex: string | null
  birthDate: string | null
  health: number
  daily: number
  notes: number
  expiresAt: string
}

export const getTransfer = (petId: string, signal: AbortSignal) =>
  apiFetch(`${notebookEndpoint}/pets/${petId}/transfer`, { signal, cache: 'no-store' })

export const createTransfer = (petId: string, items: OptionalItem[]) =>
  postNotebook(`/pets/${petId}/transfer`, { items })

export const cancelTransfer = (petId: string) =>
  apiFetch(`${notebookEndpoint}/pets/${petId}/transfer`, { method: 'DELETE' })

export const previewTransfer = (token: string) => postNotebook('/transfers/preview', { token })

export const acceptTransfer = (token: string) => postNotebook('/transfers/accept', { token })
