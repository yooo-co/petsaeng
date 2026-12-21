import { useState, type SubmitEvent } from 'react'
import { Copy, Trash2 } from 'lucide-react'
import {
  type HolidayMode, type PlaceInfo, dayNames, formatVerifiedOn, holidayModeLabels, infoSourceLabels, shortTime,
} from '../api/places'
import type { PlaceInfoInput } from '../api/operatorPlaces'
import TimeSelect from './TimeSelect'
import styles from './PlaceInfoForm.module.scss'

type DayRow = {
  open: boolean
  opens: string
  closes: string
  hasBreak: boolean
  breakStarts: string
  breakEnds: string
}

const days = [1, 2, 3, 4, 5, 6, 7]
const weekdays = [1, 2, 3, 4, 5]

function koreanDate() {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Seoul' }).format(new Date())
}

function initialRows(info: PlaceInfo | null): Record<number, DayRow> {
  const rows: Record<number, DayRow> = {}
  for (const day of days) {
    const hours = info?.hours.find((item) => item.day === day)
    rows[day] = hours
      ? {
          open: true, opens: shortTime(hours.opens), closes: shortTime(hours.closes),
          hasBreak: !!hours.breakStarts, breakStarts: hours.breakStarts ? shortTime(hours.breakStarts) : '13:00',
          breakEnds: hours.breakEnds ? shortTime(hours.breakEnds) : '14:00',
        }
      // 새로 넣을 때는 흔한 평일 진료 시간을 채워 둔다. 일요일은 휴무로 시작한다.
      : { open: !info && day !== 7, opens: '09:00', closes: day === 6 ? '15:00' : '19:00',
          hasBreak: false, breakStarts: '13:00', breakEnds: '14:00' }
  }
  return rows
}

/**
 * 업체 운영 정보 입력 폼. 요일별로 여는 시간·닫는 시간·휴게시간을 넣는다.
 * 닫는 시간이 여는 시간보다 이르면 자정을 넘겨 다음 날 닫는 것으로 본다.
 *
 * 운영자 콘솔(by="operator")과 업체 홈(by="business")이 같이 쓴다. 업체가 직접 넣는 정보는 그 자체가 확인이라
 * 확인한 날을 묻지 않고 오늘로 보낸다. 색은 감싸는 화면의 --teal·--ink·--muted·--line이 있으면 그것을, 없으면 보라색을 쓴다.
 */
export default function PlaceInfoForm({ info, saving, onSave, onDelete, by = 'operator' }: {
  info: PlaceInfo | null
  saving: boolean
  onSave: (input: PlaceInfoInput) => void
  /** 없으면 지우기 버튼을 보여 주지 않는다 */
  onDelete?: () => void
  by?: 'operator' | 'business'
}) {
  const [open24Hours, setOpen24Hours] = useState(info?.open24Hours ?? false)
  const [nightCare, setNightCare] = useState(info?.nightCare ?? false)
  const [emergency, setEmergency] = useState(info?.emergency ?? false)
  const [note, setNote] = useState(info?.note ?? '')
  const [verifiedOn, setVerifiedOn] = useState(koreanDate())
  const [rows, setRows] = useState(() => initialRows(info))
  // 새로 넣을 때는 공휴일 휴진으로 시작한다(동물병원은 대부분 공휴일에 쉰다).
  const [holidayMode, setHolidayMode] = useState<HolidayMode>(info?.holidayMode ?? 'closed')
  const [holidayOpens, setHolidayOpens] = useState(info?.holidayOpens ? shortTime(info.holidayOpens) : '10:00')
  const [holidayCloses, setHolidayCloses] = useState(info?.holidayCloses ? shortTime(info.holidayCloses) : '14:00')
  const [confirmDelete, setConfirmDelete] = useState(false)

  function update(day: number, change: Partial<DayRow>) {
    setRows((previous) => ({ ...previous, [day]: { ...previous[day], ...change } }))
  }

  function copyMonday(targets: number[]) {
    setRows((previous) => {
      const next = { ...previous }
      for (const day of targets) next[day] = { ...previous[1] }
      return next
    })
  }

  function submit(event: SubmitEvent) {
    event.preventDefault()
    onSave({
      open24Hours, nightCare, emergency,
      note: note.trim() || null,
      verifiedOn: by === 'business' ? koreanDate() : verifiedOn,
      holidayMode,
      holidayOpens: holidayMode === 'hours' ? holidayOpens : null,
      holidayCloses: holidayMode === 'hours' ? holidayCloses : null,
      hours: open24Hours ? [] : days.filter((day) => rows[day].open).map((day) => {
        const row = rows[day]
        return {
          day, opens: row.opens, closes: row.closes,
          breakStarts: row.hasBreak ? row.breakStarts : null,
          breakEnds: row.hasBreak ? row.breakEnds : null,
        }
      }),
    })
  }

  return (
    <form className={styles.form} onSubmit={submit}>
      {info && (
        <p className={styles.current}>
          지금 정보: {infoSourceLabels[info.source]} · {formatVerifiedOn(info.verifiedOn)} 확인
        </p>
      )}
      <fieldset className={styles.flags}>
        <legend>진료 형태</legend>
        <label><input type="checkbox" checked={open24Hours} onChange={(event) => setOpen24Hours(event.target.checked)} />
          24시간 운영</label>
        <label><input type="checkbox" checked={nightCare} onChange={(event) => setNightCare(event.target.checked)} />
          야간 진료</label>
        <label><input type="checkbox" checked={emergency} onChange={(event) => setEmergency(event.target.checked)} />
          응급 진료</label>
      </fieldset>

      {!open24Hours && (
        <fieldset className={styles.hours}>
          <legend>요일별 운영시간</legend>
          <p className={styles.help}>닫는 시간이 여는 시간보다 이르면 다음 날 그 시각에 닫는 것으로 봐요(예: 18:00~02:00).</p>
          <div className={styles.copyButtons}>
            <button type="button" onClick={() => copyMonday([2, 3, 4, 5])}>
              <Copy size={14} aria-hidden="true" /> 월요일 시간을 평일에 복사
            </button>
            <button type="button" onClick={() => copyMonday(days.slice(1))}>
              <Copy size={14} aria-hidden="true" /> 매일 복사
            </button>
          </div>
          <div className={styles.dayRows}>
            {days.map((day) => {
              const row = rows[day]
              const label = `${dayNames[day]}요일`
              return (
                <div key={day} className={styles.dayRow} data-closed={!row.open || undefined}
                  data-weekend={!weekdays.includes(day) || undefined}>
                  <label className={styles.dayToggle}>
                    <input type="checkbox" checked={row.open} onChange={(event) => update(day, { open: event.target.checked })} />
                    {dayNames[day]}
                  </label>
                  {row.open ? (
                    <>
                      <span className={styles.range}>
                        <TimeSelect label={`${label} 여는 시간`} value={row.opens}
                          onChange={(opens) => update(day, { opens })} />
                        <span aria-hidden="true">~</span>
                        <TimeSelect label={`${label} 닫는 시간`} value={row.closes}
                          onChange={(closes) => update(day, { closes })} />
                      </span>
                      <label className={styles.breakToggle}>
                        <input type="checkbox" checked={row.hasBreak}
                          onChange={(event) => update(day, { hasBreak: event.target.checked })} /> 휴게
                      </label>
                      {row.hasBreak && (
                        <span className={styles.range}>
                          <TimeSelect label={`${label} 휴게 시작`} value={row.breakStarts}
                          onChange={(breakStarts) => update(day, { breakStarts })} />
                          <span aria-hidden="true">~</span>
                          <TimeSelect label={`${label} 휴게 끝`} value={row.breakEnds}
                          onChange={(breakEnds) => update(day, { breakEnds })} />
                        </span>
                      )}
                    </>
                  ) : <span className={styles.closedText}>휴무</span>}
                </div>
              )
            })}
          </div>
        </fieldset>
      )}

      <fieldset className={styles.holiday}>
        <legend>공휴일</legend>
        <p className={styles.help}>설·추석 연휴와 대체공휴일까지 대한민국 공휴일에 자동으로 적용돼요. 업체 찾기와 예약 가능한 시간에 반영돼요.</p>
        <div className={styles.flags}>
          {(Object.keys(holidayModeLabels) as HolidayMode[]).map((mode) => (
            <label key={mode}>
              <input type="radio" name="holidayMode" checked={holidayMode === mode} onChange={() => setHolidayMode(mode)} />
              {holidayModeLabels[mode]}
            </label>
          ))}
        </div>
        {holidayMode === 'hours' && (
          <span className={styles.range}>
            <TimeSelect label="공휴일 여는 시간" value={holidayOpens} onChange={setHolidayOpens} />
            <span aria-hidden="true">~</span>
            <TimeSelect label="공휴일 닫는 시간" value={holidayCloses} onChange={setHolidayCloses} />
          </span>
        )}
      </fieldset>

      <label className={styles.field}>안내 메모 (선택)
        <textarea rows={3} maxLength={500} value={note} onChange={(event) => setNote(event.target.value)}
          placeholder="예: 응급은 전화 후 방문, 주차 2대 가능" />
      </label>
      {by === 'operator' && (
        <label className={styles.field}>확인한 날
          <input type="date" required value={verifiedOn} max={koreanDate()}
            onChange={(event) => setVerifiedOn(event.target.value)} />
          <small>병원에 전화하거나 공식 안내를 보고 확인한 날이에요. 업체 찾기 화면에 같이 표시돼요.</small>
        </label>
      )}

      <div className={styles.actions}>
        {info && onDelete && (confirmDelete ? (
          <span className={styles.confirm}>
            운영 정보를 지울까요?
            <button type="button" onClick={() => setConfirmDelete(false)} disabled={saving}>아니요</button>
            <button type="button" className={styles.danger} onClick={onDelete} disabled={saving}>지우기</button>
          </span>
        ) : (
          <button type="button" className={styles.danger} onClick={() => setConfirmDelete(true)} disabled={saving}>
            <Trash2 size={15} aria-hidden="true" /> 정보 지우기
          </button>
        ))}
        <button type="submit" className={styles.save} disabled={saving}>{saving ? '저장 중' : '저장'}</button>
      </div>
    </form>
  )
}
