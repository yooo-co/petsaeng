import { useState } from 'react'
import type { NotebookEntry, Pet } from '../../api/petNotebook'
import Modal from '../../components/Modal'
import NotebookForm from './NotebookForm'

/** 무엇을 편집하는지. entry가 있으면 수정, 없으면 추가(petId가 없으면 창에서 반려동물을 고른다) */
export type EntryEditing = { kind: NotebookEntry['kind']; entry?: NotebookEntry; petId?: string }

/** 기록·일정을 추가하거나 고치는 창 */
export default function EntryEditor({ editing, pets, close, onSaved, onDeleted }: {
  editing: EntryEditing | null
  pets: Pet[]
  close: () => void
  onSaved: (entry: NotebookEntry) => void
  onDeleted: (id: string) => void
}) {
  const [busy, setBusy] = useState(false)
  const manageable = pets.filter((pet) => pet.canManagePet)
  const petId = editing?.entry?.petId ?? editing?.petId ?? (manageable.length === 1 ? manageable[0].id : '')
  const pet = pets.find(({ id }) => id === petId)
  return (
    <Modal open={!!editing} onClose={close} dismissible={!busy}
      title={[pet?.name, editing?.kind === 'schedule' ? '일정' : '기록', !editing?.entry ? '추가' : editing.entry.writtenBy ? '' : '수정'].filter(Boolean).join(' ')}>
      {editing && (
        <NotebookForm mode={editing.kind} pet={pet} pets={manageable} entry={editing.entry} close={close}
          onEntry={onSaved} onDeleted={onDeleted} busy={busy} setBusy={setBusy} />
      )}
    </Modal>
  )
}
