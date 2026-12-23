import { Link } from 'react-router'
import { useEffect, useMemo, useState, type SubmitEvent } from 'react'
import { type Notebook, notebookEndpoint } from '../api/petNotebook'
import { apiFetch } from '../api/http'
import type { Place } from '../api/places'
import {
  type Reservation, type ReservationTimes, koreanDate, placeAvailability, requestReservation, toDateTimes, usesSlots,
} from '../api/reservations'
import { type SpeciesChoice, guardianSpecies } from '../api/species'
import ReservationServiceFields from './ReservationServiceFields'
import PetSpeciesField from './PetSpeciesField'
import ReservationTimeFields from './ReservationTimeFields'
import styles from './ReservationForm.module.scss'

const otherPet = '__other__'

/** 지금은 보호자가 강아지만 예약을 요청할 수 있어서 강아지로 채워 둔다. 종을 열면 고르게 한다. */
const defaultSpecies: SpeciesChoice = { code: guardianSpecies[0], note: '' }

/**
 * 업체 찾기에서 보내는 예약 요청(보호자). 업체가 확정해야 예약이 된다.
 * 로그인하지 않았으면 로그인 안내를 보여 준다.
 * previous: 다시 예약할 때 앞선 예약. 반려동물·서비스·남긴 말을 그대로 채워 둔다.
 */
export default function ReservationRequestForm({ place, previous, onClose, onRequested }: {
  place: Pick<Place, 'id' | 'name'> & { category: string }
  previous?: Reservation
  onClose: () => void
  onRequested: (reservation: Reservation) => void
}) {
  const [state, setState] = useState<'loading' | 'ready' | 'signedOut' | 'error'>('loading')
  const [pets, setPets] = useState<Notebook['pets']>([])
  const [petChoice, setPetChoice] = useState('')
  const [times, setTimes] = useState<ReservationTimes>({ startDate: koreanDate(1), startTime: '10:00', endDate: '', endTime: '' })
  const availability = useMemo(() => usesSlots(place.category) ? placeAvailability(place.id) : undefined,
    [place.category, place.id])
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [species, setSpecies] = useState<SpeciesChoice>(defaultSpecies)

  useEffect(() => {
    const controller = new AbortController()
    apiFetch(notebookEndpoint, { cache: 'no-store', signal: controller.signal }).then(async (response) => {
      if (response.status === 401) {
        setState('signedOut')
        return
      }
      if (!response.ok) throw new Error()
      const notebook: Notebook = await response.json()
      setPets(notebook.pets)
      const samePet = notebook.pets.find((pet) => pet.id === previous?.petId)
      setPetChoice(samePet?.id ?? (previous ? otherPet : notebook.pets[0]?.id ?? otherPet))
      setState('ready')
    }).catch(() => {
      if (!controller.signal.aborted) setState('error')
    })
    return () => controller.abort()
  }, [previous])

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const text = (name: string) => String(form.get(name) ?? '').trim() || null
    setSaving(true)
    setError('')
    try {
      onRequested(await requestReservation(place.id, {
        petId: petChoice === otherPet ? null : petChoice,
        petName: petChoice === otherPet ? text('petName') : null,
        ...toDateTimes(times),
        serviceName: text('serviceName'),
        note: text('note'),
        petSpecies: species.code,
        petSpeciesNote: null,
      }))
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '예약을 요청하지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  if (state === 'signedOut') {
    return (
      <div className={styles.form}>
        <p className={styles.hint}>예약은 펫생에 로그인한 보호자만 요청할 수 있어요.</p>
        <div className={styles.actions}>
          <button type="button" onClick={onClose}>닫기</button>
          <Link to="/" className={styles.linkButton}>로그인하러 가기</Link>
        </div>
      </div>
    )
  }

  if (state !== 'ready') {
    return <p role={state === 'error' ? 'alert' : 'status'} className={styles.hint}>
      {state === 'error' ? '불러오지 못했어요. 잠시 후 다시 시도해 주세요.' : '불러오는 중이에요.'}
    </p>
  }

  return (
    <form className={styles.form} onSubmit={(event) => void submit(event)}>
      <p className={styles.hint}>
        <strong>{place.name}</strong>에 예약을 요청해요. 병원이 확인하고 확정하면 내 수첩의 &lsquo;내 예약&rsquo;에서 볼 수 있어요.
      </p>
      <fieldset className={styles.choices}>
        <legend>반려동물</legend>
        {pets.map((pet) => (
          <label key={pet.id}>
            <input type="radio" name="pet" checked={petChoice === pet.id} onChange={() => setPetChoice(pet.id)} />
            {pet.name}
          </label>
        ))}
        <label>
          <input type="radio" name="pet" checked={petChoice === otherPet} onChange={() => setPetChoice(otherPet)} />
          {pets.length ? '다른 반려동물' : '이름 직접 쓰기'}
        </label>
      </fieldset>
      {petChoice === otherPet && (
        <label className={styles.field}>반려동물 이름
          <input name="petName" required maxLength={60} autoComplete="off" defaultValue={previous?.petName ?? ''} />
        </label>
      )}
      <PetSpeciesField value={species} onChange={setSpecies} only={guardianSpecies} />
      <ReservationTimeFields category={place.category} times={times} onChange={setTimes} minDate={koreanDate()}
        availability={availability} />
      <ReservationServiceFields category={place.category} defaultService={previous?.serviceName}
        defaultNote={previous?.requestNote}
        noteLabel={place.category === 'hospital' ? '병원에 남길 말' : '업체에 남길 말'} />
      {error && <p className={styles.error} role="alert">{error}</p>}
      <div className={styles.actions}>
        <button type="button" className="cancel-button" onClick={onClose} disabled={saving}>취소</button>
        <button type="submit" disabled={saving}>{saving ? '요청 중' : '예약 요청'}</button>
      </div>
    </form>
  )
}
