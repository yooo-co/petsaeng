import { Link } from 'react-router'
import { useEffect, useMemo, useState, type SubmitEvent } from 'react'
import { type Notebook, notebookEndpoint } from '../api/petNotebook'
import { apiFetch } from '../api/http'
import type { Place } from '../api/places'
import {
  type Reservation, type ReservationTimes, koreanDate, placeAvailability, requestReservation, toDateTimes, usesSlots,
} from '../api/reservations'
import {
  type ShareItem, basicShareItems, getShareRanges, shareCounts, shareItemLabels,
} from '../api/petSharing'
import { type SpeciesChoice, guardianSpecies } from '../api/species'
import ReservationServiceFields from './ReservationServiceFields'
import PetSharingFields, { PetSharingTerms } from './PetSharingFields'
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
  const [notebook, setNotebook] = useState<Notebook | null>(null)
  const [petChoice, setPetChoice] = useState('')
  const [times, setTimes] = useState<ReservationTimes>({ startDate: koreanDate(1), startTime: '10:00', endDate: '', endTime: '' })
  const availability = useMemo(() => usesSlots(place.category) ? placeAvailability(place.id) : undefined,
    [place.category, place.id])
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [species, setSpecies] = useState<SpeciesChoice>(defaultSpecies)
  const [shared, setShared] = useState<ShareItem[]>(basicShareItems)
  // 동의는 미리 켜 두지 않는다. 보호자가 직접 눌러야 정보를 보낸다.
  const [agreed, setAgreed] = useState(false)
  const [choosing, setChoosing] = useState(false)
  const pets = notebook?.pets ?? []
  // 읽기만 할 수 있는 가족은 주인 대신 정보를 넘길 수 없다.
  const sharablePet = pets.find((pet) => pet.id === petChoice && pet.canManagePet)

  useEffect(() => {
    const controller = new AbortController()
    apiFetch(notebookEndpoint, { cache: 'no-store', signal: controller.signal }).then(async (response) => {
      if (response.status === 401) {
        setState('signedOut')
        return
      }
      if (!response.ok) throw new Error()
      const found: Notebook = await response.json()
      setNotebook(found)
      const samePet = found.pets.find((pet) => pet.id === previous?.petId)
      setPetChoice(samePet?.id ?? (previous ? otherPet : found.pets[0]?.id ?? otherPet))
      setState('ready')
    }).catch(() => {
      if (!controller.signal.aborted) setState('error')
    })
    // 설정에서 정해 둔 범위로 채운다. 못 불러와도 기본 범위로 예약할 수 있다.
    getShareRanges(controller.signal).then((ranges) => setShared(ranges[place.category] ?? basicShareItems))
      .catch(() => {})
    return () => controller.abort()
  }, [previous, place.category])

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
        sharedItems: sharablePet && agreed ? shared : [],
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
            <input type="radio" name="pet" checked={petChoice === pet.id} onChange={() => {
              setPetChoice(pet.id)
              setAgreed(false)
            }} />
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
      {sharablePet && notebook && (
        <fieldset className={styles.share}>
          <legend>병원에 보여 줄 {sharablePet.name} 정보 <small>(선택)</small></legend>
          <div className={styles.shareSummary}>
            <p>{shared.length ? shareItemLabels(shared) : '고른 정보가 없어요.'}</p>
            <button type="button" aria-expanded={choosing} onClick={() => setChoosing((open) => !open)}>
              {choosing ? '접기' : '이번만 바꾸기'}
            </button>
          </div>
          {choosing && (
            <PetSharingFields items={shared} counts={shareCounts(notebook, sharablePet.id)} onChange={(next) => {
              setShared(next)
              // 항목이 달라졌으니 다시 확인하고 동의하게 한다.
              setAgreed(false)
            }} />
          )}
          <PetSharingTerms businessName={place.name} />
          <label className={styles.agree}>
            <input type="checkbox" checked={agreed && shared.length > 0} disabled={shared.length === 0}
              onChange={(event) => setAgreed(event.target.checked)} />
            {sharablePet.name} 정보 {shared.length}가지를 보여 주는 데 동의해요
          </label>
        </fieldset>
      )}
      {error && <p className={styles.error} role="alert">{error}</p>}
      <div className={styles.actions}>
        <button type="button" className="cancel-button" onClick={onClose} disabled={saving}>취소</button>
        <button type="submit" disabled={saving}>{saving ? '요청 중' : '예약 요청'}</button>
      </div>
    </form>
  )
}
