import type { ReactNode } from 'react'
import { MessageSquareText, Phone } from 'lucide-react'
import { type Reservation, formatDateTime, formatPeriod, isExpired, sourceLabels, statusLabel } from '../../api/reservations'
import styles from './BusinessConsole.module.scss'

/**
 * 예약 한 건(업체 화면). 시각·상태·경로, 보호자·반려동물, 요청 메모와 업체가 남긴 말을 보여 준다.
 * compact: 홈의 오늘 예약처럼 짧게(상태 배지와 메모를 숨긴다)
 */
export default function ReservationItem({ reservation, compact = false, actions }: {
  reservation: Reservation
  compact?: boolean
  actions?: ReactNode
}) {
  return (
    <li className={styles.reservation} data-status={reservation.status} data-expired={isExpired(reservation) || undefined}>
      <div className={styles.reservationTop}>
        <time dateTime={reservation.startsAt}>{formatPeriod(reservation)}</time>
        {!compact && (
          <span className={styles.status} data-status={reservation.status} data-expired={isExpired(reservation) || undefined}
            data-by={reservation.canceledBy ?? undefined}>
            {statusLabel(reservation, 'business')}
          </span>
        )}
        <span className={styles.source} data-source={reservation.source}>{sourceLabels[reservation.source]}</span>
        {reservation.status === 'requested' && reservation.changedBy === 'guardian' && (
          <span className={styles.changeTag}>변경 요청</span>
        )}
      </div>
      {!compact && reservation.previousStartsAt
        && (reservation.status === 'requested' || reservation.status === 'confirmed') && (
        <p className={styles.previousTime}>
          {reservation.changedBy === 'guardian' ? '보호자가 바꾸기 전' : '바꾸기 전'}{' '}
          <s>{formatDateTime(reservation.previousStartsAt)}</s>
        </p>
      )}
      <p className={styles.who}>
        <strong>{reservation.customerName}</strong>
        {reservation.petName && <span>{reservation.petName}</span>}
        {reservation.serviceName && <span>{reservation.serviceName}</span>}
        {reservation.customerPhone && (
          <a href={`tel:${reservation.customerPhone}`}><Phone size={13} aria-hidden="true" /> {reservation.customerPhone}</a>
        )}
      </p>
      {!compact && reservation.requestNote && (
        <p className={styles.requestNote}>
          {reservation.serviceName === '진료' && <strong>증상 </strong>}{reservation.requestNote}
        </p>
      )}
      {!compact && reservation.businessNote && (
        <p className={styles.businessNote}>
          <MessageSquareText size={14} aria-hidden="true" /> {reservation.businessNote}
        </p>
      )}
      {actions && <div className={styles.reservationActions}>{actions}</div>}
    </li>
  )
}
