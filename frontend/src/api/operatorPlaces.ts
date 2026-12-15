import { apiFetch } from './http'
import type { PlaceHours, PlaceInfo } from './places'

export type OperatorPlace = {
  id: string
  name: string
  address: string | null
  operating: boolean
  /** 운영 정보가 없으면 null */
  verifiedOn: string | null
  source: PlaceInfo['source'] | null
}

export type OperatorPlaceDetail = {
  id: string
  name: string
  address: string | null
  phone: string | null
  operating: boolean
  info: PlaceInfo | null
}

export type PlaceInfoInput = {
  open24Hours: boolean
  nightCare: boolean
  emergency: boolean
  note: string | null
  hours: PlaceHours[]
  verifiedOn: string
}

const endpoint = '/api/operator/places'

/** 401·403은 화면이 따로 안내하도록 상태 코드를 그대로 알려 준다. */
export class OperatorRequestError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function failure(response: Response, fallback: string) {
  let message = fallback
  try {
    const body = await response.json()
    if (typeof body?.message === 'string' && body.message) message = body.message
  } catch { /* 본문이 없으면 기본 문구 */ }
  return new OperatorRequestError(response.status, message)
}

export async function searchOperatorPlaces(query: { q?: string; withInfo?: boolean }, signal: AbortSignal) {
  const params = new URLSearchParams()
  if (query.q) params.set('q', query.q)
  if (query.withInfo) params.set('withInfo', 'true')
  const response = await apiFetch(`${endpoint}?${params}`, { signal, cache: 'no-store' })
  if (!response.ok) throw await failure(response, '업체를 불러오지 못했어요.')
  return response.json() as Promise<OperatorPlace[]>
}

export async function getOperatorPlace(id: string, signal: AbortSignal) {
  const response = await apiFetch(`${endpoint}/${id}`, { signal, cache: 'no-store' })
  if (!response.ok) throw await failure(response, '업체 정보를 불러오지 못했어요.')
  return response.json() as Promise<OperatorPlaceDetail>
}

export async function savePlaceInfo(id: string, input: PlaceInfoInput) {
  const response = await apiFetch(`${endpoint}/${id}/info`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(input),
  })
  if (!response.ok) throw await failure(response, '저장하지 못했어요. 다시 시도해 주세요.')
  return response.json() as Promise<OperatorPlaceDetail>
}

export async function deletePlaceInfo(id: string) {
  const response = await apiFetch(`${endpoint}/${id}/info`, { method: 'DELETE' })
  if (!response.ok && response.status !== 404) throw await failure(response, '삭제하지 못했어요. 다시 시도해 주세요.')
}
