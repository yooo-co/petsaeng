import { useEffect, useState } from 'react'
import { Eye, SlidersHorizontal } from 'lucide-react'
import { type ShareItem, getShareRanges, saveShareRange, shareItemLabels, updateSharing } from '../../api/petSharing'
import type { Reservation } from '../../api/reservations'
import PetSharingFields from '../../components/PetSharingFields'
import SettingsShell from './SettingsShell'
import useMyReservations from './useMyReservations'
import styles from './PetNotebook.module.scss'

/** 설정 > 정보 공유: 업종마다 보여 줄 범위를 한 번 정하고, 지금 내 반려동물 정보를 볼 수 있는 곳을 확인하고 멈춘다. */
export function Component() {
  return (
    <SettingsShell>
      <section className={styles.panel} aria-labelledby="share-range">
        <h2 id="share-range"><SlidersHorizontal size={19} aria-hidden="true" /> 업체에 보여 줄 범위</h2>
        <p className={styles.muted}>
          예약할 때 이 범위로 채워져요. 내 반려동물 모두에게 똑같이 쓰고, 실제로 보여 줄지는 예약할 때마다 동의해요.
        </p>
        <ShareRange category="hospital" label="동물병원" />
      </section>
      <section className={styles.panel} aria-labelledby="share-now">
        <h2 id="share-now"><Eye size={19} aria-hidden="true" /> 지금 볼 수 있는 곳</h2>
        <SharedPlaces />
      </section>
    </SettingsShell>
  )
}

const same = (a: ShareItem[], b: ShareItem[]) => a.length === b.length && a.every((item) => b.includes(item))

function ShareRange({ category, label }: { category: string; label: string }) {
  const [saved, setSaved] = useState<ShareItem[] | null>(null)
  const [items, setItems] = useState<ShareItem[]>([])
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    getShareRanges(controller.signal).then((ranges) => {
      setSaved(ranges[category] ?? [])
      setItems(ranges[category] ?? [])
    }).catch(() => {
      if (!controller.signal.aborted) setError('정해 둔 범위를 불러오지 못했어요.')
    })
    return () => controller.abort()
  }, [category])

  async function save() {
    setBusy(true)
    setError('')
    try {
      const ranges = await saveShareRange(category, items)
      setSaved(ranges[category])
      setItems(ranges[category])
      setMessage('저장했어요. 이미 한 예약은 그대로예요.')
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '저장하지 못했어요. 다시 시도해 주세요.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className={styles.shareRange}>
      <h3>{label}</h3>
      {saved && (
        <>
          <PetSharingFields items={items} disabled={busy} onChange={(next) => {
            setItems(next)
            setMessage('')
          }} />
          <div className={styles.buttons}>
            {message && <p className={styles.muted} role="status">{message}</p>}
            <button type="button" className={styles.primary} disabled={busy || same(items, saved)}
              onClick={() => void save()}>{busy ? '저장 중' : '저장'}</button>
          </div>
        </>
      )}
      {!saved && !error && <p className={styles.muted} role="status">불러오는 중이에요.</p>}
      {error && <p className={styles.error} role="alert">{error}</p>}
    </div>
  )
}

function SharedPlaces() {
  const { items, error, replace } = useMyReservations()
  const shared = items?.filter((item) => item.petInfo === 'basic' || item.petInfo === 'full')

  if (error) return <p className={styles.error} role="alert">{error}</p>
  if (!shared) return <p className={styles.muted} role="status">불러오는 중이에요.</p>
  if (shared.length === 0) return <p className={styles.muted}>지금 내 반려동물 정보를 볼 수 있는 업체가 없어요.</p>
  return (
    <ul className={styles.sharedPlaces}>
      {shared.map((item) => <SharedPlace key={item.id} reservation={item} onChanged={replace} />)}
    </ul>
  )
}

function SharedPlace({ reservation, onChanged }: {
  reservation: Reservation
  onChanged: (changed: Reservation) => void
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [, visitMonth, visitDay] = reservation.startsAt.slice(0, 10).split('-').map(Number)
  const [, month, day] = (reservation.petInfoUntil ?? '').split('-').map(Number)

  async function stop() {
    setBusy(true)
    setError('')
    try {
      onChanged(await updateSharing(reservation.id, []))
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '멈추지 못했어요. 다시 시도해 주세요.')
      setBusy(false)
    }
  }

  return (
    <li>
      <div>
        <strong>{reservation.businessName}</strong>
        <p>{reservation.petName} · {visitMonth}월 {visitDay}일 예약</p>
        <p>
          {reservation.petInfo === 'full'
            ? `${shareItemLabels(reservation.sharedItems)} · ${month}월 ${day}일까지`
            : '아직 확정 전이라 이름·종·품종·나이만'}
        </p>
        {error && <p className={styles.error} role="alert">{error}</p>}
      </div>
      <button type="button" disabled={busy} onClick={() => void stop()}
        aria-label={`${reservation.businessName}에 ${reservation.petName} 정보 그만 보여 주기`}>
        {busy ? '멈추는 중' : '그만 보여 주기'}
      </button>
    </li>
  )
}
