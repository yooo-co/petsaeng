import { Link } from 'react-router'
import { useEffect, useState } from 'react'
import { CalendarCheck, MessageSquareText } from 'lucide-react'
import {
  type Reservation, cancelMyReservation, formatPeriod, getMyReservations, koreanNow, statusLabels,
} from '../../api/reservations'
import styles from './PetNotebook.module.scss'

/** 보호자 홈의 '내 예약': 업체 찾기에서 요청한 예약과 그 결과(확정·거절)를 보여 주고 취소할 수 있다. */
export default function MyReservations() {
  const [items, setItems] = useState<Reservation[] | null>(null)
  const [error, setError] = useState('')
  const [canceling, setCanceling] = useState('')
  const [confirmId, setConfirmId] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    getMyReservations(controller.signal).then(setItems).catch(() => {
      if (!controller.signal.aborted) setError('예약을 불러오지 못했어요.')
    })
    return () => controller.abort()
  }, [])

  async function cancel(reservation: Reservation) {
    setCanceling(reservation.id)
    setError('')
    try {
      const canceled = await cancelMyReservation(reservation.id)
      setItems((previous) => previous?.map((item) => item.id === canceled.id ? canceled : item) ?? null)
      setConfirmId('')
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '취소하지 못했어요.')
    } finally {
      setCanceling('')
    }
  }

  const now = koreanNow()
  // 지난 예약은 최근 5건만 보여 준다.
  const upcoming = items?.filter((item) => item.startsAt >= now) ?? []
  const past = items?.filter((item) => item.startsAt < now).slice(0, 5) ?? []

  return (
    <section className={styles.panel} aria-labelledby="my-reservations">
      <div className={styles.sectionHeading}>
        <h2 id="my-reservations"><CalendarCheck size={19} aria-hidden="true" /> 내 예약</h2>
        <Link className={styles.sectionLink} to="/places">병원 찾아 예약하기</Link>
      </div>
      {error && <p className={styles.error} role="alert">{error}</p>}
      {!items ? !error && <p className={styles.muted} role="status">불러오는 중이에요.</p>
        : items.length === 0 ? <p className={styles.muted}>아직 요청한 예약이 없어요. 업체 찾기에서 펫생 인증 병원에 예약을 요청할 수 있어요.</p>
          : (
            <ul className={styles.reservations}>
              {[...upcoming, ...past].map((item) => {
                const cancellable = (item.status === 'requested' || item.status === 'confirmed') && item.startsAt > now
                return (
                  <li key={item.id} data-status={item.status} data-past={item.startsAt < now || undefined}>
                    <div className={styles.reservationTop}>
                      <strong>{item.businessName}</strong>
                      <span className={styles.reservationStatus} data-status={item.status}>
                        {statusLabels[item.status]}
                        {item.status === 'canceled' && item.canceledBy === 'business' && ' (병원)'}
                      </span>
                    </div>
                    <time dateTime={item.startsAt}>{formatPeriod(item)}</time>
                    <small>{[item.petName, item.serviceName].filter(Boolean).join(' · ')}</small>
                    {item.businessNote && (
                      <p className={styles.reservationNote}>
                        <MessageSquareText size={14} aria-hidden="true" /> {item.businessNote}
                      </p>
                    )}
                    {cancellable && (confirmId === item.id ? (
                      <span className={styles.reservationConfirm}>
                        예약을 취소할까요?
                        <button type="button" onClick={() => setConfirmId('')} disabled={!!canceling}>아니요</button>
                        <button type="button" className={styles.dangerButton} onClick={() => void cancel(item)}
                          disabled={!!canceling}>{canceling === item.id ? '취소 중' : '취소하기'}</button>
                      </span>
                    ) : (
                      <button type="button" className={styles.textButton} onClick={() => setConfirmId(item.id)}>
                        예약 취소
                      </button>
                    ))}
                  </li>
                )
              })}
            </ul>
          )}
    </section>
  )
}
