import { Link, useSearchParams } from 'react-router'
import { ArrowLeft, PawPrint, Stethoscope } from 'lucide-react'
import { type Reservation, isActive, koreanNow } from '../../api/reservations'
import GuardianReservationItem from './GuardianReservationItem'
import useMyReservations from './useMyReservations'
import styles from './PetNotebook.module.scss'

type View = 'upcoming' | 'past' | 'closed'

const views: { id: View; label: string; empty: string; pick: (item: Reservation, now: string) => boolean }[] = [
  { id: 'upcoming', label: '다가오는 예약', empty: '다가오는 예약이 없어요.', pick: (item, now) => isActive(item, now) },
  {
    id: 'past', label: '지난 예약', empty: '지난 예약이 없어요.',
    pick: (item, now) => (item.status === 'requested' || item.status === 'confirmed') && item.startsAt <= now,
  },
  {
    id: 'closed', label: '거절·취소', empty: '거절되거나 취소한 예약이 없어요.',
    pick: (item) => item.status === 'declined' || item.status === 'canceled',
  },
]

/** 내 예약 전체. 확인 중·확정된 다가오는 예약, 지난 예약, 거절·취소된 예약을 나눠 본다. */
export function Component() {
  const { items, error, replace } = useMyReservations()
  const [params, setParams] = useSearchParams()
  const view = views.find(({ id }) => id === params.get('view')) ?? views[0]
  const now = koreanNow()
  const shown = items?.filter((item) => view.pick(item, now)) ?? []

  return (
    <main className={`${styles.page} ${styles.narrow}`}>
      <header className={styles.header}>
        <span><PawPrint size={19} aria-hidden="true" /> 펫생</span>
        <nav className={styles.headerActions} aria-label="주요 메뉴">
          <Link to="/home"><ArrowLeft size={16} aria-hidden="true" /> 내 수첩</Link>
          <Link to="/places"><Stethoscope size={16} aria-hidden="true" /> 병원 찾기</Link>
        </nav>
      </header>
      <div className={styles.heading}>
        <h1>내 예약</h1>
      </div>
      <div className={styles.tabs} role="tablist" aria-label="예약 보기">
        {views.map(({ id, label, pick }) => (
          <button key={id} type="button" role="tab" aria-selected={view.id === id}
            onClick={() => setParams(id === 'upcoming' ? {} : { view: id }, { replace: true })}>
            {label}{items && <span>{items.filter((item) => pick(item, now)).length}</span>}
          </button>
        ))}
      </div>
      <section className={styles.panel} aria-label={view.label}>
        {error ? <p className={styles.error} role="alert">{error}</p>
          : !items ? <p className={styles.muted} role="status">불러오는 중이에요.</p>
            : shown.length === 0 ? <p className={styles.muted}>{view.empty}</p>
              : (
                <ul className={styles.reservations}>
                  {shown.map((item) => <GuardianReservationItem key={item.id} reservation={item} onChanged={replace} />)}
                </ul>
              )}
      </section>
    </main>
  )
}
