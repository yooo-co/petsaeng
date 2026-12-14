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
  partner: boolean
}

export type PlaceResults = { places: Place[]; truncated: boolean }

export type Bounds = { swLat: number; swLng: number; neLat: number; neLng: number }

export async function searchPlaces(
  category: PlaceCategory,
  query: { bounds?: Bounds; keyword?: string },
  signal: AbortSignal,
): Promise<PlaceResults> {
  const params = new URLSearchParams({ category })
  if (query.bounds) {
    for (const [key, value] of Object.entries(query.bounds)) params.set(key, value.toFixed(6))
  }
  if (query.keyword) params.set('q', query.keyword)
  const response = await apiFetch(`/api/places?${params}`, { signal })
  if (!response.ok) throw new Error('업체를 불러올 수 없어요.')
  return response.json()
}
