import { apiError, apiFetch } from './http'
import type { Place } from './places'
import type { PlaceInfoInput } from './operatorPlaces'

/** 업체 홈: 내가 신청해 승인받은 업체 */
export type MyBusiness = {
  businessNumber: string
  name: string
  categories: string[]
  representativeName: string
  openingDate: string
  contactPhone: string
  address: string
  /** 업체 찾기에 나오는 병원. 동물병원이 아니면 null(업체 찾기는 지금 병원만 보여 준다) */
  placeId: string | null
  /** 공공데이터 목록에 없어 펫생이 직접 등록한 병원 */
  petsaengPlace: boolean
  /** 지도 좌표가 있는지 */
  onMap: boolean
}

/** 로그인하지 않았으면 null */
export async function getMyBusinesses(signal: AbortSignal): Promise<MyBusiness[] | null> {
  const response = await apiFetch('/api/me/businesses', { signal, cache: 'no-store' })
  if (response.status === 401) return null
  if (!response.ok) throw await apiError(response, '업체 정보를 불러올 수 없어요.')
  return response.json()
}

/** 업체 찾기에 나오는 우리 병원(운영 정보 포함) */
export async function getMyPlace(businessNumber: string, signal: AbortSignal): Promise<Place> {
  const response = await apiFetch(`/api/me/businesses/${businessNumber}/place`, { signal, cache: 'no-store' })
  if (!response.ok) throw await apiError(response, '병원 정보를 불러올 수 없어요.')
  return response.json()
}

export async function saveMyPlaceInfo(businessNumber: string, input: PlaceInfoInput): Promise<Place> {
  const response = await apiFetch(`/api/me/businesses/${businessNumber}/place/info`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(input),
  })
  if (!response.ok) throw await apiError(response, '저장하지 못했어요. 다시 시도해 주세요.')
  return response.json()
}

/** 1234567890 → 123-45-67890 */
export function formatBusinessNumber(value: string) {
  return value.length === 10 ? `${value.slice(0, 3)}-${value.slice(3, 5)}-${value.slice(5)}` : value
}

export type ContactChange = { contactPhone: string; address: string; latitude: number | null; longitude: number | null }

/** 업체 전화번호·주소 바꾸기. 업체명·대표자·사업자번호는 심사받은 정보라 바꿀 수 없다. */
export async function changeBusinessContact(businessNumber: string, change: ContactChange): Promise<MyBusiness> {
  const response = await apiFetch(`/api/me/businesses/${businessNumber}/contact`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(change),
  })
  if (!response.ok) throw await apiError(response, '저장하지 못했어요. 다시 시도해 주세요.')
  return response.json()
}
