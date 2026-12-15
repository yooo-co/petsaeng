import { apiFetch } from './http'

export type PlaceCategory = 'hospital' | 'grooming' | 'hotel' | 'daycare'

/** 업종을 늘릴 때는 여기서 enabled만 켜면 된다. 백엔드 places.category와 이름이 같다. */
export const placeCategories: { id: PlaceCategory; label: string; enabled: boolean }[] = [
  { id: 'hospital', label: '동물병원', enabled: true },
  { id: 'grooming', label: '미용실', enabled: false },
  { id: 'hotel', label: '호텔', enabled: false },
  { id: 'daycare', label: '유치원', enabled: false },
]

export type Place = {
  id: string
  category: PlaceCategory
  name: string
  roadAddress: string | null
  lotAddress: string | null
  phone: string | null
  latitude: number | null
  longitude: number | null
  region1: string | null
  region2: string | null
  partner: boolean
  /** 내 주변으로 찾았을 때만 온다 */
  distanceMeters: number | null
}

export type PlaceResults = { places: Place[]; truncated: boolean }

export type Bounds = { swLat: number; swLng: number; neLat: number; neLng: number }

export type Nearby = { lat: number; lng: number; radius: number }

export type PlaceQuery = {
  bounds?: Bounds
  keyword?: string
  region1?: string
  region2?: string
  near?: Nearby
}

export type Province = { name: string; places: number; districts: { name: string; places: number }[] }

export async function getRegions(category: PlaceCategory, signal: AbortSignal): Promise<Province[]> {
  const response = await apiFetch(`/api/places/regions?category=${category}`, { signal })
  if (!response.ok) throw new Error('지역 목록을 불러올 수 없어요.')
  return response.json()
}

export function formatDistance(meters: number) {
  if (meters < 1000) return `${Math.round(meters / 10) * 10}m`
  return `${Number((meters / 1000).toFixed(1))}km`
}

export async function searchPlaces(
  category: PlaceCategory,
  query: PlaceQuery,
  signal: AbortSignal,
): Promise<PlaceResults> {
  const params = new URLSearchParams({ category })
  if (query.bounds) {
    for (const [key, value] of Object.entries(query.bounds)) params.set(key, value.toFixed(6))
  }
  if (query.keyword) params.set('q', query.keyword)
  if (query.region1) params.set('region1', query.region1)
  if (query.region2) params.set('region2', query.region2)
  if (query.near) {
    params.set('lat', query.near.lat.toFixed(6))
    params.set('lng', query.near.lng.toFixed(6))
    params.set('radius', String(query.near.radius))
  }
  const response = await apiFetch(`/api/places?${params}`, { signal })
  if (!response.ok) throw new Error('업체를 불러올 수 없어요.')
  return response.json()
}
