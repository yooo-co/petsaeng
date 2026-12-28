import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { CalendarDays, Cat, ChevronRight, Dog, PawPrint, Plus } from 'lucide-react'
import { formatDate, localDate, neuterLabels, neuterOption, petPhotoUrl, sexLabels, speciesLabels } from '../../api/petNotebook'
import type { NotebookEntry, Pet } from '../../api/petNotebook'
import GuardianShell from './GuardianShell'
import EntryEditor, { type EntryEditing } from './EntryEditor'
import NotebookList from './NotebookList'
import PetTransfer from './PetTransfer'
import TransferOffers from './TransferOffers'
import { pastItems, upcomingItems } from './notebookLists'
import useNotebook from './useNotebook'
import PetChat from './PetChat'
import NotebookForm from './NotebookForm'
import Modal from '../../components/Modal'
import PetProfileEditor from './PetProfileEditor'
import PetCareNotes from './PetCareNotes'
import PetWeights from './PetWeights'
import PetFamilySharing from './PetFamilySharing'
import MyReservations from './MyReservations'
import styles from './PetNotebook.module.scss'

/** 수첩에 보여 줄 일정·기록 수. 나머지는 '전체 보기'(/home/entries)에서 본다. */
const shown = 5

function PetAvatar({ pet, large = false }: { pet: Pet; large?: boolean }) {
  const Icon = pet.species === 'dog' ? Dog : pet.species === 'cat' ? Cat : PawPrint
  const photo = petPhotoUrl(pet)
  return (
    <span className={large ? `${styles.petIcon} ${styles.profileAvatar}` : styles.petIcon}>
      {photo ? <img src={photo} alt="" /> : <Icon size={large ? 28 : 20} aria-hidden="true" />}
    </span>
  )
}

/** 목록 아래의 '전체 보기'. 다 보여 주고 있어도 검색하러 갈 수 있게 늘 둔다. */
function AllLink({ to, label, count }: { to: string; label: string; count: number }) {
  return (
    <Link className={`${styles.moreLink} ${styles.allLink}`} to={to}>
      {label} ({count})<ChevronRight size={16} aria-hidden="true" />
    </Link>
  )
}

export function Component() {
  const { notebook, failed, recordArrived, completed, reload, addPet, updatePet, saveEntry, completeEntry, removeEntry } = useNotebook()
  const [params] = useSearchParams()
  const [picked, setPicked] = useState(() => params.get('pet') ?? '')
  const [editor, setEditor] = useState<'pet' | 'profile' | 'family' | null>(null)
  // 기록을 넘겨주려는 반려동물. 창을 열어 둔 사이 넘어가면 다른 반려동물로 바뀌지 않고 창이 닫힌다.
  const [transferring, setTransferring] = useState('')
  const [editing, setEditing] = useState<EntryEditing | null>(null)
  const [busy, setBusy] = useState(false)
  // 고른 반려동물. 아직 안 골랐거나 목록에서 없어졌으면 첫 번째
  const pet = notebook?.pets.find(({ id }) => id === picked) ?? notebook?.pets[0]
  const today = localDate()
  const birthDate = pet?.birthDate
  const age = birthDate && birthDate <= today
    ? Number(today.slice(0, 4)) - Number(birthDate.slice(0, 4))
      - (today.slice(5) < birthDate.slice(5) ? 1 : 0)
    : null
  const upcoming = notebook ? upcomingItems(notebook) : []
  const history = notebook && pet ? pastItems(notebook, pet.id) : []
  const editEntry = (entry: NotebookEntry) => setEditing({ kind: entry.kind, entry })

  return (
    <GuardianShell title="내 반려동물 수첩" side={!!notebook?.pets.length && (
      <section className={`${styles.panel} ${styles.petsPanel}`} aria-labelledby="notebook-pets">
        <h2 id="notebook-pets">반려동물</h2>
        <ul className={styles.pets}>
          {notebook.pets.map((item) => (
            <li key={item.id}><button type="button" aria-pressed={item.id === pet?.id} onClick={() => setPicked(item.id)}>
              <PetAvatar pet={item} />
              <span><strong>{item.name}</strong><small>{speciesLabels[item.species]}{!item.owned && ' · 가족 공유'}</small></span>
            </button></li>
          ))}
        </ul>
        <button className={styles.petAdd} type="button" onClick={() => setEditor('pet')}>
          <Plus size={18} aria-hidden="true" /> 반려동물 추가하기
        </button>
      </section>
    )}>
      <Modal open={editor === 'pet'} title="반려동물 등록" onClose={() => setEditor(null)} dismissible={!busy}>
        <NotebookForm mode="pet" close={() => setEditor(null)} busy={busy} setBusy={setBusy}
          onPet={(added) => {
            addPet(added)
            setPicked(added.id)
          }} />
      </Modal>
      <EntryEditor editing={editing} pets={notebook?.pets ?? []} close={() => setEditing(null)}
        onSaved={saveEntry} onDeleted={removeEntry} />
      <Modal open={editor === 'profile' && !!pet} title={`${pet?.name} 정보 수정`} onClose={() => setEditor(null)}
        dismissible={!busy}>
        {pet && <PetProfileEditor pet={pet} busy={busy} setBusy={setBusy} close={() => setEditor(null)}
          onSaved={(saved) => updatePet(saved.id, saved)} />}
      </Modal>
      <Modal open={editor === 'family' && !!pet} title={`${pet?.name} 가족 초대`} onClose={() => setEditor(null)}>
        {pet && <PetFamilySharing petId={pet.id} close={() => setEditor(null)} onPermissionChanged={reload} />}
      </Modal>
      <Modal open={!!pet && pet.id === transferring} title={`${pet?.name} 기록 넘겨주기`} onClose={() => setTransferring('')}>
        {pet && <PetTransfer key={pet.id} pet={pet} close={() => setTransferring('')} />}
      </Modal>
      <TransferOffers />
      {failed && <p className={styles.error} role="alert">수첩을 불러올 수 없어요. 새로고침해 주세요.</p>}
      {recordArrived && (
        <p className={styles.arrived} role="status">병원이 방문 기록을 남겼어요. 과거 이력에서 확인해 보세요.</p>
      )}
      {!notebook && !failed && <p role="status">수첩을 불러오는 중이에요.</p>}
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
      {notebook && notebook.pets.length === 0 && <MyReservations onChanged={reload} />}
      {!!notebook?.pets.length && (
        <>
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
                  <PetWeights key={`weight-${pet.id}`} pet={pet} onChanged={(id, weights) => updatePet(id, { weights })} />
                </div>
                {pet.canManagePet && (
                  <div className={styles.profileActions}>
                    <button type="button" aria-haspopup="dialog" onClick={() => setEditor('profile')}>정보 수정</button>
                    <button type="button" aria-haspopup="dialog" onClick={() => setEditor('family')}>가족 초대</button>
                    {pet.owned && (
                      <button type="button" aria-haspopup="dialog" onClick={() => setTransferring(pet.id)}>기록 넘겨주기</button>
                    )}
                  </div>
                )}
              </div>
            </section>
          )}
          {pet && <PetCareNotes key={`care-${pet.id}`} pet={pet} onChanged={(id, careNotes) => updatePet(id, { careNotes })} />}
          {pet && <MyReservations pet={pet} onChanged={reload} />}
          <section className={styles.panel} aria-labelledby="notebook-upcoming">
            <div className={styles.sectionHeading}>
              <h2 id="notebook-upcoming"><CalendarDays size={19} aria-hidden="true" /> 다가오는 일정</h2>
              {pet?.canManagePet && <button className={styles.quickAdd} type="button" aria-label="일정 추가" 
                onClick={() => setEditing({ kind: 'schedule', petId: pet.id })}>
                  <Plus size={19} aria-hidden="true" />
                </button>}
            </div>
            {completed && <p className={styles.completed} role="status">‘{completed}’ 일정을 과거 이력에 저장했어요.</p>}
            {upcoming.length ? (
              <>
                <NotebookList items={upcoming.slice(0, shown)} pets={notebook.pets} showPet
                  onEdit={editEntry} onChanged={completeEntry} />
                <AllLink to="/home/entries" label="전체 일정 보기" count={upcoming.length} />
              </>
            ) : <p className={styles.muted}>다가오는 일정이 없어요.</p>}
          </section>
          {pet && (
            <section className={styles.panel} aria-labelledby="notebook-history">
              <div className={styles.sectionHeading}>
                <h2 id="notebook-history">{pet.name}의 과거 이력</h2>
                {pet.canManagePet && <button className={styles.quickAdd} type="button" aria-label="기록 추가" 
                  onClick={() => setEditing({ kind: 'record', petId: pet.id })}>
                  <Plus size={19} aria-hidden="true" />
                </button>}
              </div>
              {history.length ? (
                <>
                  <NotebookList items={history.slice(0, shown)} pets={notebook.pets}
                    onEdit={editEntry} onChanged={completeEntry} />
                  <AllLink to={`/home/entries?view=past&pet=${pet.id}`} label="전체 이력 보기" count={history.length} />
                </>
              ) : <p className={styles.muted} role="status">아직 저장된 과거 이력이 없어요.</p>}
            </section>
          )}
        </>
      )}
      {/* 떠 있는 'AI에게 물어보기' 버튼이 맨 아래 내용을 가리지 않게 자리를 남긴다 */}
      {pet && <><div className={styles.chatSpacer} aria-hidden="true" /><PetChat pet={pet} /></>}
    </GuardianShell>
  )
}
