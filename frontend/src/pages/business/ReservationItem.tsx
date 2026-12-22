import type { ReactNode } from 'react'
import { ClipboardList, MessageSquareText, Phone } from 'lucide-react'
import { type Reservation, formatDateTime, formatPeriod, isExpired, sourceLabels, statusLabel } from '../../api/reservations'
import styles from './BusinessConsole.module.scss'

/**
 * 예약 한 건(업체 화면).
 * 윗줄: 시각·상태·(바꾸기 전 시각), 가운데: 보호자·반려동물 | 진료 종류·전화, 메모, 아랫줄: 예약 경로와 버튼.
 * compact: 홈의 오늘 예약처럼 짧게(상태·메모·버튼을 숨긴다)
 */
export default function ReservationItem({ reservation, compact = false, actions }: {
  reservation: Reservation
  compact?: boolean
  actions?: ReactNode
}) {
  const expired = isExpired(reservation) || undefined
  const moved = reservation.previousStartsAt && (reservation.status === 'requested' || reservation.status === 'confirmed')
  return (
    <li className={styles.reservation} data-status={reservation.status} data-expired={expired} data-compact={compact || undefined}>
      <div className={styles.reservationTop}>
        <time dateTime={reservation.startsAt}>{formatPeriod(reservation)}</time>
        {compact ? (
          <span className={styles.source} data-source={reservation.source}>{sourceLabels[reservation.source]}</span>
        ) : (
          <span className={styles.status} data-status={reservation.status} data-expired={expired}
            data-by={reservation.canceledBy ?? undefined}>
            {statusLabel(reservation, 'business')}
          </span>
        )}
        {reservation.status === 'requested' && reservation.changedBy === 'guardian' && (
          <span className={styles.changeTag}>변경 요청</span>
        )}
        {!compact && moved && (
          <span className={styles.previousPill}>
            {reservation.changedBy === 'guardian' ? '보호자가 바꾸기 전' : '바꾸기 전'}{' '}
            <s>{formatDateTime(reservation.previousStartsAt!)}</s>
          </span>
        )}
      </div>

      <div className={styles.reservationInfo}>
        <span className={styles.person}>
          <strong>{reservation.customerName}</strong>
          <small>보호자</small>
        </span>
        {reservation.petName && (
          <>
            <span className={styles.infoDot} aria-hidden="true">·</span>
            <span className={styles.person}>
              <strong>{reservation.petName}</strong>
              <small>반려동물</small>
            </span>
          </>
        )}
        {(reservation.serviceName || reservation.customerPhone) && <span className={styles.infoDivider} aria-hidden="true" />}
        {reservation.serviceName && <span className={styles.serviceChip}>{reservation.serviceName}</span>}
        {reservation.customerPhone && (
          <a className={styles.phone} href={`tel:${reservation.customerPhone}`}>
            <Phone size={14} aria-hidden="true" /> {reservation.customerPhone}
          </a>
        )}
      </div>

      {!compact && reservation.requestNote && (
        <p className={styles.requestNote}>
          <ClipboardList size={15} aria-hidden="true" />
          <span className={styles.noteLabel}>{reservation.serviceName === '진료' ? '증상' : '요청'}</span>
          <span>{reservation.requestNote}</span>
        </p>
      )}
      {!compact && reservation.businessNote && (
        <p className={styles.businessNote}>
          <MessageSquareText size={14} aria-hidden="true" /> {reservation.businessNote}
        </p>
      )}
      {!compact && (
        <div className={styles.reservationFooter}>
          <span className={styles.source} data-source={reservation.source}>{sourceLabels[reservation.source]} 예약</span>
          {actions && <div className={styles.reservationActions}>{actions}</div>}
        </div>
      )}
    </li>
  )
}
