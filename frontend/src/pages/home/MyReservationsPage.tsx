import { useSearchParams } from 'react-router'
import { type Reservation, isActive, koreanNow } from '../../api/reservations'
import GuardianReservationItem from './GuardianReservationItem'
import useMyReservations from './useMyReservations'
import GuardianShell from './GuardianShell'
import Select from '../../components/Select'
import styles from './PetNotebook.module.scss'

type View = 'upcoming' | 'past' | 'closed'

const allPets = 'all'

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
  // 반려동물 고르기: 예약에 나온 반려동물들(목록에서 골라 예약한 것만. 이름만 적은 예약은 '전체'에서 본다)
  const pets = [...new Map((items ?? []).filter((item) => item.petId)
    .map((item) => [item.petId!, item.petName ?? '이름 없음'])).entries()]
  const petId = pets.some(([id]) => id === params.get('pet')) ? params.get('pet')! : ''
  const ofPet = items?.filter((item) => !petId || item.petId === petId) ?? []
  const shown = ofPet.filter((item) => view.pick(item, now))

  function change(key: 'view' | 'pet', value: string) {
    setParams((previous) => {
      const next = new URLSearchParams(previous)
      if (value) next.set(key, value)
      else next.delete(key)
      return next
    }, { replace: true })
  }

  return (
    <GuardianShell title="내 예약">
      <div className={styles.reservationFilters}>
        <div className={styles.tabs} role="tablist" aria-label="예약 보기">
          {views.map(({ id, label, pick }) => (
            <button key={id} type="button" role="tab" aria-selected={view.id === id}
              onClick={() => change('view', id === 'upcoming' ? '' : id)}>
              {label}{items && <span>{ofPet.filter((item) => pick(item, now)).length}</span>}
            </button>
          ))}
        </div>
        {pets.length > 1 && (
          <div className={styles.petFilter}>
            <Select label="반려동물" value={petId || allPets} onChange={(value) => change('pet', value === allPets ? '' : value)}
              options={[{ value: allPets, label: '전체 반려동물' }, ...pets.map(([value, label]) => ({ value, label }))]} />
          </div>
        )}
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
    </GuardianShell>
  )
}
