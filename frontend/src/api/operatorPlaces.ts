import { apiError, apiFetch } from './http'
import type { HolidayMode, PlaceHours, PlaceInfo } from './places'

type OperatorPlace = {
  id: string
  name: string
  address: string | null
  /** "서울특별시 강남구" */
  region: string | null
  operating: boolean
  /** 운영 정보가 없으면 null */
  verifiedOn: string | null
  source: PlaceInfo['source'] | null
  /** 공공데이터 목록에 없어 펫생이 직접 등록한 병원 */
  petsaeng: boolean
}

export type OperatorPlacePage = { places: OperatorPlace[]; total: number; page: number; pageSize: number }

export type OperatorPlaceQuery = {
  q: string
  region1: string
  region2: string
  /** ㄱ~ㅎ, etc(한글이 아닌 이름), 또는 '' */
  initial: string
  info: 'all' | 'with' | 'without'
  includeClosed: boolean
  sort: 'name' | 'verified'
  /** 펫생이 직접 등록한 병원만 */
  petsaengOnly: boolean
  page: number
}

export const initials = ['ㄱ', 'ㄴ', 'ㄷ', 'ㄹ', 'ㅁ', 'ㅂ', 'ㅅ', 'ㅇ', 'ㅈ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ']

export type OperatorPlaceDetail = {
  id: string
  name: string
  address: string | null
  phone: string | null
  operating: boolean
  /** 펫생이 직접 등록한 병원이면 공공데이터 병원과 합칠 수 있다 */
  petsaeng: boolean
  /** 이 병원과 연결된 승인 업체 */
  partnerName: string | null
  info: PlaceInfo | null
}

export type PlaceInfoInput = {
  open24Hours: boolean
  nightCare: boolean
  emergency: boolean
  note: string | null
  hours: PlaceHours[]
  verifiedOn: string
  holidayMode: HolidayMode
  holidayOpens: string | null
  holidayCloses: string | null
}

const endpoint = '/api/operator/places'

export async function searchOperatorPlaces(query: OperatorPlaceQuery, signal: AbortSignal) {
  const params = new URLSearchParams({ info: query.info, sort: query.sort, page: String(query.page) })
  if (query.q) params.set('q', query.q)
  if (query.region1) params.set('region1', query.region1)
  if (query.region2) params.set('region2', query.region2)
  if (query.initial) params.set('initial', query.initial)
  if (query.includeClosed) params.set('includeClosed', 'true')
  if (query.petsaengOnly) params.set('petsaengOnly', 'true')
  const response = await apiFetch(`${endpoint}?${params}`, { signal, cache: 'no-store' })
  if (!response.ok) throw await apiError(response, '업체를 불러오지 못했어요.')
  return response.json() as Promise<OperatorPlacePage>
}

export async function getOperatorPlace(id: string, signal: AbortSignal) {
  const response = await apiFetch(`${endpoint}/${id}`, { signal, cache: 'no-store' })
  if (!response.ok) throw await apiError(response, '업체 정보를 불러오지 못했어요.')
  return response.json() as Promise<OperatorPlaceDetail>
}

export async function savePlaceInfo(id: string, input: PlaceInfoInput) {
  const response = await apiFetch(`${endpoint}/${id}/info`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(input),
  })
  if (!response.ok) throw await apiError(response, '저장하지 못했어요. 다시 시도해 주세요.')
  return response.json() as Promise<OperatorPlaceDetail>
}

export async function deletePlaceInfo(id: string) {
  const response = await apiFetch(`${endpoint}/${id}/info`, { method: 'DELETE' })
  if (!response.ok && response.status !== 404) throw await apiError(response, '삭제하지 못했어요. 다시 시도해 주세요.')
}

/** 펫생이 직접 등록한 병원(from)을 공공데이터의 같은 병원(into)으로 합친다. 합친 병원을 돌려준다. */
export async function mergePlace(from: string, into: string) {
  const response = await apiFetch(`${endpoint}/${from}/merge`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ into }),
  })
  if (!response.ok) throw await apiError(response, '합치지 못했어요. 다시 시도해 주세요.')
  return response.json() as Promise<OperatorPlaceDetail>
}
