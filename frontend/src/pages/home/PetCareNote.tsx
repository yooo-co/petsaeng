import { useNavigate } from 'react-router'
import { useState } from 'react'
import type { SubmitEvent } from 'react'
import { Plus, SquarePen } from 'lucide-react'
import { postNotebook } from '../../api/petNotebook'
import type { Pet } from '../../api/petNotebook'
import styles from './PetNotebook.module.scss'

export default function PetCareNote({ pet, onSaved }: {
  pet: Pet
  onSaved: (id: string, note: string) => void
}) {
  const navigate = useNavigate()
  const [editing, setEditing] = useState(false)
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  async function save(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (saving) return
    const note = String(new FormData(event.currentTarget).get('note') ?? '').trim()
    setSaving(true)
    setError('')
    try {
      const response = await postNotebook(`/pets/${pet.id}/care-note`, { note })
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (response.status === 404) {
        setError('특이사항을 수정할 권한이 없어요.')
        return
      }
      if (!response.ok) throw new Error()
      const saved: { note: string } = await response.json()
      onSaved(pet.id, saved.note)
      setEditing(false)
      setMessage('특이사항을 저장했어요.')
    } catch {
      setError('특이사항을 저장하지 못했어요. 다시 시도해 주세요.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <section className={styles.panel} aria-labelledby="notebook-care-note">
      <div className={styles.sectionHeading}>
        <h2 id="notebook-care-note">특이사항</h2>
        {pet.canManagePet && !editing && (
          <button className={pet.careNote ? styles.entryMenuButton : styles.quickAdd} type="button"
            aria-label={pet.careNote ? '특이사항 수정' : '특이사항 추가'} onClick={() => {
            setMessage('')
            setError('')
            setEditing(true)
          }}>
            {pet.careNote ? <SquarePen size={17} aria-hidden="true" /> : <Plus size={19} aria-hidden="true" />}
          </button>
        )}
      </div>
      {editing ? (
        <form className={styles.editor} onSubmit={save}>
          <label>돌봄 메모<textarea name="note" rows={3} maxLength={500} defaultValue={pet.careNote}
            placeholder="알레르기, 복용 중인 약, 돌봄 주의점 등" autoFocus /></label>
          <div className={styles.buttons}>
            <button type="button" disabled={saving} onClick={() => setEditing(false)}>닫기</button>
            <button type="submit" className={styles.primary} disabled={saving}>{saving ? '저장 중' : '저장'}</button>
          </div>
        </form>
      ) : pet.careNote ? (
        <p className={styles.careNote}>{pet.careNote}</p>
      ) : !pet.canManagePet && (
        <p className={styles.muted}>등록된 특이사항이 없어요.</p>
      )}
      {error && <p className={styles.error} role="alert">{error}</p>}
      {message && <p className={styles.muted} role="status">{message}</p>}
    </section>
  )
}
