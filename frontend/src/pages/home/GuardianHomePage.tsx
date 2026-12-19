import { Link, useNavigate } from 'react-router'
import { useEffect, useState } from 'react'
import { CalendarDays, Cat, Dog, PawPrint, Plus, Search, Stethoscope, UserRoundPlus } from 'lucide-react'
import { categoryLabels, formatDate, localDate, neuterLabels, neuterOption, notebookEndpoint, petPhotoUrl, sexLabels, speciesLabels, categoryOptions } from '../../api/petNotebook'
import type { Notebook, NotebookEntry, Pet, ScheduledReservation } from '../../api/petNotebook'
import { formatTime } from '../../api/reservations'
import NotebookEntryRow from './NotebookEntryRow'
import { logout } from '../../api/businessApplications'
import NotebookForm from './NotebookForm'
import Modal from '../../components/Modal'
import PetProfileEditor from './PetProfileEditor'
import PetCareNote from './PetCareNote'
import PetFamilySharing from './PetFamilySharing'
import MyReservations from './MyReservations'
import styles from './PetNotebook.module.scss'
import { apiFetch } from '../../api/http'
import Select from '../../components/Select'

/** 드롭다운 항목에는 빈 값을 못 써서 '전체 분류'를 이 값으로 대신한다. */
const allCategories = '__all__'

function PetAvatar({ pet, large = false }: { pet: Pet; large?: boolean }) {
  const Icon = pet.species === 'dog' ? Dog : pet.species === 'cat' ? Cat : PawPrint
  const photo = petPhotoUrl(pet)
  return (
    <span className={large ? `${styles.petIcon} ${styles.profileAvatar}` : styles.petIcon}>
      {photo ? <img src={photo} alt="" /> : <Icon size={large ? 28 : 20} aria-hidden="true" />}
    </span>
  )
}

export default function GuardianHomePage() {
  const navigate = useNavigate()
  const [notebook, setNotebook] = useState<Notebook | null>(null)
  const [selected, setSelected] = useState('')
  const [permissionsVersion, setPermissionsVersion] = useState(0)
  const [editor, setEditor] = useState<'pet' | 'record' | 'schedule' | 'profile' | null>(null)
  const [search, setSearch] = useState('')
  const [category, setCategory] = useState('')
  const [loadError, setLoadError] = useState(false)
  const [error, setError] = useState('')
  const [profileNotice, setProfileNotice] = useState('')
  const [familySharingPetId, setFamilySharingPetId] = useState<string | null>(null)
  const [loggingOut, setLoggingOut] = useState(false)
  const [petFormBusy, setPetFormBusy] = useState(false)
  const pet = notebook?.pets.find(({ id }) => id === selected)
  const today = localDate()
  const birthDate = pet?.birthDate
  const age = birthDate && birthDate <= today
    ? Number(today.slice(0, 4)) - Number(birthDate.slice(0, 4))
      - (today.slice(5) < birthDate.slice(5) ? 1 : 0)
    : null
  // 다가오는 일정: 직접 적은 일정과 병원이 확정한 예약을 날짜순으로 함께 보여 준다.
  const upcoming: ({ type: 'entry'; at: string; entry: NotebookEntry }
    | { type: 'reservation'; at: string; reservation: ScheduledReservation })[] = [
    ...(notebook?.entries.filter((entry) => entry.kind === 'schedule' && entry.date >= today)
      .map((entry) => ({ type: 'entry' as const, at: entry.date, entry })) ?? []),
    ...(notebook?.reservations.map((reservation) => ({ type: 'reservation' as const, at: reservation.startsAt, reservation })) ?? []),
  ].sort((left, right) => left.at.localeCompare(right.at))
  const query = search.trim().toLocaleLowerCase()
  const history = notebook?.entries.filter((entry) => entry.petId === selected
    && (entry.kind === 'record' || entry.date < today)
    && (!category || category === entry.category)
    && [entry.title, entry.notes, categoryLabels[entry.category], entry.date].join(' ').toLocaleLowerCase().includes(query))
    .sort((left, right) => right.date.localeCompare(left.date)) ?? []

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
        if (controller.signal.aborted) return
        setNotebook(result)
        setSelected((previous) => result.pets.some(({ id }) => id === previous) ? previous : result.pets[0]?.id ?? '')
      } catch {
        if (!controller.signal.aborted) setLoadError(true)
      }
    }
    void load()
    return () => controller.abort()
  }, [permissionsVersion, navigate])

  /** 예약을 바꾸거나 취소하면 다가오는 일정(확정 예약)도 다시 불러온다. */
  function reloadNotebook() {
    setPermissionsVersion((previous) => previous + 1)
  }

  function selectPet(id: string) {
    setSelected(id)
    setFamilySharingPetId(null)
    setSearch('')
    setCategory('')
    setProfileNotice('')
    setEditor(null)
    setError('')
  }

  function addPet(added: Pet) {
    setNotebook((previous) => previous && { ...previous, pets: [...previous.pets, added] })
    selectPet(added.id)
  }

  function saveProfile(updated: Pet) {
    setNotebook((previous) => previous && {
      ...previous,
      pets: previous.pets.map((item) => item.id === updated.id ? updated : item),
    })
    setProfileNotice('반려동물 정보를 저장했어요.')
  }

  function addEntry(added: NotebookEntry) {
    setNotebook((previous) => previous && { ...previous, entries: [added, ...previous.entries] })
  }

  function replaceEntry(saved: NotebookEntry) {
    setNotebook((previous) => previous && {
      ...previous, entries: previous.entries.map((item) => item.id === saved.id ? saved : item),
    })
  }

  function removeEntry(id: string) {
    setNotebook((previous) => previous && { ...previous, entries: previous.entries.filter((item) => item.id !== id) })
  }

  function saveCareNote(id: string, note: string) {
    setNotebook((previous) => previous && {
      ...previous,
      pets: previous.pets.map((item) => item.id === id ? { ...item, careNote: note } : item),
    })
  }

  async function signOut() {
    setLoggingOut(true)
    setError('')
    try {
      await logout()
      navigate('/', { replace: true })
    } catch {
      setError('로그아웃할 수 없어요. 다시 시도해 주세요.')
      setLoggingOut(false)
    }
  }

  return (
    <main className={styles.page}>
      <header className={styles.header}>
        <span><PawPrint size={19} aria-hidden="true" /> 펫생</span>
        <nav className={styles.headerActions} aria-label="주요 메뉴">
          <Link to="/places"><Stethoscope size={16} aria-hidden="true" /> 병원 찾기</Link>
          <button type="button" disabled={loggingOut} onClick={signOut}>{loggingOut ? '로그아웃 중' : '로그아웃'}</button>
        </nav>
      </header>
      <div className={styles.heading}>
        <h1>내 반려동물 수첩</h1>

      </div>
      <Modal open={editor === 'pet'} title="반려동물 등록" onClose={() => setEditor(null)} dismissible={!petFormBusy}>
        <NotebookForm mode="pet" variant="dialog" close={() => setEditor(null)} onPet={addPet} onEntry={addEntry}
          onBusyChange={setPetFormBusy} />
      </Modal>
      {error && <p className={styles.error} role="alert">{error}</p>}
      {loadError && <p className={styles.error} role="alert">수첩을 불러올 수 없어요. 새로고침해 주세요.</p>}
      {!notebook && !loadError && <p role="status">수첩을 불러오는 중이에요.</p>}
      {notebook && notebook.pets.length === 0 && (
        <section className={styles.emptyCard}>
          <div className={styles.petIcon}><PawPrint size={28} aria-hidden="true" /></div>
          <h2>아직 등록한 반려동물이 없어요</h2>
          <p>반려동물을 등록하고 건강 기록과 일정을 한곳에 모아보세요.</p>
          <button className={styles.primary} type="button" onClick={() => setEditor('pet')}>
            <Plus size={18} aria-hidden="true" /> 반려동물 등록하기
          </button>
        </section>
      )}
      {notebook && notebook.pets.length === 0 && <MyReservations onChanged={reloadNotebook} />}
      {!!notebook?.pets.length && (
        <div className={styles.dashboard}>
          <section className={`${styles.panel} ${styles.petsPanel}`} aria-labelledby="notebook-pets">
            <h2 id="notebook-pets">반려동물</h2>
            <ul className={styles.pets}>
              {notebook.pets.map((item) => (
                <li key={item.id}><button type="button" aria-pressed={item.id === selected} onClick={() => selectPet(item.id)}>
                  <PetAvatar pet={item} />
                  <span><strong>{item.name}</strong><small>{speciesLabels[item.species]}{!item.owned && ' · 가족 공유'}</small></span>
                </button></li>
              ))}
            </ul>
            <button className={styles.petAdd} type="button" onClick={() => setEditor('pet')}>
              <Plus size={18} aria-hidden="true" /> 반려동물 추가하기
            </button>
          </section>
          <div className={styles.sections}>
            {pet && (
              <section className={styles.panel} aria-labelledby="notebook-pet-profile">
                <div className={styles.profileHeader}>
                  <PetAvatar pet={pet} large />
                  <div>
                    <h2 id="notebook-pet-profile">{pet.name}</h2>
                    {pet.registrationNumber && (
                      <p className={styles.registrationId}>등록번호 <strong>{pet.registrationNumber}</strong></p>
                    )}
                    <p className={styles.profileSummary}>
                      {[pet.breed, pet.sex && sexLabels[pet.sex],
                        neuterLabels[neuterOption(pet.neutered)]].filter(Boolean).join(' · ')}
                    </p>
                    {birthDate && (
                      <p className={styles.profileSummary}>
                        {formatDate(birthDate)}{age !== null && ` (만 ${age}세)`}
                      </p>
                    )}
                  </div>
                  {pet.canManagePet && (
                    <div className={styles.profileActions}>
                      <button type="button" onClick={() => {
                        setProfileNotice('')
                        setEditor('profile')
                      }}>정보 수정</button>
                      <button type="button" aria-expanded={familySharingPetId === pet.id}
                        aria-controls="pet-family-panel"
                        onClick={() => setFamilySharingPetId((previous) => previous === pet.id ? null : pet.id)}>
                        <UserRoundPlus size={16} aria-hidden="true" /> 가족 초대
                      </button>
                    </div>
                  )}
                </div>
                {editor === 'profile' && (
                  <PetProfileEditor key={pet.id} pet={pet} close={() => setEditor(null)} onSaved={saveProfile} />
                )}
                {profileNotice && <p role="status" className={styles.muted}>{profileNotice}</p>}
                {pet.canManagePet && <PetFamilySharing key={pet.id} petId={pet.id} open={familySharingPetId === pet.id}
                  onPermissionChanged={() => setPermissionsVersion((previous) => previous + 1)} />}
              </section>
            )}
            <MyReservations onChanged={reloadNotebook} />
            {pet && <PetCareNote key={pet.id} pet={pet} onSaved={saveCareNote} />}
            <section className={styles.panel} aria-labelledby="notebook-upcoming">
              <div className={styles.sectionHeading}>
                <h2 id="notebook-upcoming"><CalendarDays size={19} aria-hidden="true" /> 다가오는 일정</h2>
                {pet?.canManagePet && <button className={styles.quickAdd} type="button" aria-label="일정 추가" onClick={() => setEditor('schedule')}>
                    <Plus size={19} aria-hidden="true" />
                  </button>}
              </div>
              {editor === 'schedule' && (
                <NotebookForm mode="schedule" pet={pet} close={() => setEditor(null)} onPet={addPet} onEntry={addEntry} />
              )}
              {upcoming.length ? (
                <ul className={styles.entries}>
                  {upcoming.map((item) => item.type === 'entry' ? (
                    <NotebookEntryRow key={item.entry.id} entry={item.entry} showPet
                      pet={notebook.pets.find(({ id }) => id === item.entry.petId)}
                      onSaved={replaceEntry} onDeleted={removeEntry} />
                  ) : (
                    <li key={item.reservation.id} className={styles.scheduleReservation}>
                      <time dateTime={item.reservation.startsAt}>{formatDate(item.reservation.startsAt.slice(0, 10))}</time>
                      <div>
                        <strong>{item.reservation.businessName}<span className={styles.reservationTag}>예약 확정</span></strong>
                        <small>{[formatTime(item.reservation.startsAt), item.reservation.petName,
                          item.reservation.serviceName].filter(Boolean).join(' · ')}</small>
                        <Link to="/reservations">예약 변경·취소</Link>
                      </div>
                    </li>
                  ))}
                </ul>
              ) : <p className={styles.muted}>다가오는 일정이 없어요.</p>}
            </section>
            {pet && (
              <section className={styles.panel} aria-labelledby="notebook-history">
                <div className={styles.sectionHeading}>
                  <h2 id="notebook-history">{pet.name}의 과거 이력</h2>
                  {pet.canManagePet && <button className={styles.quickAdd} type="button" aria-label="기록 추가" onClick={() => setEditor('record')}>
                    <Plus size={19} aria-hidden="true" />
                  </button>}
                </div>
                {editor === 'record' && (
                  <NotebookForm mode="record" pet={pet} close={() => setEditor(null)} onPet={addPet} onEntry={addEntry} />
                )}
                <div className={styles.filters}>
                  <label className={styles.search}>
                    <Search size={18} aria-hidden="true" />
                    <input type="search" aria-label="과거 이력 검색" placeholder="제목, 메모 또는 날짜로 검색"
                      value={search} onChange={(event) => setSearch(event.target.value)} />
                  </label>
                  <Select label="이력 분류" value={category || allCategories}
                    options={[{ value: allCategories, label: '전체 분류' }, ...categoryOptions]}
                    onChange={(value) => setCategory(value === allCategories ? '' : value)} />
                </div>
                {history.length ? (
                  <ul className={styles.entries}>
                    {history.map((entry) => (
                      <NotebookEntryRow key={entry.id} entry={entry} pet={pet}
                        onSaved={replaceEntry} onDeleted={removeEntry} />
                    ))}
                  </ul>
                ) : <p className={styles.muted} role="status">{query || category ? '검색 결과가 없어요.' : '아직 저장된 과거 이력이 없어요.'}</p>}
              </section>
            )}
          </div>
        </div>
      )}
    </main>
  )
}
