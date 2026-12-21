import { useEffect, useState } from 'react'

/** 서버가 보내는 예약 소식 종류(ReservationEvents) */
export type ReservationEventType = 'requested' | 'rescheduled' | 'canceled' | 'accepted' | 'updated'

/** 보호자 쪽 소식. 알림과 화면 안내에 같은 문구를 쓴다. */
export const reservationMessages: Partial<Record<ReservationEventType, string>> = {
  requested: '새 예약 요청이 들어왔어요.',
  rescheduled: '보호자가 예약 변경을 요청했어요.',
  canceled: '보호자가 예약을 취소했어요.',
  accepted: '보호자가 바꾼 시간을 수락했어요.',
}

const notificationsSupported = typeof window !== 'undefined' && 'Notification' in window

/**
 * 예약 알림을 끈 상태. 끄면 화면 안 안내도 브라우저 알림도 띄우지 않는다. 이 브라우저에만 기억한다.
 * 브라우저 허락은 사이트가 거둘 수 없어서(브라우저 설정에서만 바뀐다) 허락은 그대로 두고 펫생이 띄우지 않는다.
 */
const mutedKey = 'petsaeng_business_notifications_off'

export function isMuted() {
  try {
    return localStorage.getItem(mutedKey) === '1'
  } catch {
    return false
  }
}

function setMuted(muted: boolean) {
  try {
    if (muted) localStorage.setItem(mutedKey, '1')
    else localStorage.removeItem(mutedKey)
  } catch {
    // 기억하지 못해도 이번 화면에서는 바뀐다.
  }
}

/**
 * 업체의 예약 소식을 서버에서 바로 받는다(SSE). 소식이 오면 onEvent를 부르고,
 * 창이 뒤에 있을 때 보호자 쪽 소식(신규 요청·변경 요청·취소·수락)은 브라우저 알림으로도 띄운다(켠 경우).
 * 창을 보고 있을 때는 화면 안 안내(BusinessLayout)로 알린다.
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
      const message = reservationMessages[type]
      if (message && document.visibilityState !== 'visible' && notificationsSupported
        && Notification.permission === 'granted' && !isMuted()) {
        new Notification(businessName, { body: message, tag: `petsaeng-${businessNumber}` })
      }
    })
    return () => source.close()
  }, [businessNumber, businessName, onEvent])
}

/**
 * 예약 알림 켜기·끄기(기본은 켜짐). on이면 펫생 화면을 볼 때는 화면 안 안내로, 창이 뒤에 있을 때는
 * 브라우저 알림으로 알린다. 브라우저 알림은 permission이 granted일 때만 뜬다(아직 묻지 않았으면 'default').
 */
export function useNotificationPermission() {
  const [permission, setPermission] = useState<NotificationPermission | 'unsupported'>(
    notificationsSupported ? Notification.permission : 'unsupported')
  const [muted, setMutedState] = useState(isMuted)

  async function turnOn() {
    if (!notificationsSupported) return
    setMuted(false)
    setMutedState(false)
    if (Notification.permission === 'default') setPermission(await Notification.requestPermission())
    else setPermission(Notification.permission)
  }

  function turnOff() {
    setMuted(true)
    setMutedState(true)
  }

  async function allowBrowser() {
    if (!notificationsSupported) return
    setPermission(await Notification.requestPermission())
  }

  return { permission, on: !muted, turnOn, turnOff, allowBrowser }
}
