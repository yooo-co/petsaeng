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
  /** 운영 정보. 아직 아무도 확인하지 않았으면 null */
  info: PlaceInfo | null
}

/** day: ISO 요일(월=1 … 일=7). closes가 opens보다 이르거나 같으면 자정을 넘겨 닫는다. 시간은 "HH:mm" 또는 "HH:mm:ss". */
export type PlaceHours = {
  day: number
  opens: string
  closes: string
  breakStarts: string | null
  breakEnds: string | null
}

export type PlaceInfo = {
  open24Hours: boolean
  nightCare: boolean
  emergency: boolean
  note: string | null
  /** 문을 여는 요일만 있다. 없는 요일은 휴무 */
  hours: PlaceHours[]
  source: 'operator' | 'business'
  verifiedOn: string
  /** 지금(한국 시간) 영업 중인지. 공휴일 운영까지 반영한다 */
  openNow: boolean
  /** 공휴일 운영: open(평소대로), closed(휴진), hours(holidayOpens~holidayCloses만) */
  holidayMode: HolidayMode
  holidayOpens: string | null
  holidayCloses: string | null
  /** 오늘이 공휴일이면 그 이름(예: 기독탄신일) */
  todayHoliday: string | null
}

export type HolidayMode = 'open' | 'closed' | 'hours'

export const holidayModeLabels: Record<HolidayMode, string> = {
  open: '평소대로 진료', closed: '휴진', hours: '시간 따로',
}

/** "공휴일 휴진", "공휴일 10:00–14:00". 평소대로면 null */
export function formatHolidayRule(info: PlaceInfo) {
  if (info.holidayMode === 'closed') return '공휴일 휴진'
  if (info.holidayMode === 'hours' && info.holidayOpens && info.holidayCloses) {
    return `공휴일 ${shortTime(info.holidayOpens)}–${shortTime(info.holidayCloses)}`
  }
  return null
}

export const dayNames = ['', '월', '화', '수', '목', '금', '토', '일']

export const infoSourceLabels: Record<PlaceInfo['source'], string> = {
  operator: '운영자 확인',
  business: '업체 직접 입력',
}

export function shortTime(time: string) {
  return time.slice(0, 5)
}

/** "09:00–19:00 · 휴게 13:00–14:00", 자정을 넘기면 "18:00–다음 날 02:00" */
export function formatHours(hours: PlaceHours) {
  const overnight = shortTime(hours.closes) <= shortTime(hours.opens)
  const range = `${shortTime(hours.opens)}–${overnight ? '다음 날 ' : ''}${shortTime(hours.closes)}`
  return hours.breakStarts && hours.breakEnds
    ? `${range} · 휴게 ${shortTime(hours.breakStarts)}–${shortTime(hours.breakEnds)}`
    : range
}

/** 한국 시간 기준 오늘 요일(월=1 … 일=7) */
export function koreanToday() {
  const name = new Intl.DateTimeFormat('en-US', { timeZone: 'Asia/Seoul', weekday: 'short' }).format(new Date())
  return ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'].indexOf(name) + 1
}

export function todayHours(info: PlaceInfo) {
  // 오늘이 공휴일이면 공휴일 운영을 먼저 알린다.
  if (info.todayHoliday && info.holidayMode === 'closed') return `오늘 ${info.todayHoliday} 휴진`
  if (info.todayHoliday && info.holidayMode === 'hours' && info.holidayOpens && info.holidayCloses) {
    return `오늘 ${info.todayHoliday} ${shortTime(info.holidayOpens)}–${shortTime(info.holidayCloses)}`
  }
  if (info.open24Hours) return '24시간 운영'
  const today = info.hours.find((hours) => hours.day === koreanToday())
  return today ? `오늘 ${formatHours(today)}` : '오늘 휴무'
}

export function formatVerifiedOn(date: string) {
  const [year, month, day] = date.split('-').map(Number)
  return `${year}. ${month}. ${day}.`
}

export type InfoFilters = { openNow: boolean; open24Hours: boolean; nightCare: boolean; emergency: boolean }

export const noInfoFilters: InfoFilters = { openNow: false, open24Hours: false, nightCare: false, emergency: false }

export const infoFilterLabels: [keyof InfoFilters, string][] = [
  ['openNow', '지금 영업 중'],
  ['open24Hours', '24시간'],
  ['nightCare', '야간 진료'],
  ['emergency', '응급 진료'],
]

export type PlaceResults = { places: Place[]; truncated: boolean }

export type Bounds = { swLat: number; swLng: number; neLat: number; neLng: number }

export type Nearby = { lat: number; lng: number; radius: number }

export type PlaceQuery = {
  bounds?: Bounds
  keyword?: string
  region1?: string
  region2?: string
  near?: Nearby
  filters?: InfoFilters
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
  for (const [key, on] of Object.entries(query.filters ?? {})) {
    if (on) params.set(key, 'true')
  }
  const response = await apiFetch(`/api/places?${params}`, { signal })
  if (!response.ok) throw new Error('업체를 불러올 수 없어요.')
  return response.json()
}
