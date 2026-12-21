import { useEffect, useState, type SubmitEvent } from 'react'
import { type SlotSettings, getSlotSettings, saveSlotSettings, slotMinuteChoices } from '../../api/reservations'
import Select from '../../components/Select'
import formStyles from '../../components/ReservationForm.module.scss'
import { useNotificationPermission } from './useReservationEvents'
import styles from './BusinessConsole.module.scss'

const capacityChoices = Array.from({ length: 10 }, (_, index) => index + 1)

/**
 * 예약 설정: 예약 알림, 예약 받는 틀(병원: 한 칸의 길이, 한 칸에 받는 예약 수).
 * 다 찬 칸과 막은 시간은 보호자가 고를 수 없다(운영시간·휴진은 '운영 관리'에서 정한다).
 */
export default function ReservationSettings({ businessNumber, slots, onChanged }: {
  businessNumber: string
  /** 칸으로 예약을 받는 업종(병원)인지. 아니면 알림 설정만 보여 준다 */
  slots: boolean
  onChanged: () => void
}) {
  const notifications = useNotificationPermission()
  const [settings, setSettings] = useState<SlotSettings | null>(null)
  const [savingSettings, setSavingSettings] = useState(false)
  const [settingsNotice, setSettingsNotice] = useState('')
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    if (!slots) return
    getSlotSettings(businessNumber, controller.signal).then(setSettings).catch(() => {
      if (!controller.signal.aborted) setError('예약 설정을 불러오지 못했어요.')
    })
    return () => controller.abort()
  }, [businessNumber, slots])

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
          확인 중인 요청도 자리를 차지해요. 예약은 &lsquo;운영 관리&rsquo;의 운영시간 안에서만 받고, 휴진도 거기서 정해요.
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

    </div>
  )
}
