import { useEffect, useState, type SubmitEvent } from 'react'
import { createPortal } from 'react-dom'
import { ChevronRight, Eye, EyeOff } from 'lucide-react'
import { type ShareItem, basicShareItems, getShareRanges, updateSharing } from '../../api/petSharing'
import type { Reservation } from '../../api/reservations'
import Modal from '../../components/Modal'
import PetSharingFields, { PetSharingTerms } from '../../components/PetSharingFields'
import formStyles from '../../components/ReservationForm.module.scss'
import styles from './PetNotebook.module.scss'

/** 병원이 지금 무엇을 볼 수 있는지 한 줄로 알리고, 누르면 항목을 바꾸거나 멈춘다. */
export default function ReservationSharing({ reservation, onChanged }: {
  reservation: Reservation
  onChanged: (changed: Reservation) => void
}) {
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  // 새 서버가 뜨기 전에 잠깐 이전 서버의 응답을 받으면 목록이 없다.
  const items = reservation.sharedItems ?? []
  const [, month, day] = (reservation.petInfoUntil ?? '').split('-').map(Number)
  const label = items.length === 0 ? '병원에 반려동물 정보 보여 주기'
    : reservation.petInfo === 'full' ? `정보 ${items.length}가지 공개 중 · ${month}월 ${day}일까지`
      : `예약이 확정되면 정보 ${items.length}가지 공개`

  return (
    <>
      <button type="button" className={styles.sharingLine} aria-haspopup="dialog" onClick={() => setOpen(true)}>
        {items.length ? <Eye size={15} aria-hidden="true" /> : <EyeOff size={15} aria-hidden="true" />}
        <span>{label}</span>
        <ChevronRight size={15} aria-hidden="true" />
      </button>
      {createPortal(<Modal open={open} title={`병원에 보여 줄 ${reservation.petName} 정보`} dismissible={!busy}
        onClose={() => setOpen(false)}>
        {open && <SharingForm reservation={reservation} shared={items} busy={busy} setBusy={setBusy}
          onClose={() => setOpen(false)} onChanged={(changed) => {
            setOpen(false)
            onChanged(changed)
          }} />}
      </Modal>, document.body)}
    </>
  )
}

function SharingForm({ reservation, shared, busy, setBusy, onClose, onChanged }: {
  reservation: Reservation
  shared: ShareItem[]
  busy: boolean
  setBusy: (busy: boolean) => void
  onClose: () => void
  onChanged: (changed: Reservation) => void
}) {
  const [items, setItems] = useState<ShareItem[]>(shared.length ? shared : basicShareItems)
  const [error, setError] = useState('')

  // 처음 보여 주는 예약이면 설정에서 정해 둔 범위로 채운다.
  const first = shared.length === 0
  useEffect(() => {
    if (!first) return
    const controller = new AbortController()
    getShareRanges(controller.signal).then((ranges) => setItems(ranges[reservation.category] ?? basicShareItems))
      .catch(() => {})
    return () => controller.abort()
  }, [first, reservation.category])

  async function save(next: ShareItem[]) {
    setBusy(true)
    setError('')
    try {
      onChanged(await updateSharing(reservation.id, next))
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '바꾸지 못했어요. 다시 시도해 주세요.')
    } finally {
      setBusy(false)
    }
  }

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    void save(items)
  }

  return (
    <form className={formStyles.form} onSubmit={submit}>
      <PetSharingFields items={items} onChange={setItems} disabled={busy} />
      <PetSharingTerms businessName={reservation.businessName} />
      {error && <p className={formStyles.error} role="alert">{error}</p>}
      <div className={formStyles.actions}>
        {shared.length > 0 && (
          <button type="button" className={formStyles.stopSharing} disabled={busy}
            onClick={() => void save([])}>그만 보여 주기</button>
        )}
        <button type="button" className="cancel-button" disabled={busy} onClick={onClose}>닫기</button>
        <button type="submit" disabled={busy || items.length === 0}>
          {busy ? '저장 중' : shared.length ? '저장' : '동의하고 보여 주기'}
        </button>
      </div>
    </form>
  )
}
