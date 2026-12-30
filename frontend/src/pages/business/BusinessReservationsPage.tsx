import { useSearchParams } from 'react-router'
import { useEffect, useMemo, useState, type SubmitEvent } from 'react'
import { AlertCircle, Plus, Search, Settings2, X } from 'lucide-react'
import {
  type ManualReservation, type Reservation, type ReservationSource, type ReservationTimes, type ReservationView,
  addReservation, decideReservation, isExpired, isProposal, koreanDate, koreanNow, listReservations, manualSources, sourceLabels,
  businessAvailability, timesOf, toDateTimes, unansweredBy, usesSlots,
} from '../../api/reservations'
import Modal from '../../components/Modal'
import Select from '../../components/Select'
import ReservationServiceFields from '../../components/ReservationServiceFields'
import DateField from '../../components/DateField'
import PetSpeciesField from '../../components/PetSpeciesField'
import type { SpeciesChoice } from '../../api/species'
import ReservationTimeFields from '../../components/ReservationTimeFields'
import formStyles from '../../components/ReservationForm.module.scss'
import ReservationItem from './ReservationItem'
import ReservationSettings from './ReservationSettings'
import VisitRecords from './VisitRecords'
import { reservationCategory, useBusiness } from './businessContext'
import styles from './BusinessConsole.module.scss'

const views: { id: ReservationView; label: string }[] = [
  { id: 'new', label: '신규 예약' },
  { id: 'changes', label: '변경 요청' },
  { id: 'upcoming', label: '다가오는 예약' },
  { id: 'past', label: '지난·취소' },
]

const emptyTimes: ReservationTimes = { startDate: '', startTime: '', endDate: '', endTime: '' }

/** 지난·취소에서 상태별로 보기 */
const pastKinds = [
  { id: 'all', label: '전체' },
  { id: 'unrecorded', label: '기록 보낼 예약' },
  { id: 'done', label: '지난 예약' },
  { id: 'canceled', label: '취소' },
  { id: 'declined', label: '거절' },
  { id: 'noBusinessAnswer', label: '병원 응답 없음' },
  { id: 'noGuardianAnswer', label: '보호자 응답 없음' },
] as const
type PastKind = typeof pastKinds[number]['id']

/** 다가오는 예약에서 상태별로 보기 */
const upcomingKinds = [
  { id: 'all', label: '전체' },
  { id: 'confirmed', label: '확정' },
  { id: 'proposal', label: '보호자 확인 중' },
] as const

/** 다녀갔는데 아직 방문 기록을 보내지 않은 예약인지(지금 보낼 수 있는 것만) */
const isUnrecorded = (item: Reservation) => item.canRecord && item.visitRecords === 0

const inPastKind = (item: Reservation, kind: string, now: string) =>
  kind === 'unrecorded' ? isUnrecorded(item) : pastKindOf(item, now) === kind

/** 지난·취소 목록의 한 예약이 어느 상태 묶음인지 */
function pastKindOf(item: Reservation, now: string): Exclude<PastKind, 'all' | 'unrecorded'> {
  if (item.status === 'canceled') return 'canceled'
  if (item.status === 'declined') return 'declined'
  if (isExpired(item, now)) {
    return unansweredBy(item) === 'business' ? 'noBusinessAnswer' : 'noGuardianAnswer'
  }
  return 'done'
}

/** 지난·취소 기간. months가 1~3이면 최근 n개월(앞으로 잡혀 있다 취소된 예약도 함께), 0이면 from~to */
/** 지난·취소 기간. 끝 날짜가 비어 있으면 끝 없이(앞으로 잡혀 있던 취소 예약까지) */
type PastRange = { from: string; to: string }

/** n개월 전 오늘(한국) */
function monthsAgo(months: number) {
  const [year, month, day] = koreanDate().split('-').map(Number)
  const date = new Date(year, month - 1 - months, day)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

/** 방문 기록을 보낼 수 있는 30일을 모두 덮는 기간(한 달 전이 28일 전인 달도 있다) */
function recordRange(): PastRange {
  const date = new Date(`${koreanDate()}T00:00:00Z`)
  date.setUTCDate(date.getUTCDate() - 30)
  return { from: date.toISOString().slice(0, 10), to: '' }
}

type Dialog =
  | { kind: 'add' }
  | { kind: 'settings' }
  | { kind: 'record'; reservation: Reservation }
  | { kind: 'reschedule' | 'decline' | 'cancel'; reservation: Reservation }

/**
 * 예약 관리. 펫생 예약 요청을 확정·거절하고, 전화·네이버 등으로 받은 예약을 직접 추가해 한곳에서 본다.
 * 업종(병원·미용·호텔·유치원)에 따라 시각 칸이 달라진다.
 */
export function Component() {
  const { business, refreshSummary, recentCancels, summaryVersion, newRequests, changeRequests } = useBusiness()
  const counts: Partial<Record<ReservationView, number>> = { new: newRequests, changes: changeRequests }
  const category = reservationCategory(business) ?? 'hospital'
  const [params, setParams] = useSearchParams()
  // 빈 주소나 예전 주소(view=requested)는 신규 예약으로 연다.
  const asked = params.get('view')
  const view = (views.some(({ id }) => id === asked) ? asked : 'new') as ReservationView
  // 다가오는 예약: 하루만 보기(비우면 전체). 지난·취소: 최근 n개월 또는 직접 정한 기간
  const [date, setDate] = useState('')
  // 홈의 '방문 기록 보낼 예약'에서 오면 그 예약만 보여 준다.
  const askedUnrecorded = view === 'past' && params.get('kind') === 'unrecorded'
  const [past, setPast] = useState<PastRange>(() => askedUnrecorded ? recordRange() : { from: monthsAgo(1), to: '' })
  // 상태(다가오는 예약: 확정·보호자 확인 중, 지난·취소: 지난 예약·취소·거절·병원 응답 없음·보호자 응답 없음)와 이름 검색
  const [kind, setKind] = useState(askedUnrecorded ? 'unrecorded' : 'all')
  const [query, setQuery] = useState('')
  // 보호자 취소 안내를 닫으면, 그때의 건수보다 늘어날 때(새 취소)까지 숨긴다. 브라우저 탭을 닫기 전까지 기억한다.
  const hiddenKey = `petsaeng_hidden_cancels_${business.businessNumber}`
  const [hiddenCancels, setHiddenCancels] = useState(() => {
    try {
      return Number(sessionStorage.getItem(hiddenKey) ?? 0)
    } catch {
      return 0
    }
  })
  function hideCancels() {
    setHiddenCancels(recentCancels)
    try {
      sessionStorage.setItem(hiddenKey, String(recentCancels))
    } catch {
      // 기억하지 못해도 지금 화면에서는 닫힌다.
    }
  }
  const [items, setItems] = useState<Reservation[] | null>(null)
  const now = koreanNow()
  const words = query.trim().toLowerCase()
  const digits = query.replace(/\D/g, '')
  const shown = items?.filter((item) => {
    if (view === 'past' && kind !== 'all' && !inPastKind(item, kind, now)) return false
    if (view === 'upcoming' && kind !== 'all' && (kind === 'proposal') !== isProposal(item)) return false
    if (!words) return true
    return [item.customerName, item.petName ?? ''].some((text) => text.toLowerCase().includes(words))
      || (digits.length >= 3 && (item.customerPhone ?? '').replace(/\D/g, '').includes(digits))
  }) ?? null
  const [loadError, setLoadError] = useState(false)
  const [version, setVersion] = useState(0)
  const [dialog, setDialog] = useState<Dialog | null>(null)
  const [busy, setBusy] = useState('')
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    const range = view === 'upcoming' ? { from: date, to: date }
      : view === 'past' ? { from: past.from, to: past.to }
        : {}
    listReservations(business.businessNumber, view, range, controller.signal).then((found) => {
      setItems(found)
      setLoadError(false)
    })
      .catch(() => {
        if (!controller.signal.aborted) setLoadError(true)
      })
    return () => controller.abort()
  }, [business, view, date, past, version, summaryVersion])

  function changeView(next: ReservationView) {
    setItems(null)
    setNotice('')
    setError('')
    setKind('all')
    setParams({ view: next }, { replace: true })
  }

  function reload(message: string) {
    setNotice(message)
    setVersion((previous) => previous + 1)
    refreshSummary()
  }

  async function confirm(reservation: Reservation) {
    setBusy(reservation.id)
    setError('')
    try {
      await decideReservation(business.businessNumber, reservation.id, 'confirm')
      reload(`${reservation.customerName}님 예약을 확정했어요.`)
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '확정하지 못했어요.')
      setVersion((previous) => previous + 1)
    } finally {
      setBusy('')
    }
  }

  const nowText = koreanNow()

  return (
    <>
      <header className={styles.pageHeader}>
        <div className={styles.pageTitleRow}>
          <h1>예약 관리</h1>
          <div className={styles.titleButtons}>
            <button type="button" className={styles.secondary} onClick={() => setDialog({ kind: 'settings' })}
              aria-label="예약 설정" title="예약 설정">
              <Settings2 size={18} aria-hidden="true" /> <span className={styles.buttonText}>예약 설정</span>
            </button>
            <button type="button" className={styles.primary} onClick={() => setDialog({ kind: 'add' })}
              aria-label="예약 추가" title="예약 추가">
              <Plus size={18} aria-hidden="true" /> <span className={styles.buttonText}>예약 추가</span>
            </button>
          </div>
        </div>
        <p>펫생으로 들어온 요청을 확정하고, 전화·네이버로 받은 예약도 추가해 한곳에서 관리하세요.</p>
      </header>

      <div className={styles.tabs} role="tablist" aria-label="예약 보기">
        {views.map(({ id, label }) => (
          <button key={id} type="button" role="tab" aria-selected={view === id} onClick={() => changeView(id)}>
            {label}
            {(counts[id] ?? 0) > 0 && <span className={styles.tabCount} aria-label={`${counts[id]}건`}>{counts[id]}</span>}
          </button>
        ))}
      </div>

      <div className={styles.filterBar}>
        <div className={styles.dateFilter}>
          {view === 'upcoming' && (
            <>
              <span className={styles.dateFilterField}>
                <DateField label="날짜로 보기" placeholder="전체 날짜" value={date} onChange={setDate} min={koreanDate()} />
              </span>
              <label className={styles.todayCheck}>
                <input type="checkbox" checked={date === koreanDate()}
                  onChange={(event) => setDate(event.target.checked ? koreanDate() : '')} /> 오늘
              </label>
              {date && date !== koreanDate() && (
                <button type="button" className={styles.clearDate} onClick={() => setDate('')}>날짜 지우기</button>
              )}
            </>
          )}
          {view === 'past' && (
            <>
              <span className={styles.range}>
                <span className={styles.dateFilterField}>
                  <DateField label="시작 날짜" value={past.from} max={past.to || undefined}
                    onChange={(from) => setPast({ ...past, from })} />
                </span>
                <span aria-hidden="true">~</span>
                <span className={styles.dateFilterField}>
                  <DateField label="끝 날짜" placeholder="끝 날짜(선택)" value={past.to} min={past.from || undefined}
                    onChange={(to) => setPast({ ...past, to })} />
                </span>
              </span>
              {past.to && (
                <button type="button" className={styles.clearDate} onClick={() => setPast({ ...past, to: '' })}>
                  끝 날짜 지우기
                </button>
              )}
            </>
          )}
        </div>
        <div className={styles.searchFilter}>
          <label className={styles.search}>
            <input type="search" value={query} placeholder="보호자·반려동물 이름, 전화번호" aria-label="예약 검색"
              onChange={(event) => setQuery(event.target.value)} />
            <Search size={16} aria-hidden="true" />
          </label>
          {(view === 'upcoming' || view === 'past') && (
            <span className={styles.kindSelect}>
              <Select label="상태" value={kind} onChange={(value) => {
                setKind(value)
                if (value === 'unrecorded') setPast(recordRange())
              }}
                options={(view === 'past' ? pastKinds : upcomingKinds).map(({ id, label }) => ({
                  value: id, label,
                  hint: items && id !== 'all'
                    ? `${items.filter((item) => view === 'past' ? inPastKind(item, id, now)
                      : (id === 'proposal') === isProposal(item)).length}건` : undefined,
                }))} />
            </span>
          )}
        </div>
      </div>

      {view !== 'past' && recentCancels > hiddenCancels && (
        <p className={styles.cancelNotice} role="status">
          <AlertCircle size={17} aria-hidden="true" />
          최근 하루 동안 보호자가 취소한 예약이 {recentCancels}건 있어요.
          <button type="button" className={styles.cancelNoticeLink} onClick={() => changeView('past')}>지난·취소에서 보기</button>
          <button type="button" className={styles.cancelNoticeClose} aria-label="안내 닫기" onClick={hideCancels}>
            <X size={16} aria-hidden="true" />
          </button>
        </p>
      )}
      {notice && <p className={styles.notice} role="status">{notice}</p>}
      {error && <p className={styles.error} role="alert">{error}</p>}

      <section className={styles.listArea} aria-label={views.find(({ id }) => id === view)?.label}>
        {loadError ? <p role="alert" className={styles.error}>예약을 불러오지 못했어요. 새로고침해 주세요.</p>
          : !items ? <p role="status" className={styles.muted}>불러오는 중이에요.</p>
            : (shown ?? []).length === 0 ? (
              <p className={styles.muted}>
                {items.length > 0 && view !== 'past' ? '찾는 조건에 맞는 예약이 없어요.'
                  : view === 'new' ? '새로 들어온 예약 요청이 없어요.'
                  : view === 'changes' ? '시간 변경 요청이 없어요.'
                  : view === 'upcoming' ? (date ? '이 날짜에 확정된 예약이 없어요.' : '다가오는 예약이 없어요.')
                    : kind === 'unrecorded' && !words ? '방문 기록을 보낼 예약이 없어요.'
                    : items.length > 0 ? '찾는 조건에 맞는 예약이 없어요.'
                      : '이 기간에 지난·취소된 예약이 없어요.'}
              </p>
            ) : (
              <ul className={styles.reservations}>
                {(shown ?? []).map((item) => (
                  <ReservationItem key={item.id} reservation={item} actions={
                    item.status === 'requested' && item.changedBy !== 'business' && item.startsAt > nowText ? (
                      <>
                        <button type="button" className={styles.primarySmall} disabled={!!busy}
                          onClick={() => void confirm(item)}>{busy === item.id ? '확정 중' : '확정'}</button>
                        <button type="button" disabled={!!busy}
                          onClick={() => setDialog({ kind: 'reschedule', reservation: item })}>다른 시각 제안</button>
                        <button type="button" className={styles.dangerSmall} disabled={!!busy}
                          onClick={() => setDialog({ kind: 'decline', reservation: item })}>거절</button>
                      </>
                    ) : (item.status === 'confirmed' || item.status === 'requested') && item.startsAt > nowText ? (
                      <>
                        <button type="button" disabled={!!busy}
                          onClick={() => setDialog({ kind: 'reschedule', reservation: item })}>시간 변경</button>
                        <button type="button" className="cancel-button" disabled={!!busy}
                          onClick={() => setDialog({ kind: 'cancel', reservation: item })}>예약 취소</button>
                      </>
                    ) : item.canRecord || item.visitRecords > 0 ? (
                      <button type="button" className={item.visitRecords ? undefined : styles.primarySmall} disabled={!!busy}
                        onClick={() => setDialog({ kind: 'record', reservation: item })}>
                        {!item.visitRecords ? '방문 기록 보내기' : item.canRecord ? '방문 기록 수정' : '방문 기록 보기'}
                      </button>
                    ) : undefined
                  } />
                ))}
              </ul>
            )}
      </section>

      <Modal open={dialog?.kind === 'add'} title="예약 추가" size="wide" dismissible={!busy}
        onClose={() => setDialog(null)}>
        <AddReservationForm category={category} businessNumber={business.businessNumber}
          onBusy={(value) => setBusy(value ? 'add' : '')} onClose={() => setDialog(null)}
          onAdded={(added) => {
            setDialog(null)
            reload(`${added.customerName}님 예약을 추가했어요.`)
          }} />
      </Modal>
      <Modal open={dialog?.kind === 'settings'} title="예약 설정" size="wide" onClose={() => setDialog(null)}>
        <ReservationSettings businessNumber={business.businessNumber} slots={usesSlots(category)}
          onChanged={() => setVersion((previous) => previous + 1)} />
      </Modal>
      <Modal open={dialog?.kind === 'record'} dismissible={!busy} onClose={() => setDialog(null)}
        title={dialog?.kind === 'record' ? `${dialog.reservation.petName} 방문 기록` : ''}>
        {dialog?.kind === 'record' && (
          <VisitRecords reservation={dialog.reservation} onBusy={(value) => setBusy(value ? dialog.reservation.id : '')}
            onClose={() => setDialog(null)} onSent={(message) => {
              setDialog(null)
              reload(message)
            }} />
        )}
      </Modal>
      <Modal open={dialog?.kind === 'reschedule' || dialog?.kind === 'decline' || dialog?.kind === 'cancel'} dismissible={!busy}
        onClose={() => setDialog(null)}
        title={dialog?.kind === 'reschedule'
          ? (dialog.reservation.status === 'confirmed' ? '예약 시간 변경' : '다른 시각 제안')
          : dialog?.kind === 'decline' ? '예약 거절' : '예약 취소'}>
        {(dialog?.kind === 'reschedule' || dialog?.kind === 'decline' || dialog?.kind === 'cancel') && (
          <DecisionForm kind={dialog.kind} category={category} reservation={dialog.reservation}
            businessNumber={business.businessNumber} onBusy={(value) => setBusy(value ? dialog.reservation.id : '')}
            onClose={() => setDialog(null)} onDone={(message) => {
              setDialog(null)
              reload(message)
            }} />
        )}
      </Modal>
    </>
  )
}

/** 전화·네이버·방문 등으로 받은 예약 추가. 업체가 받은 예약이라 바로 확정된다. */
function AddReservationForm({ category, businessNumber, onBusy, onClose, onAdded }: {
  category: string
  businessNumber: string
  onBusy: (busy: boolean) => void
  onClose: () => void
  onAdded: (added: Reservation) => void
}) {
  const [source, setSource] = useState<ReservationSource>('phone')
  const [species, setSpecies] = useState<SpeciesChoice>({ code: '', note: '' })
  const [times, setTimes] = useState<ReservationTimes>({ ...emptyTimes, startDate: koreanDate() })
  const availability = useMemo(() => usesSlots(category) ? businessAvailability(businessNumber) : undefined,
    [category, businessNumber])
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const text = (name: string) => String(form.get(name) ?? '').trim() || null
    const input: ManualReservation = {
      source, ...toDateTimes(times),
      serviceName: text('serviceName'),
      customerName: text('customerName') ?? '',
      customerPhone: text('customerPhone'),
      petName: text('petName'),
      note: text('note'),
      petSpecies: species.code,
      petSpeciesNote: species.code === 'other' ? species.note.trim() || null : null,
    }
    setSaving(true)
    onBusy(true)
    setError('')
    try {
      onAdded(await addReservation(businessNumber, input))
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '추가하지 못했어요.')
    } finally {
      setSaving(false)
      onBusy(false)
    }
  }

  return (
    <form className={formStyles.form} onSubmit={(event) => void submit(event)}>
      <fieldset className={formStyles.choices}>
        <legend>어디로 받은 예약인가요?</legend>
        {manualSources.map((item) => (
          <label key={item}>
            <input type="radio" name="source" value={item} checked={source === item} onChange={() => setSource(item)} />
            {sourceLabels[item]}
          </label>
        ))}
      </fieldset>
      <ReservationTimeFields category={category} times={times} onChange={setTimes} availability={availability}
        slots="mark" />
      <div className={formStyles.twoColumns}>
        <label className={formStyles.field}>보호자 이름
          <input name="customerName" required maxLength={50} autoComplete="off" />
        </label>
        <label className={formStyles.field}><span>연락처 <small>(선택)</small></span>
          <input name="customerPhone" type="tel" maxLength={30} autoComplete="off" placeholder="010-0000-0000" />
        </label>
        <label className={formStyles.field}><span>반려동물 이름 <small>(선택)</small></span>
          <input name="petName" maxLength={60} autoComplete="off" />
        </label>
      </div>
      <PetSpeciesField value={species} onChange={setSpecies} />
      <ReservationServiceFields category={category} noteLabel="메모" />
      {error && <p className={formStyles.error} role="alert">{error}</p>}
      <div className={formStyles.actions}>
        <button type="button" className="cancel-button" onClick={onClose} disabled={saving}>취소</button>
        <button type="submit" disabled={saving}>{saving ? '추가 중' : '예약 추가'}</button>
      </div>
    </form>
  )
}

/** 다른 시각으로 확정, 거절(사유 필수), 확정 예약 취소 */
function DecisionForm({ kind, category, reservation, businessNumber, onBusy, onClose, onDone }: {
  kind: 'reschedule' | 'decline' | 'cancel'
  category: string
  reservation: Reservation
  businessNumber: string
  onBusy: (busy: boolean) => void
  onClose: () => void
  onDone: (message: string) => void
}) {
  const [times, setTimes] = useState<ReservationTimes>(timesOf(reservation))
  const availability = useMemo(() => usesSlots(category) ? businessAvailability(businessNumber, reservation.id)
    : undefined, [category, businessNumber, reservation.id])
  const [note, setNote] = useState('')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  // 펫생으로 들어온 예약만 보호자 수락을 받을 수 있다. 전화·네이버 등은 늘 바로 바뀐다.
  const askable = reservation.source === 'petsaeng'
  const [agreed, setAgreed] = useState(false)
  const direct = !askable || agreed

  async function submit(event: SubmitEvent) {
    event.preventDefault()
    setSaving(true)
    onBusy(true)
    setError('')
    try {
      if (kind === 'reschedule') {
        await decideReservation(businessNumber, reservation.id, 'reschedule',
          { ...toDateTimes(times), note: note || null, agreed: direct })
        onDone(direct ? `${reservation.customerName}님 예약을 바꾼 시각으로 확정했어요.`
          : `${reservation.customerName}님에게 바꾼 시각을 보냈어요. 보호자가 수락하면 확정돼요.`)
      } else {
        await decideReservation(businessNumber, reservation.id, kind === 'decline' ? 'decline' : 'cancel',
          { note: note || null })
        onDone(`${reservation.customerName}님 예약을 ${kind === 'decline' ? '거절' : '취소'}했어요.`)
      }
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '처리하지 못했어요.')
    } finally {
      setSaving(false)
      onBusy(false)
    }
  }

  return (
    <form className={formStyles.form} onSubmit={(event) => void submit(event)}>
      <p className={formStyles.hint}>
        {reservation.customerName}{reservation.petName && ` · ${reservation.petName}`}
      </p>
      {kind === 'reschedule' && (
        <>
          {askable ? (
            <fieldset className={formStyles.choices}>
              <legend>어떻게 바꿀까요?</legend>
              <label>
                <input type="radio" name="agreed" checked={!agreed} onChange={() => setAgreed(false)} />
                보호자에게 확인 받기
              </label>
              <label>
                <input type="radio" name="agreed" checked={agreed} onChange={() => setAgreed(true)} />
                보호자와 이미 정했어요
              </label>
            </fieldset>
          ) : null}
          <p className={formStyles.hint}>
            {!askable ? '직접 받은 예약이라 바꾼 시각으로 바로 확정돼요.'
              : agreed ? '통화 등으로 보호자와 정한 시각이면 바로 확정돼요. 보호자에게도 바뀐 시각이 보여요.'
                : '바꾼 시각을 보호자에게 보내요. 보호자가 수락하면 확정되고, 그때까지는 ‘보호자 확인 중’으로 보여요.'}
          </p>
          <ReservationTimeFields category={category} times={times} onChange={setTimes} minDate={koreanDate()}
            availability={availability} slots="mark" />
        </>
      )}
      <label className={formStyles.field}>
        <span>
          {kind === 'decline' ? '거절 사유' : askable ? '보호자에게 남길 말' : '메모'}
          {kind !== 'decline' && <small> (선택)</small>}
        </span>
        <textarea value={note} maxLength={500} required={kind === 'decline'}
          placeholder={kind === 'decline' ? '예: 그날은 휴진이에요. 다른 날로 다시 요청해 주세요.'
            : kind === 'cancel' ? '예: 원장님 일정으로 취소돼요. 죄송해요.' : '예: 2시에 와 주세요.'}
          onChange={(event) => setNote(event.target.value)} />
      </label>
      {error && <p className={formStyles.error} role="alert">{error}</p>}
      <div className={formStyles.actions}>
        <button type="button" onClick={onClose} disabled={saving}>닫기</button>
        <button type="submit" disabled={saving}>
          {saving ? '처리 중' : kind === 'reschedule' ? (direct ? '이 시각으로 확정' : '이 시각 보내기')
            : kind === 'decline' ? '거절하기' : '예약 취소'}
        </button>
      </div>
    </form>
  )
}
