import { useEffect, useState } from 'react'
import { subscribeMyReservations } from '../../api/myReservationEvents'
import { type Reservation, getMyReservations } from '../../api/reservations'

/**
 * 내 예약 목록을 불러오고, 바뀐 예약 한 건을 목록에 반영한다. 새로 만든 예약이면 순서에 맞게 다시 불러온다.
 * 업체가 확정·거절·변경·취소하면 서버 알림(SSE)을 받아 바로 다시 불러온다.
 */
export default function useMyReservations() {
  const [items, setItems] = useState<Reservation[] | null>(null)
  const [error, setError] = useState('')
  const [version, setVersion] = useState(0)

  useEffect(() => subscribeMyReservations(() => setVersion((previous) => previous + 1)), [])

  useEffect(() => {
    const controller = new AbortController()
    getMyReservations(controller.signal).then((found) => {
      setItems(found)
      setError('')
    }).catch(() => {
      if (!controller.signal.aborted) setError('예약을 불러오지 못했어요.')
    })
    return () => controller.abort()
  }, [version])

  function replace(changed: Reservation) {
    if (!items?.some((item) => item.id === changed.id)) {
      setVersion((previous) => previous + 1)
      return
    }
    setItems((previous) => previous?.map((item) => item.id === changed.id ? changed : item) ?? null)
  }

  return { items, error, replace }
}
