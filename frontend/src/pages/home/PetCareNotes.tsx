import { useState, type SubmitEvent } from 'react'
import { Plus, SquarePen, Trash2 } from 'lucide-react'
import { useNavigate } from 'react-router'
import { careNoteKinds, deleteCareNote, postNotebook, updateCareNote } from '../../api/petNotebook'
import type { CareNote, CareNoteKind, Pet } from '../../api/petNotebook'
import { apiError } from '../../api/http'
import Modal from '../../components/Modal'
import styles from './PetNotebook.module.scss'

const kindOf = (value: CareNoteKind) => careNoteKinds.find((kind) => kind.value === value)!
const order = (note: CareNote) => careNoteKinds.findIndex((kind) => kind.value === note.category)

/** 특이사항: 알레르기, 질병·약처럼 종류를 붙여 한 항목씩 적는다. 관리할 수 있는 사람만 추가·수정·삭제한다. */
export default function PetCareNotes({ pet, onChanged }: {
  pet: Pet
  onChanged: (petId: string, notes: CareNote[]) => void
}) {
  // 새로 적는 중이면 'new', 고치는 중이면 그 항목
  const [editing, setEditing] = useState<CareNote | 'new' | null>(null)
  const [busy, setBusy] = useState(false)
  // 새 서버가 뜨기 전에 잠깐 이전 서버의 응답을 받으면 목록이 없다.
  const notes = pet.careNotes ?? []

  function saved(note: CareNote) {
    const others = notes.some(({ id }) => id === note.id)
      ? notes.map((item) => item.id === note.id ? note : item) : [...notes, note]
    onChanged(pet.id, others.sort((a, b) => order(a) - order(b)))
    setEditing(null)
  }

  return (
    <section className={styles.panel} aria-labelledby="notebook-care-notes">
      <div className={styles.sectionHeading}>
        <h2 id="notebook-care-notes">특이사항</h2>
        {pet.canManagePet && (
          <button className={styles.quickAdd} type="button" aria-label="특이사항 추가" onClick={() => setEditing('new')}>
            <Plus size={19} aria-hidden="true" />
          </button>
        )}
      </div>
      {notes.length ? (
        <ul className={styles.careNotes}>
          {notes.map((note) => (
            <li key={note.id}>
              <span className={styles.careKind} data-kind={note.category}>{kindOf(note.category).label}</span>
              <p>{note.content}</p>
              {pet.canManagePet && (
                <button type="button" className={styles.entryMenuButton} aria-label={`${note.content} 수정`}
                  onClick={() => setEditing(note)}>
                  <SquarePen size={17} aria-hidden="true" />
                </button>
              )}
            </li>
          ))}
        </ul>
      ) : (
        <p className={styles.muted}>
          {pet.canManagePet ? '알레르기나 먹는 약, 조심할 점을 적어 두세요.' : '등록된 특이사항이 없어요.'}
        </p>
      )}
      <Modal open={editing !== null} title={editing === 'new' ? '특이사항 추가' : '특이사항 수정'}
        dismissible={!busy} onClose={() => setEditing(null)}>
        {editing && (
          <CareNoteForm petId={pet.id} note={editing === 'new' ? null : editing} busy={busy} setBusy={setBusy}
            close={() => setEditing(null)} onSaved={saved}
            onDeleted={(id) => {
              onChanged(pet.id, notes.filter((note) => note.id !== id))
              setEditing(null)
            }} />
        )}
      </Modal>
    </section>
  )
}

function CareNoteForm({ petId, note, busy, setBusy, close, onSaved, onDeleted }: {
  petId: string
  note: CareNote | null
  busy: boolean
  setBusy: (busy: boolean) => void
  close: () => void
  onSaved: (note: CareNote) => void
  onDeleted: (id: string) => void
}) {
  const navigate = useNavigate()
  const [category, setCategory] = useState<CareNoteKind>(note?.category ?? 'allergy')
  const [confirming, setConfirming] = useState(false)
  const [error, setError] = useState('')

  async function send(request: () => Promise<Response>, failed: string, done: (response: Response) => Promise<void> | void) {
    setBusy(true)
    setError('')
    try {
      const response = await request()
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (!response.ok) throw await apiError(response, failed)
      await done(response)
    } catch (reason) {
      setError(reason instanceof Error && reason.message ? reason.message : failed)
    } finally {
      setBusy(false)
    }
  }

  function save(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const data = { category, content: String(new FormData(event.currentTarget).get('content') ?? '').trim() }
    if (!data.content) {
      setError('내용을 적어 주세요.')
      return
    }
    void send(() => note ? updateCareNote(note.id, data) : postNotebook(`/pets/${petId}/care-notes`, data),
      '저장하지 못했어요. 다시 시도해 주세요.', async (response) => onSaved(await response.json()))
  }

  return (
    <form className={`${styles.editor} ${styles.editorInDialog}`} onSubmit={save}>
      <fieldset className={styles.careKinds}>
        <legend>종류</legend>
        {careNoteKinds.map((kind) => (
          <label key={kind.value}>
            <input type="radio" name="category" value={kind.value} checked={category === kind.value}
              onChange={() => setCategory(kind.value)} />
            {kind.label}
          </label>
        ))}
      </fieldset>
      <label>내용<textarea name="content" rows={3} maxLength={500} required defaultValue={note?.content}
        placeholder={kindOf(category).example} /></label>
      {error && <p className={styles.error} role="alert">{error}</p>}
      {confirming && note ? (
        <div className={styles.careConfirm}>
          <span>이 특이사항을 지울까요?</span>
          <button type="button" disabled={busy} onClick={() => setConfirming(false)}>아니요</button>
          <button type="button" className={styles.dangerButton} disabled={busy}
            onClick={() => void send(() => deleteCareNote(note.id), '지우지 못했어요. 다시 시도해 주세요.',
              () => onDeleted(note.id))}>{busy ? '지우는 중' : '지우기'}</button>
        </div>
      ) : (
        <div className={styles.buttons}>
          {note && <button type="button" className={styles.careDelete} disabled={busy}
            aria-label="특이사항 삭제" title="삭제" onClick={() => setConfirming(true)}>
            <Trash2 size={19} aria-hidden="true" />
          </button>}
          <button type="button" className="cancel-button" disabled={busy} onClick={close}>취소</button>
          <button type="submit" className={styles.primary} disabled={busy}>{busy ? '저장 중' : '저장'}</button>
        </div>
      )}
    </form>
  )
}
