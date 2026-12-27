import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { apiFetch } from '../../api/http'
import { subscribeMyReservations } from '../../api/myReservationEvents'
import { notebookEndpoint } from '../../api/petNotebook'
import type { Notebook, NotebookEntry, Pet } from '../../api/petNotebook'

/** 수첩(반려동물, 기록·일정, 확정 예약)을 불러오고, 고친 것을 화면에 바로 반영한다. */
export default function useNotebook() {
  const navigate = useNavigate()
  const [notebook, setNotebook] = useState<Notebook | null>(null)
  const [failed, setFailed] = useState(false)
  const [version, setVersion] = useState(0)
  // 화면을 보는 동안 병원이 방문 기록을 보내면 알린다.
  const [recordArrived, setRecordArrived] = useState(false)
  // 방금 '했어요'를 눌러 기록으로 바꾼 일정의 제목
  const [completed, setCompleted] = useState('')
  const reload = useCallback(() => setVersion((previous) => previous + 1), [])

  useEffect(() => {
    const controller = new AbortController()
    async function load() {
      try {
        const response = await apiFetch(notebookEndpoint, { cache: 'no-store', signal: controller.signal })
        if (controller.signal.aborted) return
        if (response.status === 401) {
          navigate('/', { replace: true })
          return
        }
        if (!response.ok) throw new Error()
        const result: Notebook = await response.json()
        if (!controller.signal.aborted) setNotebook(result)
      } catch {
        if (!controller.signal.aborted) setFailed(true)
      }
    }
    void load()
    return () => controller.abort()
  }, [version, navigate])

  // 업체가 예약을 확정·변경·취소하면 다가오는 일정도 바로 맞춘다.
  useEffect(() => subscribeMyReservations((type) => {
    if (type === 'recorded') setRecordArrived(true)
    reload()
  }), [reload])

  function changePets(change: (pets: Pet[]) => Pet[]) {
    setNotebook((previous) => previous && { ...previous, pets: change(previous.pets) })
  }

  function changeEntries(change: (entries: NotebookEntry[]) => NotebookEntry[]) {
    setNotebook((previous) => previous && { ...previous, entries: change(previous.entries) })
  }

  /** 새 기록·일정이면 넣고, 있던 것이면 바꾼다 */
  const saveEntry = (saved: NotebookEntry) => changeEntries((entries) => entries.some(({ id }) => id === saved.id)
    ? entries.map((entry) => entry.id === saved.id ? saved : entry) : [saved, ...entries])

  return {
    notebook,
    failed,
    recordArrived,
    completed,
    reload,
    addPet: (added: Pet) => changePets((pets) => [...pets, added]),
    updatePet: (id: string, changed: Partial<Pet>) => changePets((pets) => pets
      .map((pet) => pet.id === id ? { ...pet, ...changed } : pet)),
    saveEntry,
    completeEntry: (saved: NotebookEntry) => {
      saveEntry(saved)
      setCompleted(saved.title)
    },
    removeEntry: (id: string) => changeEntries((entries) => entries.filter((entry) => entry.id !== id)),
  }
}
