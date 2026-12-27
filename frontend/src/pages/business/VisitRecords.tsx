import { useEffect, useState, type SubmitEvent } from 'react'
import { categoryLabels, visitCategory } from '../../api/petNotebook'
import { type Reservation, formatDateTime } from '../../api/reservations'
import { type VisitRecord, listVisitRecords, sendVisitRecord } from '../../api/visitRecords'
import formStyles from '../../components/ReservationForm.module.scss'
import styles from './VisitRecords.module.scss'

/** 병원에서 고르는 '한 일' */
const categories = ['medical', 'checkup', 'vaccine', 'medication', 'other'] as const

/** 방문 기록 창. 보낸 기록이 없으면 바로 쓰는 칸을, 있으면 보낸 기록을 보여 주고 고치거나 더 보낸다. */
export default function VisitRecords({ reservation, onBusy, onClose, onSent }: {
  reservation: Reservation
  onBusy: (busy: boolean) => void
  onClose: () => void
  onSent: (message: string) => void
}) {
  const [records, setRecords] = useState<VisitRecord[] | null>(null)
  const [editing, setEditing] = useState<VisitRecord | 'new' | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    listVisitRecords(reservation, controller.signal).then(setRecords).catch((failure) => {
      if (!controller.signal.aborted) setError(failure instanceof Error ? failure.message : '보낸 기록을 불러오지 못했어요.')
    })
    return () => controller.abort()
  }, [reservation])

  if (!records) {
    return (
      <div className={formStyles.form}>
        {error ? <p role="alert" className={formStyles.error}>{error}</p>
          : <p role="status" className={formStyles.hint}>불러오는 중이에요.</p>}
        <div className={formStyles.actions}><button type="button" onClick={onClose}>닫기</button></div>
      </div>
    )
  }
  if (editing || records.length === 0) {
    const record = editing && editing !== 'new' ? editing : undefined
    return <RecordForm key={record?.id ?? 'new'} reservation={reservation} record={record} onBusy={onBusy}
      onClose={() => records.length ? setEditing(null) : onClose()} onSent={onSent} />
  }
  return (
    <div className={formStyles.form}>
      <p className={formStyles.hint}>
        보호자 수첩에 저장된 기록이에요. {reservation.canRecord ? '수정하면 수첩에도 바로 바뀌어요.' : '이제 수정할 수 없어요.'}
      </p>
      <ul className={styles.sent}>
        {records.map((record) => (
          <li key={record.id}>
            <div>
              <strong>{record.title}</strong> <small>{categoryLabels[record.category]}</small>
              {record.notes && <p>{record.notes}</p>}
              {record.careGuide && <p className={styles.guide}>집에서 주의할 점: {record.careGuide}</p>}
            </div>
            {reservation.canRecord && (
              <button type="button" aria-label={`${record.title} 수정`} onClick={() => setEditing(record)}>수정</button>
            )}
          </li>
        ))}
      </ul>
      <div className={formStyles.actions}>
        <button type="button" onClick={onClose}>닫기</button>
        {reservation.canRecord && <button type="button" onClick={() => setEditing('new')}>기록 하나 더 쓰기</button>}
      </div>
    </div>
  )
}

function RecordForm({ reservation, record, onBusy, onClose, onSent }: {
  reservation: Reservation
  record?: VisitRecord
  onBusy: (busy: boolean) => void
  onClose: () => void
  onSent: (message: string) => void
}) {
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const first = record?.category ?? visitCategory(reservation.serviceName)

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (saving) return
    const form = new FormData(event.currentTarget)
    const text = (name: string) => String(form.get(name) ?? '').trim()
    setSaving(true)
    onBusy(true)
    setError('')
    try {
      await sendVisitRecord(reservation, { category: text('category'), title: text('title'), notes: text('notes'),
        careGuide: text('careGuide') || null }, record?.id)
      onSent(record ? '수정한 기록을 보호자 수첩에 반영했어요.' : `${reservation.customerName}님 수첩에 방문 기록을 보냈어요.`)
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '기록을 보내지 못했어요. 다시 시도해 주세요.')
    } finally {
      setSaving(false)
      onBusy(false)
    }
  }

  return (
    <form className={formStyles.form} onSubmit={(event) => void submit(event)}>
      <p className={formStyles.hint}>
        {formatDateTime(reservation.startsAt)} 방문 · {reservation.customerName}
      </p>
      <fieldset className={formStyles.choices}>
        <legend>한 일</legend>
        {categories.map((category) => (
          <label key={category}>
            <input type="radio" name="category" value={category} defaultChecked={category === first} />
            {categoryLabels[category]}
          </label>
        ))}
      </fieldset>
      <label className={formStyles.field}>제목
        <input name="title" required maxLength={100} autoComplete="off" defaultValue={record?.title}
          placeholder="예: 뒷다리 진료" />
      </label>
      <label className={formStyles.field}><span>내용 <small>(선택)</small></span>
        <textarea name="notes" maxLength={1000} defaultValue={record?.notes}
          placeholder="예: 엑스레이에서 뼈 이상은 없었어요." />
      </label>
      <label className={formStyles.field}><span>집에서 주의할 점 <small>(선택)</small></span>
        <textarea name="careGuide" maxLength={500} defaultValue={record?.careGuide ?? ''}
          placeholder="예: 2주 동안 계단과 점프를 쉬어 주세요." />
      </label>
      <p className={formStyles.hint}>보호자 수첩에 병원 이름과 함께 저장돼요. 보호자는 고치거나 지울 수 없어요. 잘못 보냈으면 방문하고 30일까지 수정할 수 있어요.</p>
      {error && <p className={formStyles.error} role="alert">{error}</p>}
      <div className={formStyles.actions}>
        <button type="button" className="cancel-button" onClick={onClose} disabled={saving}>취소</button>
        <button type="submit" disabled={saving}>{saving ? '보내는 중' : record ? '수정하기' : '보호자에게 보내기'}</button>
      </div>
    </form>
  )
}
