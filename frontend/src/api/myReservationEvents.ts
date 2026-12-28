/**
 * 내 예약 소식(SSE). 업체가 확정·거절·시각 변경·취소하면 서버가 바로 알려 준다.
 * 기록 넘겨주기 소식도 같은 연결로 온다(transfer: 보내거나 멈춤, transferred: 넘어감).
 * 한 화면에서 여러 곳(내 예약 칸, 다가오는 일정)이 들어도 연결은 하나만 연다.
 */
type Listener = (type: string) => void

const listeners = new Set<Listener>()
let source: EventSource | null = null

export function subscribeMyReservations(listener: Listener) {
  listeners.add(listener)
  if (!source && typeof EventSource !== 'undefined') {
    source = new EventSource('/api/me/reservations/events')
    source.addEventListener('reservation', (event) => {
      const type = (event as MessageEvent<string>).data
      listeners.forEach((each) => each(type))
    })
  }
  return () => {
    listeners.delete(listener)
    if (listeners.size === 0) {
      source?.close()
      source = null
    }
  }
}
