import { useState, type SubmitEvent } from 'react'
import { Plus, Weight } from 'lucide-react'
import { formatDate, localDate } from '../../api/petNotebook'
import type { Pet } from '../../api/petNotebook'
import { type PetWeight, deleteWeight, saveWeight, weightChange } from '../../api/petWeights'
import DateField from '../../components/DateField'
import Modal from '../../components/Modal'
import EditorButtons from './EditorButtons'
import WeightChart from './WeightChart'
import styles from './PetWeights.module.scss'
import notebookStyles from './PetNotebook.module.scss'

/** 바로 앞에 잰 것과의 차이. 늘고 준 것은 좋고 나쁨이 아니라서 색을 쓰지 않는다. */
function Change({ now, before }: { now: PetWeight; before?: PetWeight }) {
  const change = before ? weightChange(now, before) : 0
  if (!change) return null
  return (
    <span className={styles.change}>
      <span aria-hidden="true">{change > 0 ? '▲' : '▼'}</span> {Math.abs(change)}kg
      <span className="sr-only">{change > 0 ? ' 늘었어요' : ' 줄었어요'}</span>
    </span>
  )
}

/** 반려동물 정보의 몸무게 한 줄. 누르면 변화와 적기 창이 열린다. */
export default function PetWeights({ pet, onChanged }: {
  pet: Pet
  onChanged: (petId: string, weights: PetWeight[]) => void
}) {
  const [open, setOpen] = useState(false)
  // 적는 중이면 'new', 고치는 중이면 그 몸무게
  const [editing, setEditing] = useState<PetWeight | 'new' | null>(null)
  const [busy, setBusy] = useState(false)
  // 새 서버가 뜨기 전에 잠깐 이전 서버의 응답을 받으면 목록이 없다.
  const weights = pet.weights ?? []
  const latest = weights.at(0)
  if (!latest && !pet.canManagePet) return null

  function close() {
    setOpen(false)
    setEditing(null)
  }

  return (
    <>
      <button type="button" className={styles.summary} aria-haspopup="dialog" onClick={() => {
        setEditing(latest ? null : 'new')
        setOpen(true)
      }}>
        <Weight size={16} aria-hidden="true" />
        {latest ? (
          <>
            <span>몸무게 <strong>{latest.kg}kg</strong></span>
            <Change now={latest} before={weights[1]} />
          </>
        ) : <span>몸무게 적기</span>}
      </button>
      <Modal open={open} dismissible={!busy} onClose={close}
        title={`${pet.name} 몸무게${!editing ? '' : editing === 'new' ? ' 적기' : ' 수정'}`}>
        {editing ? (
          <WeightForm petId={pet.id} weight={editing === 'new' ? undefined : editing} busy={busy} setBusy={setBusy}
            close={() => weights.length ? setEditing(null) : close()}
            onSaved={(saved) => {
              onChanged(pet.id, saved)
              setEditing(null)
              if (!saved.length) setOpen(false)
            }} />
        ) : (
          <div className={styles.history}>
            {weights.length > 1 && <WeightChart weights={weights} />}
            <ul>
              {weights.map((weight, index) => {
                const line = (
                  <>
                    <time dateTime={weight.date}>{formatDate(weight.date)}</time>
                    <strong>{weight.kg}kg</strong>
                    <Change now={weight} before={weights[index + 1]} />
                  </>
                )
                return (
                  <li key={weight.id}>
                    {pet.canManagePet ? (
                      <button type="button" onClick={() => setEditing(weight)}>{line}<span className="sr-only">수정</span></button>
                    ) : <div>{line}</div>}
                  </li>
                )
              })}
            </ul>
            <div className={styles.actions}>
              <button type="button" onClick={close}>닫기</button>
              {pet.canManagePet && (
                <button type="button" className={styles.add} onClick={() => setEditing('new')}>
                  <Plus size={16} aria-hidden="true" /> 몸무게 적기
                </button>
              )}
            </div>
          </div>
        )}
      </Modal>
    </>
  )
}

function WeightForm({ petId, weight, busy, setBusy, close, onSaved }: {
  petId: string
  weight?: PetWeight
  busy: boolean
  setBusy: (busy: boolean) => void
  close: () => void
  onSaved: (weights: PetWeight[]) => void
}) {
  const [date, setDate] = useState(weight?.date ?? localDate())
  const [error, setError] = useState('')

  async function send(request: () => Promise<PetWeight[]>) {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      onSaved(await request())
    } catch (failure) {
      setError(failure instanceof Error && failure.message ? failure.message : '저장하지 못했어요. 다시 시도해 주세요.')
    } finally {
      setBusy(false)
    }
  }

  function save(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const text = String(new FormData(event.currentTarget).get('kg') ?? '').trim().replace(',', '.')
    const kg = Number(text)
    if (!/^\d{1,3}(\.\d{1,2})?$/.test(text) || kg <= 0 || kg > 150) {
      setError('몸무게를 숫자로 적어 주세요. 예: 5.4')
      return
    }
    void send(() => saveWeight(petId, { kg, date }, weight?.id))
  }

  return (
    <form className={notebookStyles.editor} onSubmit={save}>
      <label>몸무게 (kg)
        <input name="kg" inputMode="decimal" autoComplete="off" required maxLength={6} placeholder="예: 5.4"
          defaultValue={weight?.kg} />
      </label>
      <label>잰 날짜<DateField value={date} onChange={setDate} max={localDate()} /></label>
      {!weight && <p className={notebookStyles.muted}>하루에 하나만 남아요. 같은 날 다시 적으면 새 값으로 바뀌어요.</p>}
      {error && <p className={notebookStyles.error} role="alert">{error}</p>}
      <EditorButtons busy={busy} onClose={close} what="기록"
        onDelete={weight && (() => void send(() => deleteWeight(weight.id)))} />
    </form>
  )
}
