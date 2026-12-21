import { useEffect, useState } from 'react'

/** 서버가 보내는 예약 소식 종류(ReservationEvents) */
export type ReservationEventType = 'requested' | 'rescheduled' | 'canceled' | 'accepted' | 'updated'

const messages: Partial<Record<ReservationEventType, string>> = {
  requested: '새 예약 요청이 들어왔어요.',
  rescheduled: '보호자가 예약 시간을 바꿨어요.',
  canceled: '보호자가 예약을 취소했어요.',
  accepted: '보호자가 바꾼 시간을 수락했어요.',
}

const notificationsSupported = typeof window !== 'undefined' && 'Notification' in window

/**
 * 업체의 예약 소식을 서버에서 바로 받는다(SSE). 소식이 오면 onEvent를 부르고,
 * 창이 뒤에 있을 때 보호자 쪽 소식(요청·변경·취소)은 브라우저 알림으로도 띄운다(허락한 경우).
 * 연결이 끊기면 EventSource가 알아서 다시 연결한다.
 */
export default function useReservationEvents(businessNumber: string | null, businessName: string,
  onEvent: (type: ReservationEventType) => void) {
  useEffect(() => {
    if (!businessNumber || typeof EventSource === 'undefined') return
    const source = new EventSource(`/api/me/businesses/${businessNumber}/reservations/events`)
    source.addEventListener('reservation', (event) => {
      const type = (event as MessageEvent<string>).data as ReservationEventType
      onEvent(type)
      const message = messages[type]
      if (message && document.visibilityState !== 'visible' && notificationsSupported
        && Notification.permission === 'granted') {
        new Notification(businessName, { body: message, tag: `petsaeng-${businessNumber}` })
      }
    })
    return () => source.close()
  }, [businessNumber, businessName, onEvent])
}

/** 브라우저 알림 허락 상태. 아직 묻지 않았으면 'default' */
export function useNotificationPermission() {
  const [permission, setPermission] = useState<NotificationPermission | 'unsupported'>(
    notificationsSupported ? Notification.permission : 'unsupported')

  async function ask() {
    if (!notificationsSupported) return
    setPermission(await Notification.requestPermission())
  }

  return { permission, ask }
}
