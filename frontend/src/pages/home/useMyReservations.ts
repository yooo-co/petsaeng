import { useLayoutEffect, useState } from 'react'
import { subscribeMyReservations } from '../../api/myReservationEvents'
import { type Reservation, getMyReservations } from '../../api/reservations'

type MyReservations = { items: Reservation[] | null; error: string }

const empty: MyReservations = { items: null, error: '' }

// 메뉴의 알림 수와 예약 목록이 한 화면에서 같은 예약을 쓴다. 쓰는 곳이 여럿이어도 한 번만 불러오고,
// 쓰는 곳이 모두 사라지면(화면 이동, 로그아웃) 비워서 다음 화면은 새로 불러온다.
let current = empty
const listeners = new Set<(next: MyReservations) => void>()
let request: AbortController | null = null
let stopEvents: (() => void) | null = null

function set(next: MyReservations) {
  current = next
  listeners.forEach((listener) => listener(next))
}

function load() {
  request?.abort()
  const controller = new AbortController()
  request = controller
  getMyReservations(controller.signal).then((items) => {
    if (!controller.signal.aborted) set({ items, error: '' })
  }).catch(() => {
    if (!controller.signal.aborted) set({ ...current, error: '예약을 불러오지 못했어요.' })
  })
}

function subscribe(listener: (next: MyReservations) => void) {
  listeners.add(listener)
  if (listeners.size === 1) {
    stopEvents = subscribeMyReservations(load)
    load()
  } else {
    listener(current)
  }
  return () => {
    listeners.delete(listener)
    if (listeners.size > 0) return
    request?.abort()
    stopEvents?.()
    current = empty
  }
}

function replace(changed: Reservation) {
  if (!current.items?.some((item) => item.id === changed.id)) {
    load()
    return
  }
  set({ ...current, items: current.items.map((item) => item.id === changed.id ? changed : item) })
}

/**
 * 내 예약 목록을 불러오고, 바뀐 예약 한 건을 목록에 반영한다. 새로 만든 예약이면 순서에 맞게 다시 불러온다.
 * 업체가 확정·거절·변경·취소하면 서버 알림(SSE)을 받아 바로 다시 불러온다.
 */
export default function useMyReservations() {
  const [state, setState] = useState(empty)
  // 앞 화면이 목록을 비운 뒤, 새 화면이 그려지기 전에 이어받는다.
  useLayoutEffect(() => subscribe(setState), [])
  return { ...state, replace }
}
