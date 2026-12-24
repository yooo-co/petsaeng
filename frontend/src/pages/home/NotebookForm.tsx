import { useNavigate } from 'react-router'
import { useState } from 'react'
import type { SubmitEvent } from 'react'
import { deleteEntry, localDate, neuterOption, parseNeutered, postNotebook, sexLabels, categoryOptions, neuterOptions, updateEntry } from '../../api/petNotebook'
import type { NotebookEntry, Pet, RegistryAnimal } from '../../api/petNotebook'
import styles from './PetNotebook.module.scss'
import Select from '../../components/Select'
import DateField from '../../components/DateField'
import EditorButtons from './EditorButtons'

type Props = {
  mode: 'pet' | 'record' | 'schedule'
  pet?: Pet
  /** 어느 반려동물의 기록인지 정해지지 않았을 때(pet이 없을 때) 고를 수 있는 반려동물 */
  pets?: Pet[]
  close: () => void
  onPet?: (pet: Pet) => void
  onEntry?: (entry: NotebookEntry) => void
  /** 저장·삭제 중인지. 그동안 모달이 Esc와 바깥 클릭으로 닫히지 않게 화면이 들고 있는다. */
  busy: boolean
  setBusy: (busy: boolean) => void
  /** 고칠 기록·일정. 있으면 그 값으로 채우고 저장하면 고친다. */
  entry?: NotebookEntry
  onDeleted?: (id: string) => void
}

/** 모달 안에 들어가는 폼: 반려동물 등록, 기록·일정 추가와 수정. 제목은 모달이 보여 준다. */
export default function NotebookForm({ mode, pet, pets = [], close, onPet, onEntry, busy, setBusy, entry, onDeleted }: Props) {
  const navigate = useNavigate()
  const [error, setError] = useState('')
  const [number, setNumber] = useState('')
  const [registryAnimal, setRegistryAnimal] = useState<RegistryAnimal | null>(null)
  const [checking, setChecking] = useState(false)
  const isPet = mode === 'pet'
  const isSchedule = mode === 'schedule'
  const today = localDate()
  // 지난 일정의 메모만 고칠 때는 원래 날짜를 그대로 둘 수 있다.
  const minDate = isSchedule ? (entry && entry.date < today ? entry.date : today) : undefined
  const maxDate = isSchedule ? undefined : (entry && entry.date > today ? entry.date : today)
  const [date, setDate] = useState(entry?.date ?? today)

  async function verifyNumber() {
    if (checking) return
    if (!/^[0-9]{15}$/.test(number)) {
      setError('동물등록번호 숫자 15자리를 입력해 주세요.')
      return
    }
    setChecking(true)
    setError('')
    try {
      const response = await postNotebook('/registration/verify', { registrationNumber: number })
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (response.ok) {
        setRegistryAnimal(await response.json())
      } else if (response.status === 409) {
        setError('이미 수첩에 등록된 동물등록번호예요. 보호자에게 가족 초대를 요청해 주세요.')
      } else if (response.status === 403) {
        setError('현재는 강아지만 등록할 수 있어요.')
      } else if (response.status === 422) {
        setError('등록 정보를 확인할 수 없어요. 번호와 등록된 보호자 정보가 본인확인 정보와 일치하는지 확인해 주세요.')
      } else if (response.status === 503) {
        setError('동물등록번호 조회가 아직 연결되지 않았어요.')
      } else {
        setError('등록 정보를 확인할 수 없어요. 잠시 후 다시 시도해 주세요.')
      }
    } catch {
      setError('등록번호 조회 서버에 연결할 수 없어요. 다시 시도해 주세요.')
    } finally {
      setChecking(false)
    }
  }

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    if (isPet && !registryAnimal) {
      await verifyNumber()
      return
    }

    const { petId = pet?.id, ...data } = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    setError('')
    try {
      const response = await (isPet
        ? postNotebook('/pets', { ...data, species: 'dog', birthDate: data.birthDate || null,
          registrationNumber: number, neutered: parseNeutered(data.neutered ?? null) })
        : entry ? updateEntry(entry.id, data)
          : postNotebook(`/pets/${petId}/entries`, { ...data, kind: mode }))
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (!response.ok) {
        if (isPet && (response.status === 412 || response.status === 409)) {
          setRegistryAnimal(null)
          setError(response.status === 409 ? '이미 수첩에 등록된 동물등록번호예요.'
            : '등록번호 확인이 만료됐어요. 다시 확인해 주세요.')
        } else {
          setError(response.status === 400 ? '입력한 내용을 확인해 주세요.' : '저장할 수 없어요. 다시 시도해 주세요.')
        }
        return
      }
      if (isPet) onPet?.(await response.json())
      else onEntry?.(await response.json())
      close()
    } catch {
      setError('저장할 수 없어요. 다시 시도해 주세요.')
    } finally {
      setBusy(false)
    }
  }

  async function remove() {
    if (busy || !entry) return
    setBusy(true)
    setError('')
    try {
      const response = await deleteEntry(entry.id)
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (!response.ok && response.status !== 404) throw new Error()
      onDeleted?.(entry.id)
      close()
    } catch {
      setError('지우지 못했어요. 다시 시도해 주세요.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className={styles.editor} onSubmit={submit}>
      {isPet ? (
        <>
          <div className={styles.registrationLookup}>
            <label htmlFor="pet-registration-number">동물등록번호</label>
            <div>
              <input id="pet-registration-number" inputMode="numeric" autoComplete="off"
                value={number} onChange={(event) => {
                  setNumber(event.target.value.replace(/[^0-9]/g, '').slice(0, 15))
                  setRegistryAnimal(null)
                  setError('')
                }} readOnly={checking || busy} placeholder="숫자 15자리" autoFocus
                aria-describedby="pet-registration-hint" />
              {!registryAnimal && <button type="button" disabled={checking} onClick={() => void verifyNumber()}>
                {checking ? '확인 중' : '등록번호 확인'}
              </button>}
            </div>
            <p id="pet-registration-hint">강아지 동물등록번호를 입력하면 가입 시 본인확인한 이름과 생년월일로 조회해요.</p>
            {registryAnimal && <p role="status" className={styles.registrationConfirmed}>등록번호를 확인했어요.</p>}
          </div>
          {registryAnimal && (
            <>
              <label>이름<input name="name" required maxLength={60}
                defaultValue={registryAnimal.name ?? ''} readOnly={Boolean(registryAnimal.name)} /></label>
              <div className={styles.formGrid}>
                <label>생년월일<input name="birthDate" type="date" max={today}
                  defaultValue={registryAnimal.birthDate ?? ''} readOnly={Boolean(registryAnimal.birthDate)} /></label>
                <label>성별<input readOnly value={sexLabels[registryAnimal.sex ?? ''] ?? '정보 없음'} /></label>
                <label>품종<input readOnly value={registryAnimal.breed ?? '정보 없음'} /></label>
                <label>중성화 여부<Select name="neutered" options={neuterOptions}
                  defaultValue={neuterOption(registryAnimal.neutered)} /></label>
                <label>동물 종류<input readOnly value="강아지" /></label>
              </div>
            </>
          )}
        </>
      ) : entry?.writtenBy ? (
        <>
          <p className={styles.writtenTitle}><strong>{entry.title}</strong></p>
          <p className={styles.muted}>
            {entry.writtenBy}에서 남긴 기록이라 고칠 수 없어요. 내용이 다르면 병원에 고쳐 달라고 해 주세요.
          </p>
        </>
      ) : (
        <>
          {!pet && (
            <fieldset className={styles.careKinds}>
              <legend>반려동물</legend>
              {pets.map(({ id, name }) => (
                <label key={id}><input type="radio" name="petId" value={id} required />{name}</label>
              ))}
            </fieldset>
          )}
          <fieldset className={styles.careKinds}>
            <legend>분류</legend>
            {categoryOptions.map((option) => (
              <label key={option.value}>
                <input type="radio" name="category" value={option.value}
                  defaultChecked={option.value === (entry?.category ?? categoryOptions[0].value)} />
                {option.label}
              </label>
            ))}
          </fieldset>
          <label>제목<input name="title" required maxLength={100} defaultValue={entry?.title} /></label>
          <label>날짜<DateField name="date" value={date} onChange={setDate} min={minDate} max={maxDate} /></label>
          <label>메모 (선택)<textarea name="notes" rows={3} maxLength={1000} defaultValue={entry?.notes} /></label>
        </>
      )}
      {error && <p role="alert" className={styles.error}>{error}</p>}
      <EditorButtons busy={busy} onClose={close} submitLabel={isPet ? '반려동물 등록' : '저장'}
        canSubmit={isPet ? !!registryAnimal : !entry?.writtenBy} what={isSchedule ? '일정' : '기록'}
        onDelete={entry && (() => void remove())} />
    </form>
  )
}
