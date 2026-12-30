import { useMemo, useState, type SubmitEvent } from 'react'
import { createPortal } from 'react-dom'
import { CircleX, MessageSquareText, PawPrint, Phone, TriangleAlert } from 'lucide-react'
import {
  type Reservation, type ReservationTimes, cancelMyReservation, dateParts, formatDateTime, formatPeriod,
  acceptMyReservation, isActive, myAvailability, usesSlots, isExpired, isLapsed, isProposal, isRefused, koreanDate, koreanNow, rescheduleMyReservation, statusLabel, timesOf, toDateTimes, unansweredBy,
} from '../../api/reservations'
import { speciesLabel } from '../../api/species'
import Modal from '../../components/Modal'
import ReservationRequestForm from '../../components/ReservationRequestForm'
import ReservationServiceFields from '../../components/ReservationServiceFields'
import ReservationTimeFields from '../../components/ReservationTimeFields'
import ReservationSharing from './ReservationSharing'
import formStyles from '../../components/ReservationForm.module.scss'
import styles from './PetNotebook.module.scss'

/**
 * 보호자가 보는 예약 한 건. 언제인지 먼저 보이게 왼쪽에 달력 모양 날짜, 그 옆에 시각을 둔다.
 * 시각이 바뀌는 중이거나 병원이 거절·취소했으면 그 내용과 병원의 말을 한 묶음으로 보여 준다.
 * 아직 오지 않은 예약은 바꾸거나 취소할 수 있고, 병원이 거절·취소했거나 확정되지 않은 채 지난 예약은 다시 예약할 수 있다.
 */
export default function GuardianReservationItem({ reservation, onChanged }: {
  reservation: Reservation
  onChanged: (changed: Reservation) => void
}) {
  const [confirming, setConfirming] = useState(false)
  const [canceling, setCanceling] = useState(false)
  const [rescheduling, setRescheduling] = useState(false)
  const [rebooking, setRebooking] = useState(false)
  /** 내 메모는 한 줄만 보이고 누르면 펼쳐진다 */
  const [memoOpen, setMemoOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const now = koreanNow()
  const active = isActive(reservation, now)
  // 시간 변경 안내는 아직 끝나지 않았을 때만: 내가 요청해 병원이 확인 중이거나, 병원이 바꿔 내 수락을 기다릴 때
  const proposal = isProposal(reservation) && active
  const moved = reservation.previousStartsAt && active && reservation.status === 'requested'
  // 병원이 거절·취소했고 그날이 아직 오지 않았으면 놓치지 않게 알리고 다시 예약하게 한다.
  const refused = isRefused(reservation, now)
  // 확정되지 않은 채 시각이 지났으면 며칠 동안 알리고 다시 예약하게 한다.
  const lapsed = isLapsed(reservation, now)
  const past = reservation.startsAt < now
  const closed = reservation.status === 'declined' || reservation.status === 'canceled'
  const { month, day, weekday, time } = dateParts(reservation)
  const businessNote = reservation.businessNote && (
    <p className={styles.reservationNote}>
      <MessageSquareText size={14} aria-hidden="true" />
      <span><span className="sr-only">병원이 남긴 말 </span>{reservation.businessNote}</span>
    </p>
  )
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
    <li data-attention={proposal || undefined} data-dim={(past && !lapsed) || (closed && !refused) || undefined}>
      <div className={styles.reservationHead}>
        <span className={styles.dateTile} data-tone={proposal ? 'attention' : past || closed ? 'neutral' : undefined}
          aria-hidden="true">
          <small>{month}월</small>
          <b>{day}</b>
          <small>{weekday}</small>
        </span>
        <div className={styles.reservationMain}>
          <div className={styles.reservationTop}>
            <span className={styles.reservationWhen}>
              <time dateTime={reservation.startsAt}>
                <span className="sr-only">{month}월 {day}일 {weekday}요일 </span>
                {refused ? <s>{time}</s> : time}
              </time>
              {reservation.serviceName && <span className={styles.serviceTag}>{reservation.serviceName}</span>}
            </span>
            <span className={styles.reservationStatus} data-status={reservation.status}
              data-expired={isExpired(reservation, now) || undefined}
              data-attention={proposal || refused || lapsed || undefined}>
              {statusLabel(reservation, 'guardian', now)}
            </span>
          </div>
          <div className={styles.reservationPlace}>
            <strong>{reservation.businessName}</strong>
            {reservation.businessPhone && (
              <a className={styles.reservationCall} href={`tel:${reservation.businessPhone}`}
                aria-label={`${reservation.businessName}에 전화하기 ${reservation.businessPhone}`}>
                <Phone size={14} aria-hidden="true" /> <span>{reservation.businessPhone}</span>
              </a>
            )}
            {reservation.petName && (
              <p className={styles.reservationPet}>
                <PawPrint size={15} aria-hidden="true" /> <span className="sr-only">반려동물 </span>
                {reservation.petName}
                {reservation.petSpecies && (
                  <span className={styles.petKind}>
                    ({speciesLabel(reservation.petSpecies, reservation.petSpeciesNote)})
                  </span>
                )}
              </p>
            )}
          </div>
        </div>
      </div>
      {/* 바뀌기 전과 뒤의 시각을 나란히 두어 바로 견줄 수 있게 한다. */}
      {moved && (
        <div className={styles.reservationNotice} data-tone={proposal ? 'attention' : 'waiting'}>
          <strong>
            {proposal && <TriangleAlert size={16} aria-hidden="true" />}
            {proposal ? '병원이 이 시간을 제안했어요' : '시간 변경을 요청했어요. 병원이 확인하고 있어요'}
          </strong>
          <p>변경 전: <s>{formatDateTime(reservation.previousStartsAt!)}</s></p>
          <p>변경 후: <b>{formatDateTime(reservation.startsAt)}</b></p>
          {proposal && businessNote}
        </div>
      )}
      {refused && (
        <div className={styles.reservationNotice} data-tone="refused">
          <strong>
            <CircleX size={16} aria-hidden="true" />
            {reservation.status === 'declined' ? '병원이 예약을 거절했어요' : '병원이 예약을 취소했어요'}
          </strong>
          {businessNote}
        </div>
      )}
      {lapsed && (
        <div className={styles.reservationNotice} data-tone="refused">
          <strong><CircleX size={16} aria-hidden="true" /> 예약이 확정되지 않았어요</strong>
          <p>
            {unansweredBy(reservation) === 'business' ? '병원이 답하지 않은 채 예약 시간이 지났어요.'
              : '병원이 제안한 시간에 답하지 않은 채 예약 시간이 지났어요.'}
          </p>
          {businessNote}
        </div>
      )}
      {!(moved && proposal) && !refused && !lapsed && businessNote}
      {reservation.requestNote && (
        <button type="button" className={styles.reservationRequest} aria-expanded={memoOpen}
          title={memoOpen ? undefined : '누르면 메모를 모두 볼 수 있어요'} onClick={() => setMemoOpen((open) => !open)}>
          내 메모: {reservation.requestNote}
        </button>
      )}
      {error && <p className={styles.error} role="alert">{error}</p>}
      <div className={styles.reservationFoot}>
        {reservation.petId && (active || reservation.petInfo === 'full') && (
          <ReservationSharing reservation={reservation} onChanged={onChanged} />
        )}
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
        {(refused || lapsed) && reservation.placeId && (
          <span className={styles.reservationActions}>
            <button type="button" className={styles.changeButton} onClick={() => setRebooking(true)}>
              {lapsed ? '다시 예약하기' : '다시 예약'}
            </button>
          </span>
        )}
      </div>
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
      {reservation.placeId && createPortal(<Modal open={rebooking} title="다시 예약" onClose={() => setRebooking(false)}>
        {rebooking && (
          <ReservationRequestForm
            place={{ id: reservation.placeId, name: reservation.businessName, category: reservation.category }}
            previous={reservation} onClose={() => setRebooking(false)}
            onRequested={(made) => {
              setRebooking(false)
              onChanged(made)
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
