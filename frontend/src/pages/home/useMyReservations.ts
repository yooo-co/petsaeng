import { useEffect, useState } from 'react'
import { type Reservation, getMyReservations } from '../../api/reservations'

/** 내 예약 목록을 불러오고, 바뀐 예약 한 건을 목록에 반영한다. */
export default function useMyReservations() {
  const [items, setItems] = useState<Reservation[] | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    getMyReservations(controller.signal).then(setItems).catch(() => {
      if (!controller.signal.aborted) setError('예약을 불러오지 못했어요.')
    })
    return () => controller.abort()
  }, [])

  function replace(changed: Reservation) {
    setItems((previous) => previous?.map((item) => item.id === changed.id ? changed : item) ?? null)
  }

  return { items, error, replace }
}
