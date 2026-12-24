import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { ChevronLeft, Plus, Search } from 'lucide-react'
import { categoryLabels, categoryOptions } from '../../api/petNotebook'
import type { NotebookEntry } from '../../api/petNotebook'
import Select from '../../components/Select'
import EntryEditor, { type EntryEditing } from './EntryEditor'
import GuardianShell from './GuardianShell'
import NotebookEntryRow from './NotebookEntryRow'
import UpcomingList from './UpcomingList'
import { type UpcomingItem, pastEntries, upcomingItems } from './notebookLists'
import useNotebook from './useNotebook'
import styles from './PetNotebook.module.scss'

/** 드롭다운 항목에는 빈 값을 못 써서 '전체'를 이 값으로 대신한다. */
const all = '__all__'

const entryText = (entry: NotebookEntry) => [entry.title, entry.notes, categoryLabels[entry.category], entry.date]
const upcomingText = (item: UpcomingItem) => item.type === 'entry' ? entryText(item.entry)
  : [item.reservation.businessName, item.reservation.petName, item.reservation.serviceName, item.at.slice(0, 10)]

/** 일정·기록 전체. 다가오는 일정과 과거 이력을 나눠 보고, 반려동물·분류·검색어로 찾는다. */
export function Component() {
  const { notebook, failed, saveEntry, removeEntry } = useNotebook()
  const [params, setParams] = useSearchParams()
  const [search, setSearch] = useState('')
  const [category, setCategory] = useState('')
  const [editing, setEditing] = useState<EntryEditing | null>(null)
  const past = params.get('view') === 'past'
  const pets = notebook?.pets ?? []
  const pet = pets.find(({ id }) => id === params.get('pet'))
  const query = search.trim().toLocaleLowerCase()
  const matches = (text: (string | null)[]) => text.join(' ').toLocaleLowerCase().includes(query)

  const upcoming = notebook ? upcomingItems(notebook, pet?.id) : []
  const history = notebook ? pastEntries(notebook, pet?.id) : []
  const shownUpcoming = upcoming.filter((item) => matches(upcomingText(item)))
  const shownHistory = history.filter((entry) => (!category || entry.category === category) && matches(entryText(entry)))
  const canAdd = pet ? pet.canManagePet : pets.some((item) => item.canManagePet)
  const label = past ? '기록' : '일정'

  function change(key: 'view' | 'pet', value: string) {
    setParams((previous) => {
      const next = new URLSearchParams(previous)
      if (value) next.set(key, value)
      else next.delete(key)
      return next
    }, { replace: true })
  }

  const edit = (entry: NotebookEntry) => setEditing({ kind: entry.kind, entry })

  return (
    <GuardianShell title="일정·기록">
      <Link className={`${styles.moreLink} ${styles.backLink}`} to={pet ? `/home?pet=${pet.id}` : '/home'}>
        <ChevronLeft size={16} aria-hidden="true" /> 내 수첩
      </Link>
      <div className={styles.reservationFilters}>
        <div className={styles.tabs} role="tablist" aria-label="일정·기록 보기">
          <button type="button" role="tab" aria-selected={!past} onClick={() => change('view', '')}>
            다가오는 일정{notebook && <span>{upcoming.length}</span>}
          </button>
          <button type="button" role="tab" aria-selected={past} onClick={() => change('view', 'past')}>
            과거 이력{notebook && <span>{history.length}</span>}
          </button>
        </div>
        {pets.length > 1 && (
          <div className={styles.petFilter}>
            <Select label="반려동물" value={pet?.id ?? all} onChange={(value) => change('pet', value === all ? '' : value)}
              options={[{ value: all, label: '전체 반려동물' }, ...pets.map(({ id, name }) => ({ value: id, label: name }))]} />
          </div>
        )}
      </div>
      <section className={styles.panel} aria-labelledby="entries-title">
        <div className={styles.sectionHeading}>
          <h2 id="entries-title">{past ? '과거 이력' : '다가오는 일정'}</h2>
          {canAdd && (
            <button className={styles.quickAdd} type="button" aria-label={`${label} 추가`}
              onClick={() => setEditing({ kind: past ? 'record' : 'schedule', petId: pet?.id })}>
              <Plus size={19} aria-hidden="true" />
            </button>
          )}
        </div>
        <div className={styles.filters}>
          <label className={styles.search}>
            <Search size={18} aria-hidden="true" />
            <input type="search" aria-label={`${label} 검색`} placeholder="제목, 메모 또는 날짜로 검색"
              value={search} onChange={(event) => setSearch(event.target.value)} />
          </label>
          {past && (
            <Select label="분류" value={category || all} options={[{ value: all, label: '전체 분류' }, ...categoryOptions]}
              onChange={(value) => setCategory(value === all ? '' : value)} />
          )}
        </div>
        {failed ? <p className={styles.error} role="alert">일정과 기록을 불러올 수 없어요. 새로고침해 주세요.</p>
          : !notebook ? <p className={styles.muted} role="status">불러오는 중이에요.</p>
            : (past ? shownHistory : shownUpcoming).length === 0 ? (
              <p className={styles.muted} role="status">
                {query || past && category ? '검색 결과가 없어요.' : past ? '아직 저장된 과거 이력이 없어요.' : '다가오는 일정이 없어요.'}
              </p>
            ) : past ? (
              <ul className={styles.entries}>
                {shownHistory.map((entry) => (
                  <NotebookEntryRow key={entry.id} entry={entry} showPet={!pet && pets.length > 1} onEdit={edit}
                    pet={pets.find(({ id }) => id === entry.petId)} />
                ))}
              </ul>
            ) : <UpcomingList items={shownUpcoming} pets={pets} onEdit={edit} />}
      </section>
      <EntryEditor editing={editing} pets={pets} close={() => setEditing(null)} onSaved={saveEntry} onDeleted={removeEntry} />
    </GuardianShell>
  )
}
