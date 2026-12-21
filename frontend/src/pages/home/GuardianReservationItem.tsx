import { useMemo, useState, type SubmitEvent } from 'react'
import { createPortal } from 'react-dom'
import { MessageSquareText } from 'lucide-react'
import {
  type Reservation, type ReservationTimes, cancelMyReservation, formatDateTime, formatPeriod,
  acceptMyReservation, isActive, myAvailability, usesSlots, isExpired, isProposal, koreanDate, koreanNow, rescheduleMyReservation, statusLabel, timesOf, toDateTimes,
} from '../../api/reservations'
import Modal from '../../components/Modal'
import ReservationServiceFields from '../../components/ReservationServiceFields'
import ReservationTimeFields from '../../components/ReservationTimeFields'
import formStyles from '../../components/ReservationForm.module.scss'
import styles from './PetNotebook.module.scss'

/**
 * 보호자가 보는 예약 한 건. 상태와 병원이 남긴 말, 시각이 바뀐 경우 바뀌기 전 시각을 보여 주고
 * 아직 오지 않은 예약은 바꾸거나 취소할 수 있다.
 */
export default function GuardianReservationItem({ reservation, onChanged }: {
  reservation: Reservation
  onChanged: (changed: Reservation) => void
}) {
  const [confirming, setConfirming] = useState(false)
  const [canceling, setCanceling] = useState(false)
  const [rescheduling, setRescheduling] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const now = koreanNow()
  const active = isActive(reservation, now)
  // 시간 변경 안내는 아직 끝나지 않았을 때만: 내가 요청해 병원이 확인 중이거나, 병원이 바꿔 내 수락을 기다릴 때
  const proposal = isProposal(reservation) && active
  const moved = reservation.previousStartsAt && active && reservation.status === 'requested'
  const [accepting, setAccepting] = useState(false)

  async function accept() {
    setAccepting(true)
    setError('')
    try {
      onChanged(await acceptMyReservation(reservation.id))
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '수락하지 못했어요.')
    } finally {
      setAccepting(false)
    }
  }

  async function cancel() {
    setCanceling(true)
    setError('')
    try {
      onChanged(await cancelMyReservation(reservation.id))
      setConfirming(false)
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '취소하지 못했어요.')
    } finally {
      setCanceling(false)
    }
  }

  return (
    <li data-status={reservation.status} data-past={reservation.startsAt < now || undefined}
      data-attention={proposal || undefined}>
      <div className={styles.reservationTop}>
        <strong>
          {reservation.businessName}
          {reservation.serviceName && <span className={styles.serviceTag}>{reservation.serviceName}</span>}
        </strong>
        <span className={styles.reservationStatus} data-status={reservation.status}
          data-expired={isExpired(reservation, now) || undefined} data-attention={proposal || undefined}>
          {statusLabel(reservation, 'guardian', now)}
        </span>
      </div>
      <time dateTime={reservation.startsAt}>{formatPeriod(reservation)}</time>
      {reservation.petName && <small>{reservation.petName}</small>}
      {reservation.requestNote && (
        <p className={styles.reservationRequest}>
          {reservation.serviceName === '진료' ? '증상' : '남긴 말'} · {reservation.requestNote}
        </p>
      )}
      {reservation.businessNote && (
        <p className={styles.reservationNote}>
          <MessageSquareText size={14} aria-hidden="true" /> {reservation.businessNote}
        </p>
      )}
      {moved && (
        <p className={styles.reservationMoved} data-by={reservation.changedBy}>
          {reservation.changedBy === 'business' ? '병원에서 시간 변경을 요청했어요. 수락하면 확정돼요'
            : '시간 변경을 요청했어요. 병원이 확인하고 있어요'}
          {' · 기존 '}<s>{formatDateTime(reservation.previousStartsAt!)}</s>
        </p>
      )}
      {error && <p className={styles.error} role="alert">{error}</p>}
      {active && (confirming ? (
        <span className={styles.reservationConfirm}>
          예약을 취소할까요?
          <button type="button" className={styles.keepButton} onClick={() => setConfirming(false)}
            disabled={canceling}>아니요</button>
          <button type="button" className="cancel-button" onClick={() => void cancel()}
            disabled={canceling}>{canceling ? '취소 중' : '예'}</button>
        </span>
      ) : (
        <span className={styles.reservationActions}>
          {proposal && (
            <button type="button" className={styles.acceptButton} onClick={() => void accept()} disabled={accepting}>
              {accepting ? '수락 중' : '수락'}
            </button>
          )}
          <button type="button" className={styles.changeButton} aria-label="예약 변경"
            onClick={() => setRescheduling(true)}>변경</button>
          <button type="button" className="cancel-button" aria-label="예약 취소"
            onClick={() => setConfirming(true)}>취소</button>
        </span>
      ))}
      {/* 수첩 화면의 버튼·입력 칸 모양이 폼에 섞이지 않게 body에 띄운다. */}
      {createPortal(<Modal open={rescheduling} title="예약 변경" dismissible={!busy} onClose={() => setRescheduling(false)}>
        {rescheduling && (
          <RescheduleForm reservation={reservation} onBusy={setBusy} onClose={() => setRescheduling(false)}
            onDone={(changed) => {
              setRescheduling(false)
              onChanged(changed)
            }} />
        )}
      </Modal>, document.body)}
    </li>
  )
}

/** 시각(과 서비스·남길 말)을 바꾼다. 병원이 다시 확인해야 해서 확정됐던 예약도 '확인 중'이 된다. */
function RescheduleForm({ reservation, onBusy, onClose, onDone }: {
  reservation: Reservation
  onBusy: (busy: boolean) => void
  onClose: () => void
  onDone: (changed: Reservation) => void
}) {
  const [times, setTimes] = useState<ReservationTimes>(timesOf(reservation))
  const availability = useMemo(() => usesSlots(reservation.category) ? myAvailability(reservation.id) : undefined,
    [reservation.category, reservation.id])
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const text = (name: string) => String(form.get(name) ?? '').trim() || null
    setSaving(true)
    onBusy(true)
    setError('')
    try {
      onDone(await rescheduleMyReservation(reservation.id, {
        ...toDateTimes(times), serviceName: text('serviceName'), note: text('note'),
      }))
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '예약을 바꾸지 못했어요.')
    } finally {
      setSaving(false)
      onBusy(false)
    }
  }

  return (
    <form className={formStyles.form} onSubmit={(event) => void submit(event)}>
      <p className={formStyles.hint}>
        <strong>{reservation.businessName}</strong> · 지금 {formatPeriod(reservation)}
      </p>
      <ReservationTimeFields category={reservation.category} times={times} onChange={setTimes} minDate={koreanDate()}
        availability={availability} />
      <ReservationServiceFields category={reservation.category} defaultService={reservation.serviceName}
        defaultNote={reservation.requestNote}
        noteLabel={reservation.category === 'hospital' ? '병원에 남길 말' : '업체에 남길 말'} />
      <p className={formStyles.hint}>
        바꾸면 병원이 다시 확인해요. 확정될 때까지 &lsquo;확인 중&rsquo;으로 보여요.
      </p>
      {error && <p className={formStyles.error} role="alert">{error}</p>}
      <div className={formStyles.actions}>
        <button type="button" onClick={onClose} disabled={saving}>닫기</button>
        <button type="submit" disabled={saving}>{saving ? '보내는 중' : '변경 요청'}</button>
      </div>
    </form>
  )
}
