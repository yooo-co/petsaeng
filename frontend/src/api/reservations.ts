import { apiError, apiFetch } from './http'
import type { ShareItem } from './petSharing'

type ReservationStatus = 'requested' | 'confirmed' | 'declined' | 'canceled'
export type ReservationSource = 'petsaeng' | 'phone' | 'naver' | 'kakao' | 'walk_in' | 'other'

/** 예약 한 건. 시각은 한국 시간 "2026-12-20T10:30:00" */
export type Reservation = {
  id: string
  businessNumber: string
  businessName: string
  /** 업체 찾기의 업체(병원). 없으면 null */
  placeId: string | null
  category: string
  source: ReservationSource
  status: ReservationStatus
  startsAt: string
  endsAt: string | null
  serviceName: string | null
  customerName: string
  customerPhone: string | null
  petId: string | null
  petName: string | null
  requestNote: string | null
  businessNote: string | null
  canceledBy: 'guardian' | 'business' | null
  /** 마지막으로 시각을 바꾼 쪽. 바꾼 적 없으면 null */
  changedBy: 'guardian' | 'business' | null
  /** 마지막으로 바꾸기 전 시각 */
  previousStartsAt: string | null
  previousEndsAt: string | null
  createdAt: string
  /** 반려동물 종(api/species.ts의 code) */
  petSpecies: string
  /** 종이 other일 때 적은 이름 */
  petSpeciesNote: string | null
  /** 보호자가 병원에 전화할 번호 */
  businessPhone: string | null
  /** 보호자가 업체에 보여 주기로 한 반려동물 정보. 없으면 빈 목록 */
  sharedItems: ShareItem[]
  /** 업체가 지금 반려동물 정보를 볼 수 있는지. waiting: 보호자가 동의했고 확정되면 보인다 */
  petInfo: 'none' | 'waiting' | 'full'
  /** 확정되면 볼 수 있는 마지막 날 'YYYY-MM-DD' */
  petInfoUntil: string | null
  /** 업체가 지금 방문 기록을 보내거나 고칠 수 있는지(펫생 예약, 방문하고 30일까지) */
  canRecord: boolean
  /** 업체가 이 예약에 보낸 방문 기록 수 */
  visitRecords: number
}

const statusLabels: Record<ReservationStatus, string> = {
  requested: '확인 중',
  confirmed: '확정',
  declined: '거절',
  canceled: '취소',
}

/**
 * 화면에 보일 상태. 확정되지 않은 채 시각이 지난 요청은 누가 답하지 않았는지, 취소는 누가 했는지 붙인다.
 * by: 보는 쪽(보호자 화면이면 guardian). 상대가 취소한 경우만 누가 했는지 밝힌다.
 */
export function statusLabel(reservation: Reservation, by: 'guardian' | 'business', now = koreanNow()) {
  if (isExpired(reservation, now)) {
    if (unansweredBy(reservation) === 'business') return '병원 응답 없음'
    return by === 'guardian' ? '내 응답 없음' : '보호자 응답 없음'
  }
  if (isProposal(reservation)) return by === 'guardian' ? '답변 필요' : '보호자 확인 중'
  // 보호자가 바꾼 시각을 병원이 다시 확인할 차례. 병원 화면에서는 '확인 중' 대신 이것 하나만 보인다.
  if (by === 'business' && reservation.status === 'requested' && reservation.changedBy === 'guardian') return '변경 요청'
  if (reservation.status === 'canceled' && reservation.canceledBy && reservation.canceledBy !== by) {
    return reservation.canceledBy === 'guardian' ? '보호자 취소' : '병원 취소'
  }
  return statusLabels[reservation.status]
}

/** 병원이 시각을 바꿔 보호자 수락을 기다리는 예약(수락하면 확정) */
export function isProposal(reservation: Reservation) {
  return reservation.status === 'requested' && reservation.changedBy === 'business'
}

/** 병원이 거절하거나 취소했는데 그 시각이 아직 오지 않은 예약(보호자가 다시 예약해야 한다) */
export function isRefused(reservation: Reservation, now = koreanNow()) {
  return reservation.startsAt >= now && (reservation.status === 'declined'
    || reservation.status === 'canceled' && reservation.canceledBy === 'business')
}

/** 응답 없이 시각이 지난 요청 */
export function isExpired(reservation: Reservation, now = koreanNow()) {
  return reservation.status === 'requested' && reservation.startsAt <= now
}

/** 응답 없이 지난 요청에서 답할 차례였던 쪽. 병원이 시각을 제안했으면 보호자, 아니면 병원 */
export function unansweredBy(reservation: Reservation): 'guardian' | 'business' {
  return reservation.changedBy === 'business' ? 'guardian' : 'business'
}

/** 확정되지 않은 채 지난 예약을 보호자에게 알리는 날수 */
const lapsedNoticeDays = 7

/** 응답 없이 지난 지 며칠 안 된 예약(보호자에게 확정되지 않았다고 알리고 다시 예약하게 한다) */
export function isLapsed(reservation: Reservation, now = koreanNow()) {
  return isExpired(reservation, now) && reservation.startsAt.slice(0, 10) >= koreanDate(-lapsedNoticeDays)
}

export const sourceLabels: Record<ReservationSource, string> = {
  petsaeng: '펫생',
  phone: '전화',
  naver: '네이버',
  kakao: '카카오',
  walk_in: '방문',
  other: '기타',
}

/** 업체가 직접 추가할 때 고르는 경로(펫생 예약은 보호자가 요청한다) */
export const manualSources: ReservationSource[] = ['phone', 'naver', 'kakao', 'walk_in', 'other']

/**
 * 업종별 예약 입력 규칙. 백엔드 ReservationKind와 같다. 업종을 늘릴 때는 여기와 백엔드에 한 줄씩 더한다.
 * end: none(끝 시각 없음), optional, required(호텔 체크아웃)
 */
export const reservationKinds: Record<string, {
  startLabel: string
  end: 'none' | 'optional' | 'required'
  endLabel: string
  service: boolean
  /** 고를 수 있는 예약 종류. 있으면 이 중에서 고른다(백엔드 ReservationKind와 같게) */
  serviceChoices?: string[]
  servicePlaceholder: string
  notePlaceholder: string
}> = {
  hospital: { startLabel: '방문 시각', end: 'none', endLabel: '', service: true,
    serviceChoices: ['진료', '건강검진', '예방접종'], servicePlaceholder: '',
    notePlaceholder: '예: 며칠째 밥을 잘 안 먹어요' },
  grooming: { startLabel: '방문 시각', end: 'optional', endLabel: '끝나는 시각', service: true,
    servicePlaceholder: '예: 목욕, 전체 미용', notePlaceholder: '예: 피부가 예민해요' },
  daycare: { startLabel: '등원 시각', end: 'optional', endLabel: '하원 시각', service: true,
    servicePlaceholder: '예: 종일반', notePlaceholder: '예: 다른 강아지와 처음 지내요' },
  hotel: { startLabel: '체크인', end: 'required', endLabel: '체크아웃', service: true,
    servicePlaceholder: '예: 2박, 스탠다드룸', notePlaceholder: '예: 사료는 챙겨 갈게요' },
}

export type ReservationTimes = { startDate: string; startTime: string; endDate: string; endTime: string }

/** 날짜·시각 칸 값을 서버에 보낼 "2026-12-20T10:30"으로 바꾼다. 끝 칸이 비어 있으면 null */
export function toDateTimes(times: ReservationTimes) {
  return {
    startsAt: `${times.startDate}T${times.startTime}`,
    endsAt: times.endDate && times.endTime ? `${times.endDate}T${times.endTime}` : null,
  }
}

const weekdays = ['일', '월', '화', '수', '목', '금', '토']

/** "12월 20일 (토) 오전 10:30" */
export function formatDateTime(value: string) {
  const [date, time = '00:00'] = value.split('T')
  const [year, month, day] = date.split('-').map(Number)
  const weekday = weekdays[new Date(year, month - 1, day).getDay()]
  const [hour, minute] = time.split(':').map(Number)
  const half = hour < 12 ? '오전' : '오후'
  const shown = hour % 12 === 0 ? 12 : hour % 12
  return `${month}월 ${day}일 (${weekday}) ${half} ${shown}:${String(minute).padStart(2, '0')}`
}

/** "오전 10:30" */
export function formatTime(value: string) {
  const formatted = formatDateTime(value)
  return formatted.slice(formatted.indexOf(')') + 2)
}

/** 시작~끝. 끝이 같은 날이면 시각만 붙인다. */
export function formatPeriod(reservation: Pick<Reservation, 'startsAt' | 'endsAt'>) {
  if (!reservation.endsAt) return formatDateTime(reservation.startsAt)
  const sameDay = reservation.startsAt.slice(0, 10) === reservation.endsAt.slice(0, 10)
  const end = formatDateTime(reservation.endsAt)
  return `${formatDateTime(reservation.startsAt)} ~ ${sameDay ? end.slice(end.indexOf(')') + 2) : end}`
}

/** 예약 카드에 나눠 보여 줄 날짜와 시각. time: "오전 10:30"(끝나는 때가 있으면 "~ …"까지) */
export function dateParts(reservation: Pick<Reservation, 'startsAt' | 'endsAt'>) {
  const [year, month, day] = reservation.startsAt.slice(0, 10).split('-').map(Number)
  const period = formatPeriod(reservation)
  return {
    month, day, weekday: weekdays[new Date(year, month - 1, day).getDay()],
    time: period.slice(period.indexOf(')') + 2),
  }
}

/** 한국 시간 지금 "2026-12-18T14:05" (예약 시각과 견줄 때) */
export function koreanNow() {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(new Date())
  const part = (type: string) => parts.find((item) => item.type === type)?.value ?? ''
  return `${part('year')}-${part('month')}-${part('day')}T${part('hour')}:${part('minute')}`
}

/** 한국 시간 오늘 "2026-12-18" */
export function koreanDate(offsetDays = 0) {
  const date = new Date(Date.now() + offsetDays * 86_400_000)
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Seoul' }).format(date)
}

async function send<T>(path: string, method: string, body: unknown, fallback: string): Promise<T> {
  const response = await apiFetch(path, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body ?? {}),
  })
  if (!response.ok) throw await apiError(response, fallback)
  return response.json()
}

async function get<T>(path: string, signal: AbortSignal, fallback: string): Promise<T> {
  const response = await apiFetch(path, { signal, cache: 'no-store' })
  if (!response.ok) throw await apiError(response, fallback)
  return response.json()
}

// 보호자

export type ReservationRequest = {
  petId: string | null
  petName: string | null
  startsAt: string
  endsAt: string | null
  serviceName: string | null
  note: string | null
  petSpecies: string
  petSpeciesNote: string | null
  sharedItems: ShareItem[]
}

export function requestReservation(placeId: string, request: ReservationRequest) {
  return send<Reservation>(`/api/places/${placeId}/reservations`, 'POST', request, '예약을 요청하지 못했어요.')
}

export function getMyReservations(signal: AbortSignal) {
  return get<Reservation[]>('/api/me/reservations', signal, '예약을 불러오지 못했어요.')
}

export function cancelMyReservation(id: string) {
  return send<Reservation>(`/api/me/reservations/${id}/cancel`, 'POST', {}, '취소하지 못했어요.')
}

/** 병원이 바꿔 제안한 시각을 수락한다(확정된다). */
export function acceptMyReservation(id: string) {
  return send<Reservation>(`/api/me/reservations/${id}/accept`, 'POST', {}, '수락하지 못했어요.')
}

/** 시각을 바꾼다. 업체가 다시 확인해야 해서 '확인 중'으로 돌아간다. */
export function rescheduleMyReservation(id: string, change: {
  startsAt: string
  endsAt: string | null
  serviceName: string | null
  note: string | null
}) {
  return send<Reservation>(`/api/me/reservations/${id}/reschedule`, 'POST', change, '예약을 바꾸지 못했어요.')
}

/** 지금 바꾸거나 취소할 수 있는 예약(확인 중·확정이면서 아직 오지 않은 것) */
export function isActive(reservation: Reservation, now = koreanNow()) {
  return (reservation.status === 'requested' || reservation.status === 'confirmed') && reservation.startsAt > now
}

/** 시각 칸 값으로 바꾼다(변경 폼의 처음 값). */
export function timesOf(reservation: Pick<Reservation, 'startsAt' | 'endsAt'>): ReservationTimes {
  return {
    startDate: reservation.startsAt.slice(0, 10), startTime: reservation.startsAt.slice(11, 16),
    endDate: reservation.endsAt?.slice(0, 10) ?? '', endTime: reservation.endsAt?.slice(11, 16) ?? '',
  }
}

// 업체

export type ReservationView = 'new' | 'changes' | 'upcoming' | 'past'

export type ReservationSummary = {
  /** 확인을 기다리는 요청 수(신규 + 변경) */
  requested: number
  /** 처음 들어온 예약 요청 수 */
  newRequests: number
  /** 보호자가 시각을 바꿔 다시 확인을 기다리는 요청 수 */
  changeRequests: number
  today: Reservation[]
  upcoming: number
  /** 최근 하루 동안 보호자가 취소한 예약 수 */
  recentGuardianCancels: number
  /** 다녀갔는데 아직 방문 기록을 보내지 않은 예약 수 */
  toRecord: number
}

const businessPath = (businessNumber: string) => `/api/me/businesses/${businessNumber}/reservations`

/** range: 이 기간(둘 다 포함, 'YYYY-MM-DD')에 잡힌 예약만. 비운 쪽은 끝이 없다 */
export function listReservations(businessNumber: string, view: ReservationView,
  range: { from?: string; to?: string }, signal: AbortSignal) {
  const params = new URLSearchParams({ view })
  if (range.from) params.set('from', range.from)
  if (range.to) params.set('to', range.to)
  return get<Reservation[]>(`${businessPath(businessNumber)}?${params}`, signal, '예약을 불러오지 못했어요.')
}

export function getReservationSummary(businessNumber: string, signal: AbortSignal) {
  return get<ReservationSummary>(`${businessPath(businessNumber)}/summary`, signal, '예약을 불러오지 못했어요.')
}

export type ManualReservation = {
  source: ReservationSource
  startsAt: string
  endsAt: string | null
  serviceName: string | null
  customerName: string
  customerPhone: string | null
  petName: string | null
  note: string | null
  petSpecies: string
  petSpeciesNote: string | null
}

export function addReservation(businessNumber: string, input: ManualReservation) {
  return send<Reservation>(businessPath(businessNumber), 'POST', input, '예약을 추가하지 못했어요.')
}

/** agreed: 보호자와 통화 등으로 이미 정한 시각이면 true(보호자 수락 없이 바로 확정) */
export type ReservationDecision = {
  startsAt?: string | null; endsAt?: string | null; note?: string | null; agreed?: boolean
}

export function decideReservation(businessNumber: string, id: string,
  action: 'confirm' | 'decline' | 'cancel' | 'reschedule',
  decision: ReservationDecision = {}) {
  return send<Reservation>(`${businessPath(businessNumber)}/${id}/${action}`, 'POST', decision, '처리하지 못했어요.')
}

// 예약 칸(병원): 업체가 정한 단위·한 칸 정원·운영시간·막은 시간으로 고를 수 있는 시각

/** open(고를 수 있음), full(마감), blocked(병원이 막음), past(지난 시각) */
export type SlotState = 'open' | 'full' | 'blocked' | 'past'

export type Availability = {
  date: string
  slotMinutes: number
  /** 문을 여는 요일(ISO 월=1 … 일=7) */
  openDays: number[]
  /** 공휴일 휴진하는 날('YYYY-MM-DD') */
  closedDates: string[]
  /** 운영시간 안의 칸만 온다. time은 "HH:mm" 또는 "HH:mm:ss" */
  slots: { time: string; state: SlotState; booked: number }[]
}

export type LoadAvailability = (date: string, signal: AbortSignal) => Promise<Availability>

/** 칸으로 예약을 받는 업종인지(지금은 병원만) */
export const usesSlots = (category: string) => category === 'hospital'

export const placeAvailability = (placeId: string): LoadAvailability => (date, signal) =>
  get<Availability>(`/api/places/${placeId}/availability?date=${date}`, signal, '예약 가능한 시간을 불러오지 못했어요.')

export const myAvailability = (reservationId: string): LoadAvailability => (date, signal) =>
  get<Availability>(`/api/me/reservations/${reservationId}/availability?date=${date}`, signal,
    '예약 가능한 시간을 불러오지 못했어요.')

export const businessAvailability = (businessNumber: string, exclude?: string): LoadAvailability => (date, signal) =>
  get<Availability>(`${businessPath(businessNumber)}/availability?date=${date}${exclude ? `&exclude=${exclude}` : ''}`,
    signal, '예약 현황을 불러오지 못했어요.')

export type SlotSettings = { slotMinutes: number; capacity: number }

export const slotMinuteChoices = [15, 20, 30, 60]

export function getSlotSettings(businessNumber: string, signal: AbortSignal) {
  return get<SlotSettings>(`${businessPath(businessNumber)}/settings`, signal, '예약 설정을 불러오지 못했어요.')
}

export function saveSlotSettings(businessNumber: string, settings: SlotSettings) {
  return send<SlotSettings>(`${businessPath(businessNumber)}/settings`, 'PUT', settings, '예약 설정을 저장하지 못했어요.')
}

/** 병원이 예약을 받지 않기로 막은 시간. [startsAt, endsAt) */
export type ReservationBlock = { id: string; startsAt: string; endsAt: string; note: string | null }


/** from~to(둘 다 포함) 기간과 겹치는 휴진(진료 일정 달력) */
export function listBlocksBetween(businessNumber: string, from: string, to: string, signal: AbortSignal) {
  return get<ReservationBlock[]>(`${businessPath(businessNumber)}/blocks?from=${from}&to=${to}`, signal,
    '휴진 일정을 불러오지 못했어요.')
}

/** 하루의 휴진을 한 번에 정한다. times는 휴진할 칸의 시작 시각("HH:mm") */
export function saveDayClosure(businessNumber: string, date: string,
  closure: { wholeDay: boolean; times: string[]; note: string | null }) {
  return send<ReservationBlock[]>(`${businessPath(businessNumber)}/blocks/days/${date}`, 'PUT', closure,
    '휴진을 저장하지 못했어요.')
}

export type Holiday = { date: string; name: string }

export function listHolidays(from: string, to: string, signal: AbortSignal) {
  return get<Holiday[]>(`/api/holidays?from=${from}&to=${to}`, signal, '공휴일을 불러오지 못했어요.')
}



