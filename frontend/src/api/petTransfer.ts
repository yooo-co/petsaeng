import { apiFetch } from './http'
import { notebookEndpoint, postNotebook } from './petNotebook'

/** 뺄 수 있는 항목. 건강에 필요한 기록은 늘 함께 넘어간다(서버 PetTransferController.OPTIONAL과 맞춘다). */
export const optionalItems = [
  { value: 'daily', label: '직접 적은 미용·기타 기록' },
  { value: 'care_other', label: '특이사항의 기타 메모' },
] as const

export type OptionalItem = typeof optionalItems[number]['value']

export type TransferState = {
  /** 아직 받지 않은 것이 끝나는 때. 없으면 null */
  expiresAt: string | null
  /** 회원에게 바로 보냈으면 받을 회원의 이메일. 링크면 null */
  email: string | null
  family: number
  upcoming: number
}

/** 나에게 바로 온 넘겨주기. 보낸 사람이 누구인지는 서버가 알려 주지 않는다. */
export type TransferOffer = { id: string; name: string; species: string }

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

/** 가입한 회원에게 바로 보낸다. 422: 가입하지 않은 이메일, 409: 내 이메일, 429: 하루 횟수를 넘김 */
export const sendTransfer = (petId: string, items: OptionalItem[], email: string) =>
  postNotebook(`/pets/${petId}/transfer/member`, { items, email })

export const cancelTransfer = (petId: string) =>
  apiFetch(`${notebookEndpoint}/pets/${petId}/transfer`, { method: 'DELETE' })

export const previewTransfer = (token: string) => postNotebook('/transfers/preview', { token })

export const acceptTransfer = (token: string) => postNotebook('/transfers/accept', { token })

const receivedEndpoint = `${notebookEndpoint}/transfers/received`

/** 나에게 바로 온 것들 */
export const getTransferOffers = (signal: AbortSignal) =>
  apiFetch(receivedEndpoint, { signal, cache: 'no-store' })

export const previewOffer = (id: string) =>
  apiFetch(`${receivedEndpoint}/${encodeURIComponent(id)}`, { cache: 'no-store' })

export const acceptOffer = (id: string) =>
  apiFetch(`${receivedEndpoint}/${encodeURIComponent(id)}/accept`, { method: 'POST' })

export const declineOffer = (id: string) =>
  apiFetch(`${receivedEndpoint}/${encodeURIComponent(id)}`, { method: 'DELETE' })
