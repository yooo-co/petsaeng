import { useEffect, useState, type SubmitEvent } from 'react'
import { Trash2 } from 'lucide-react'
import {
  type ReservationBlock, type SlotSettings, addBlock, deleteBlock, formatDateTime, formatTime, getSlotSettings,
  koreanDate, listBlocks, saveSlotSettings, slotMinuteChoices,
} from '../../api/reservations'
import DateField from '../../components/DateField'
import Select from '../../components/Select'
import TimeSelect from '../../components/TimeSelect'
import formStyles from '../../components/ReservationForm.module.scss'
import { useNotificationPermission } from './useReservationEvents'
import styles from './BusinessConsole.module.scss'

const capacityChoices = Array.from({ length: 10 }, (_, index) => index + 1)

/** 하루 종일 막으면 그날 0시 ~ 다음 날 0시 */
function nextDay(date: string) {
  const [year, month, day] = date.split('-').map(Number)
  const next = new Date(year, month - 1, day + 1)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${next.getFullYear()}-${pad(next.getMonth() + 1)}-${pad(next.getDate())}`
}

/** 막은 시간 한 줄: "12월 25일 (금) 하루 종일" 또는 "12월 25일 (금) 오후 2:00 ~ 오후 4:00" */
function blockLabel(block: ReservationBlock) {
  const start = formatDateTime(block.startsAt)
  const day = start.slice(0, start.indexOf(')') + 1)
  const wholeDay = block.startsAt.slice(11, 16) === '00:00' && block.endsAt.slice(11, 16) === '00:00'
  if (wholeDay && block.endsAt.slice(0, 10) === nextDay(block.startsAt.slice(0, 10))) return `${day} 하루 종일`
  const sameDay = block.startsAt.slice(0, 10) === block.endsAt.slice(0, 10)
  return `${start} ~ ${sameDay ? formatTime(block.endsAt) : formatDateTime(block.endsAt)}`
}

/**
 * 예약 받는 틀(병원): 한 칸의 길이, 한 칸에 받는 예약 수, 예약을 받지 않을 시간.
 * 다 찬 칸과 막은 시간은 보호자가 고를 수 없다(운영시간은 '우리 병원 정보'의 운영시간을 따른다).
 */
export default function ReservationSettings({ businessNumber, slots, onChanged }: {
  businessNumber: string
  /** 칸으로 예약을 받는 업종(병원)인지. 아니면 알림 설정만 보여 준다 */
  slots: boolean
  onChanged: () => void
}) {
  const notifications = useNotificationPermission()
  const [settings, setSettings] = useState<SlotSettings | null>(null)
  const [blocks, setBlocks] = useState<ReservationBlock[] | null>(null)
  const [version, setVersion] = useState(0)
  const [savingSettings, setSavingSettings] = useState(false)
  const [settingsNotice, setSettingsNotice] = useState('')
  const [error, setError] = useState('')

  const [blockDate, setBlockDate] = useState(koreanDate())
  const [wholeDay, setWholeDay] = useState(true)
  const [from, setFrom] = useState('13:00')
  const [to, setTo] = useState('14:00')
  const [blocking, setBlocking] = useState(false)
  const [blockError, setBlockError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    if (!slots) return
    getSlotSettings(businessNumber, controller.signal).then(setSettings).catch(() => {
      if (!controller.signal.aborted) setError('예약 설정을 불러오지 못했어요.')
    })
    return () => controller.abort()
  }, [businessNumber, slots])

  useEffect(() => {
    const controller = new AbortController()
    if (!slots) return
    listBlocks(businessNumber, controller.signal).then(setBlocks).catch(() => {
      if (!controller.signal.aborted) setBlockError('막은 시간을 불러오지 못했어요.')
    })
    return () => controller.abort()
  }, [businessNumber, slots, version])

  async function save(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!settings) return
    setSavingSettings(true)
    setSettingsNotice('')
    setError('')
    try {
      setSettings(await saveSlotSettings(businessNumber, settings))
      setSettingsNotice('저장했어요. 보호자 예약 화면에 바로 반영돼요.')
      onChanged()
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '저장하지 못했어요.')
    } finally {
      setSavingSettings(false)
    }
  }

  async function block(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const note = String(new FormData(event.currentTarget).get('note') ?? '').trim() || null
    const form = event.currentTarget
    setBlocking(true)
    setBlockError('')
    try {
      await addBlock(businessNumber, wholeDay
        ? { startsAt: `${blockDate}T00:00`, endsAt: `${nextDay(blockDate)}T00:00`, note }
        : { startsAt: `${blockDate}T${from}`, endsAt: `${blockDate}T${to}`, note })
      form.reset()
      setVersion((previous) => previous + 1)
      onChanged()
    } catch (failure) {
      setBlockError(failure instanceof Error ? failure.message : '시간을 막지 못했어요.')
    } finally {
      setBlocking(false)
    }
  }

  async function unblock(id: string) {
    setBlockError('')
    try {
      await deleteBlock(businessNumber, id)
      setVersion((previous) => previous + 1)
      onChanged()
    } catch (failure) {
      setBlockError(failure instanceof Error ? failure.message : '막은 시간을 풀지 못했어요.')
    }
  }

  const alerts = (
    <section className={formStyles.form} aria-labelledby="reservation-alerts">
      <h3 id="reservation-alerts">예약 알림</h3>
      <p className={formStyles.hint}>
        신규 예약·변경 요청·보호자 취소를 바로 알려 드려요. 펫생 화면을 보고 있을 때는 화면 위 안내로,
        창이 뒤에 있을 때는 브라우저 알림으로 알려요. 끄면 둘 다 뜨지 않아요(예약 목록과 건수는 그대로 바뀌어요).
      </p>
      <div className={styles.alertRow}>
        <span id="reservation-alerts-label">예약 알림 받기</span>
        <button type="button" role="switch" className={styles.switch} aria-checked={notifications.on}
          aria-labelledby="reservation-alerts-label"
          onClick={() => notifications.on ? notifications.turnOff() : void notifications.turnOn()}>
          <span aria-hidden="true" />
        </button>
      </div>
      {notifications.on && notifications.permission === 'default' && (
        <p className={formStyles.hint}>
          창이 뒤에 있을 때도 받으려면 브라우저 알림을 허용해 주세요.{' '}
          <button type="button" className={styles.linkButton} onClick={() => void notifications.allowBrowser()}>
            브라우저 알림 허용하기
          </button>
        </p>
      )}
      {notifications.on && notifications.permission === 'denied' && (
        <p className={formStyles.hint}>
          브라우저에서 알림이 막혀 있어서 펫생 화면을 보고 있을 때만 알려 드려요.
          주소창 왼쪽 자물쇠를 눌러 알림을 허용하면 창이 뒤에 있을 때도 받을 수 있어요.
        </p>
      )}
    </section>
  )

  if (!slots) return <div className={styles.slotSettings}>{alerts}</div>

  return (
    <div className={styles.slotSettings}>
      {alerts}
      <form className={formStyles.form} onSubmit={(event) => void save(event)}>
        <h3>예약 받는 틀</h3>
        <p className={formStyles.hint}>
          한 칸에 받을 수 있는 예약이 다 차면 그 시간은 보호자 화면에서 &lsquo;마감&rsquo;으로 보이고 고를 수 없어요.
          확인 중인 요청도 자리를 차지해요. 예약은 &lsquo;우리 병원 정보&rsquo;의 운영시간 안에서만 받아요.
        </p>
        {settings ? (
          <div className={formStyles.twoColumns}>
            <label className={formStyles.field}>예약 단위
              <Select value={String(settings.slotMinutes)}
                onChange={(value) => setSettings({ ...settings, slotMinutes: Number(value) })}
                options={slotMinuteChoices.map((minutes) => ({ value: String(minutes), label: `${minutes}분` }))} />
            </label>
            <label className={formStyles.field}>한 칸에 받는 예약 수
              <Select value={String(settings.capacity)}
                onChange={(value) => setSettings({ ...settings, capacity: Number(value) })}
                options={capacityChoices.map((count) => ({
                  value: String(count), label: `${count}건`, hint: count === 1 ? '의사 1명' : undefined,
                }))} />
            </label>
          </div>
        ) : !error && <p className={styles.muted}>불러오는 중이에요.</p>}
        {error && <p className={formStyles.error} role="alert">{error}</p>}
        {settingsNotice && <p className={styles.notice} role="status">{settingsNotice}</p>}
        <div className={formStyles.actions}>
          <button type="submit" disabled={!settings || savingSettings}>{savingSettings ? '저장 중' : '저장'}</button>
        </div>
      </form>

      <form className={formStyles.form} onSubmit={(event) => void block(event)}>
        <h3>예약 안 받는 시간</h3>
        <p className={formStyles.hint}>휴진·수술처럼 예약을 받지 않을 날이나 시간을 막아요. 이미 들어온 예약은 그대로 남아요.</p>
        <div className={formStyles.twoColumns}>
          <label className={formStyles.field}>날짜
            <DateField value={blockDate} onChange={setBlockDate} min={koreanDate()} />
          </label>
          <label className={formStyles.field}>메모 (선택)
            <input name="note" maxLength={100} placeholder="예: 원장님 학회" autoComplete="off" />
          </label>
        </div>
        <label className={styles.checkLine}>
          <input type="checkbox" checked={wholeDay} onChange={(event) => setWholeDay(event.target.checked)} /> 하루 종일
        </label>
        {!wholeDay && (
          <div className={formStyles.timeRow}>
            <TimeSelect label="막기 시작" value={from} onChange={setFrom} from="06:00" to="23:30" />
            <TimeSelect label="막기 끝" value={to} onChange={setTo} from="06:30" to="23:30" />
          </div>
        )}
        {blockError && <p className={formStyles.error} role="alert">{blockError}</p>}
        <div className={formStyles.actions}>
          <button type="submit" disabled={blocking}>{blocking ? '막는 중' : '이 시간 막기'}</button>
        </div>
        {blocks && blocks.length > 0 && (
          <ul className={styles.blockList}>
            {blocks.map((item) => (
              <li key={item.id}>
                <span>
                  {blockLabel(item)}
                  {item.note && <small> · {item.note}</small>}
                </span>
                <button type="button" onClick={() => void unblock(item.id)} aria-label={`${blockLabel(item)} 막은 시간 풀기`}>
                  <Trash2 size={15} aria-hidden="true" /> 풀기
                </button>
              </li>
            ))}
          </ul>
        )}
        {blocks && blocks.length === 0 && <p className={styles.muted}>막아 둔 시간이 없어요.</p>}
      </form>
    </div>
  )
}
