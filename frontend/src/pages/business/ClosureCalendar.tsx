import { useEffect, useMemo, useRef, useState } from 'react'
import { ChevronLeft, ChevronRight } from 'lucide-react'
import {
  type Availability, type Holiday, type ReservationBlock, businessAvailability, formatTime, koreanDate,
  listBlocksBetween, listHolidays, saveDayClosure,
} from '../../api/reservations'
import type { PlaceInfo } from '../../api/places'
import styles from './ClosureCalendar.module.scss'

const weekdayNames = ['일', '월', '화', '수', '목', '금', '토']
const pad = (n: number) => String(n).padStart(2, '0')
const dateText = (date: Date) => `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
const shortTime = (time: string) => time.slice(0, 5)

/** 그 달 달력에 보일 날(앞뒤 달 날짜로 주를 채운다) */
function monthDays(year: number, month: number) {
  const first = new Date(year, month, 1)
  const start = new Date(year, month, 1 - first.getDay())
  const last = new Date(year, month + 1, 0)
  const end = new Date(year, month, last.getDate() + (6 - last.getDay()))
  const days: Date[] = []
  for (let day = new Date(start); day <= end; day = new Date(day.getFullYear(), day.getMonth(), day.getDate() + 1)) {
    days.push(day)
  }
  return days
}

/** 서버 시각("2026-12-24T00:00:00")을 분까지("2026-12-24T00:00") 잘라 문자열로 비교한다. */
const minute = (value: string) => value.slice(0, 16)

/** 하루를 다 덮는 휴진인지 */
function coversDay(block: ReservationBlock, date: string) {
  return minute(block.startsAt) <= `${date}T00:00` && minute(block.endsAt) >= `${nextDate(date)}T00:00`
}

/** 그날과 겹치는 휴진인지 */
function overlaps(block: ReservationBlock, date: string) {
  return minute(block.startsAt) < `${nextDate(date)}T00:00` && minute(block.endsAt) > `${date}T00:00`
}

function nextDate(date: string) {
  const [year, month, day] = date.split('-').map(Number)
  return dateText(new Date(year, month - 1, day + 1))
}

/** 그날과 겹치는 휴진 구간을 "13:00–16:30"처럼 */
function rangesOn(blocks: ReservationBlock[], date: string) {
  return blocks.filter((block) => overlaps(block, date))
    .map((block) => {
      const from = block.startsAt.slice(0, 10) < date ? '00:00' : block.startsAt.slice(11, 16)
      const to = block.endsAt.slice(0, 10) > date ? '24:00' : block.endsAt.slice(11, 16)
      return `${from}–${to}`
    })
}

type DayState = { kind: 'open' | 'weekdayOff' | 'holidayOff' | 'closed' | 'partial'; label?: string }

/**
 * 휴진 일정(업체 > 운영 관리). 한 달을 보며 휴진인 날·시간을 확인하고, 날짜를 누르면 그날 시간 칸을 골라 휴진을 정한다.
 * 칸을 고른 뒤 [저장]을 눌러야 보호자 예약 화면에 반영된다.
 */
export default function ClosureCalendar({ businessNumber, info }: { businessNumber: string; info: PlaceInfo | null }) {
  const today = koreanDate()
  const [view, setView] = useState(() => {
    const [year, month] = today.split('-').map(Number)
    return { year, month: month - 1 }
  })
  const [selected, setSelected] = useState(today)
  const [blocks, setBlocks] = useState<ReservationBlock[]>([])
  const [holidays, setHolidays] = useState<Holiday[]>([])
  const [version, setVersion] = useState(0)
  const [loadError, setLoadError] = useState(false)

  const days = useMemo(() => monthDays(view.year, view.month), [view])
  const from = dateText(days[0])
  const to = dateText(days[days.length - 1])

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([listBlocksBetween(businessNumber, from, to, controller.signal),
      listHolidays(from, to, controller.signal)]).then(([foundBlocks, foundHolidays]) => {
      setBlocks(foundBlocks)
      setHolidays(foundHolidays)
      setLoadError(false)
    }).catch(() => {
      if (!controller.signal.aborted) setLoadError(true)
    })
    return () => controller.abort()
  }, [businessNumber, from, to, version])

  function stateOf(date: string, weekday: number): DayState {
    const holiday = holidays.find((item) => item.date === date)
    if (blocks.some((block) => coversDay(block, date))) return { kind: 'closed', label: '휴진' }
    if (holiday && info?.holidayMode === 'closed') return { kind: 'holidayOff', label: '공휴일 휴진' }
    const isoDay = weekday === 0 ? 7 : weekday
    if (info && !info.open24Hours && !info.hours.some((hours) => hours.day === isoDay)
      && !(holiday && info.holidayMode === 'hours')) {
      return { kind: 'weekdayOff', label: '휴무' }
    }
    const ranges = rangesOn(blocks, date)
    if (ranges.length) return { kind: 'partial', label: ranges.length === 1 ? ranges[0] : `${ranges[0]} 외` }
    return { kind: 'open' }
  }

  const move = (step: number) => setView((previous) => {
    const next = new Date(previous.year, previous.month + step, 1)
    return { year: next.getFullYear(), month: next.getMonth() }
  })

  return (
    <div className={styles.layout}>
      <section className={styles.calendar} aria-label="휴진 일정 달력">
        <header className={styles.monthBar}>
          <button type="button" aria-label="이전 달" onClick={() => move(-1)}><ChevronLeft size={18} aria-hidden="true" /></button>
          <h3>{view.year}년 {view.month + 1}월</h3>
          <button type="button" aria-label="다음 달" onClick={() => move(1)}><ChevronRight size={18} aria-hidden="true" /></button>
        </header>
        <div className={styles.legend} aria-hidden="true">
          <span data-kind="closed">휴진</span>
          <span data-kind="partial">일부 휴진</span>
          <span data-kind="weekdayOff">휴무·공휴일</span>
        </div>
        {loadError && <p className={styles.error} role="alert">휴진 일정을 불러오지 못했어요. 새로고침해 주세요.</p>}
        <div className={styles.grid} role="grid">
          {weekdayNames.map((name) => <span key={name} className={styles.weekday} role="columnheader">{name}</span>)}
          {days.map((day) => {
            const date = dateText(day)
            const state = stateOf(date, day.getDay())
            const holiday = holidays.find((item) => item.date === date)
            const outside = day.getMonth() !== view.month
            const past = date < today
            return (
              <button key={date} type="button" role="gridcell" className={styles.day}
                data-kind={state.kind} data-outside={outside || undefined} data-past={past || undefined}
                data-today={date === today || undefined} aria-selected={date === selected}
                disabled={past} onClick={() => setSelected(date)}
                aria-label={`${day.getMonth() + 1}월 ${day.getDate()}일${holiday ? ` ${holiday.name}` : ''}${state.label ? ` ${state.label}` : ''}`}>
                <span className={styles.number} data-holiday={Boolean(holiday) || day.getDay() === 0 || undefined}>
                  {day.getDate()}
                </span>
                {holiday && <small className={styles.holidayName}>{holiday.name}</small>}
                {state.label && <small className={styles.badge}>{state.label}</small>}
              </button>
            )
          })}
        </div>
      </section>
      <DayEditor key={selected} businessNumber={businessNumber} date={selected}
        holiday={holidays.find((item) => item.date === selected)?.name ?? null}
        dayBlocks={blocks.filter((block) => overlaps(block, selected))}
        onSaved={() => setVersion((previous) => previous + 1)} />
    </div>
  )
}

/** 고른 날의 시간 칸. 칸을 눌러 휴진을 고르고 [저장]한다. */
function DayEditor({ businessNumber, date, holiday, dayBlocks, onSaved }: {
  businessNumber: string
  date: string
  holiday: string | null
  dayBlocks: ReservationBlock[]
  onSaved: () => void
}) {
  const [availability, setAvailability] = useState<Availability | null>(null)
  const [loadError, setLoadError] = useState(false)
  const [wholeDay, setWholeDay] = useState(false)
  const [picked, setPicked] = useState<Set<string>>(new Set())
  const [note, setNote] = useState('')
  const [initial, setInitial] = useState<{ wholeDay: boolean; picked: string; note: string } | null>(null)
  const [saving, setSaving] = useState(false)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const [version, setVersion] = useState(0)
  // 달력이 다시 불러올 때마다 바뀌는 그날 휴진. 시간 칸을 다시 읽을 때 최신 값을 쓴다.
  const latestBlocks = useRef(dayBlocks)
  useEffect(() => {
    latestBlocks.current = dayBlocks
  })

  useEffect(() => {
    const controller = new AbortController()
    businessAvailability(businessNumber)(date, controller.signal).then((found) => {
      const dayBlocks = latestBlocks.current
      const whole = dayBlocks.some((block) => coversDay(block, date))
      const blocked = new Set(whole ? [] : found.slots.filter((slot) => slot.state === 'blocked')
        .map((slot) => shortTime(slot.time)))
      const memo = dayBlocks.find((block) => block.note)?.note ?? ''
      setAvailability(found)
      setWholeDay(whole)
      setPicked(blocked)
      setNote(memo)
      setInitial({ wholeDay: whole, picked: [...blocked].sort().join(','), note: memo })
      setLoadError(false)
    }).catch(() => {
      if (!controller.signal.aborted) setLoadError(true)
    })
    return () => controller.abort()
  }, [businessNumber, date, version])

  const [year, month, day] = date.split('-').map(Number)
  const weekday = weekdayNames[new Date(year, month - 1, day).getDay()]
  const slots = availability?.slots ?? []
  const dirty = initial !== null && (initial.wholeDay !== wholeDay || initial.picked !== [...picked].sort().join(',')
    || initial.note !== note.trim())
  const bookedPicked = slots.some((slot) => slot.booked > 0 && (wholeDay || picked.has(shortTime(slot.time))))

  function toggle(time: string) {
    setNotice('')
    setPicked((previous) => {
      const next = new Set(previous)
      if (next.has(time)) next.delete(time)
      else next.add(time)
      return next
    })
  }

  function reset() {
    if (!initial) return
    setWholeDay(initial.wholeDay)
    setPicked(new Set(initial.picked ? initial.picked.split(',') : []))
    setNote(initial.note)
    setError('')
  }

  async function save() {
    setSaving(true)
    setError('')
    setNotice('')
    try {
      await saveDayClosure(businessNumber, date, { wholeDay, times: wholeDay ? [] : [...picked].sort(), note: note.trim() || null })
      setNotice('저장했어요. 보호자 예약 화면에 바로 반영돼요.')
      setVersion((previous) => previous + 1)
      onSaved()
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '저장하지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <section className={styles.editor} aria-labelledby="closure-day-title">
      <h3 id="closure-day-title">
        {month}월 {day}일 ({weekday}){holiday && <small> · {holiday}</small>}
      </h3>
      {loadError ? <p className={styles.error} role="alert">시간을 불러오지 못했어요.</p>
        : !availability ? <p className={styles.muted}>불러오는 중이에요.</p>
          : slots.length === 0 && !wholeDay ? (
            <p className={styles.muted}>진료하지 않는 날이에요. 운영시간·공휴일 탭의 설정을 따라요.</p>
          ) : (
            <>
              <div className={styles.wholeDay}>
                <span id="closure-whole-day">하루 종일 휴진</span>
                <button type="button" role="switch" className={styles.switch} aria-checked={wholeDay}
                  aria-labelledby="closure-whole-day" onClick={() => {
                    setNotice('')
                    setWholeDay((previous) => !previous)
                  }}>
                  <span aria-hidden="true" />
                </button>
              </div>
              {!wholeDay && (
                <>
                  <p className={styles.muted}>휴진할 시간을 눌러 고르세요. 다시 누르면 풀려요.</p>
                  <div className={styles.slots}>
                    {slots.map((slot) => {
                      const time = shortTime(slot.time)
                      return (
                        <button key={time} type="button" className={styles.slot} aria-pressed={picked.has(time)}
                          disabled={slot.state === 'past'} onClick={() => toggle(time)}>
                          {formatTime(`${date}T${time}`)}
                          {slot.booked > 0 && <small>예약 {slot.booked}건</small>}
                        </button>
                      )
                    })}
                  </div>
                </>
              )}
              <label className={styles.note}>메모 (선택)
                <input value={note} maxLength={100} placeholder="예: 원장님 학회" autoComplete="off"
                  onChange={(event) => setNote(event.target.value)} />
              </label>
              {bookedPicked && (
                <p className={styles.warning}>
                  예약이 있는 시간이 들어 있어요. 휴진으로 바꿔도 이미 들어온 예약은 그대로라, 보호자에게 따로 알려 주세요.
                </p>
              )}
              {error && <p className={styles.error} role="alert">{error}</p>}
              {notice && !dirty && <p className={styles.notice} role="status">{notice}</p>}
              <div className={styles.actions}>
                <button type="button" className="cancel-button" disabled={!dirty || saving} onClick={reset}>취소</button>
                <button type="button" className={styles.save} disabled={!dirty || saving} onClick={() => void save()}>
                  {saving ? '저장 중' : '저장'}
                </button>
              </div>
            </>
          )}
    </section>
  )
}
