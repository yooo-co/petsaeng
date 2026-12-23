import type { ReactNode } from 'react'
import { MessageSquareText, PawPrint, Phone, UserRound } from 'lucide-react'
import { formatPhone } from '../../api/account'
import { speciesLabel } from '../../api/species'
import { type Reservation, formatDateTime, formatPeriod, isExpired, sourceLabels, statusLabel } from '../../api/reservations'
import SharedPetButton from './SharedPetButton'
import styles from './BusinessConsole.module.scss'

/**
 * 예약 한 건(업체 화면).
 * 윗줄: 시각·상태·예약 경로(·확인 중이면 바꾸기 전 시각), 가운데: 진료 종류·반려동물·보호자·전화를 아이콘과 한 줄로,
 * 보호자가 남긴 말(회색 칸), 아랫줄: 왼쪽은 반려동물 정보(확정된 예약만), 오른쪽은 버튼.
 * compact: 홈의 오늘 예약처럼 짧게(상태·메모·버튼을 숨긴다)
 */
export default function ReservationItem({ reservation, compact = false, actions }: {
  reservation: Reservation
  compact?: boolean
  actions?: ReactNode
}) {
  const expired = isExpired(reservation) || undefined
  // 확정된 예약은 지금 시각만 중요해서, 바꾸기 전 시각은 아직 확인 중일 때만 보여 준다.
  const moved = reservation.previousStartsAt && reservation.status === 'requested'
  const canSeePet = reservation.petInfo === 'full'
  // 버튼이 없는 까닭을 알 수 있게, 펫생에서 온 확정 예약인데 보호자가 공유하지 않았으면 한마디 적는다.
  const notShared = !compact && !expired && reservation.status === 'confirmed' && reservation.source === 'petsaeng'
    && !reservation.sharedItems.length
  const buttons = !compact && actions
  return (
    <li className={styles.reservation} data-status={reservation.status} data-expired={expired} data-compact={compact || undefined}>
      <div className={styles.reservationTop}>
        <time dateTime={reservation.startsAt}>{formatPeriod(reservation)}</time>
        {!compact && (
          <span className={styles.status} data-status={reservation.status} data-expired={expired}
            data-by={reservation.canceledBy ?? undefined}
            data-change={(reservation.status === 'requested' && reservation.changedBy === 'guardian' && !expired)
              || undefined}>
            {statusLabel(reservation, 'business')}
          </span>
        )}
        <span className={styles.source} data-source={reservation.source}>{sourceLabels[reservation.source]}</span>
        {!compact && moved && (
          <span className={styles.previousPill}>
            바꾸기 전{' '}
            <s>{formatDateTime(reservation.previousStartsAt!)}</s>
          </span>
        )}
      </div>

      <ul className={styles.reservationInfo}>
        {reservation.serviceName && (
          <li className={styles.service}>{reservation.serviceName}</li>
        )}
        {(reservation.petName || reservation.petSpecies) && (
          <li><PawPrint size={15} aria-hidden="true" /> <span className="sr-only">반려동물 </span>
            {reservation.petName}
            {reservation.petSpecies && (
              <span className={styles.species}>
                {reservation.petName
                  ? `(${speciesLabel(reservation.petSpecies, reservation.petSpeciesNote)})`
                  : speciesLabel(reservation.petSpecies, reservation.petSpeciesNote)}
              </span>
            )}
          </li>
        )}
        <li><UserRound size={15} aria-hidden="true" /> <span className="sr-only">보호자 </span>{reservation.customerName}</li>
        {reservation.customerPhone && (
          <li>
            <a className={styles.phone} href={`tel:${reservation.customerPhone}`}>
              <Phone size={15} aria-hidden="true" /> {formatPhone(reservation.customerPhone)}
            </a>
          </li>
        )}
      </ul>

      {!compact && reservation.requestNote && (
        <p className={styles.requestNote} aria-label="보호자가 남긴 말">{reservation.requestNote}</p>
      )}
      {!compact && reservation.businessNote && (
        <p className={styles.businessNote}>
          <MessageSquareText size={14} aria-hidden="true" /> {reservation.businessNote}
        </p>
      )}
      {(canSeePet || notShared || buttons) && (
        <div className={styles.reservationFooter}>
          {canSeePet && <SharedPetButton reservation={reservation} />}
          {notShared && <p className={styles.notShared}>공유된 반려동물 정보 없음</p>}
          {buttons && <div className={styles.reservationActions}>{buttons}</div>}
        </div>
      )}
    </li>
  )
}
