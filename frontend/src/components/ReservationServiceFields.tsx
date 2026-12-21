import { useState } from 'react'
import { reservationKinds } from '../api/reservations'
import styles from './ReservationForm.module.scss'

/** 병원 예약 종류별 남길 말 안내. 진료는 증상을 적게 한다. */
const hospitalNotes: Record<string, { label: string; placeholder: string }> = {
  진료: { label: '증상', placeholder: '예: 며칠째 밥을 잘 안 먹고 기운이 없어요' },
  건강검진: { label: '병원에 남길 말', placeholder: '예: 혈액검사도 같이 받고 싶어요' },
  예방접종: { label: '병원에 남길 말', placeholder: '예: 종합백신 4차예요' },
}

/**
 * 예약 종류(서비스)와 남길 말 칸. 병원처럼 종류가 정해진 업종은 진료·건강검진·예방접종 중에서 고르고,
 * 고른 종류에 맞춰 남길 말 칸의 이름과 예시가 바뀐다(진료면 '증상'). 다른 업종은 서비스를 자유롭게 적는다.
 * 폼에는 serviceName, note 이름으로 들어간다.
 */
export default function ReservationServiceFields({ category, defaultService, defaultNote, noteLabel }: {
  category: string
  defaultService?: string | null
  defaultNote?: string | null
  /** 종류가 정해지지 않은 업종의 남길 말 칸 이름(기본: 업체에 남길 말) */
  noteLabel?: string
}) {
  const kind = reservationKinds[category] ?? reservationKinds.hospital
  const choices = kind.serviceChoices
  const [service, setService] = useState(
    choices && defaultService && choices.includes(defaultService) ? defaultService : choices?.[0] ?? '')
  const note = choices && category === 'hospital' ? hospitalNotes[service] : undefined

  return (
    <>
      {choices ? (
        <fieldset className={styles.choices}>
          <legend>예약 종류</legend>
          {choices.map((choice) => (
            <label key={choice}>
              <input type="radio" name="serviceName" value={choice} checked={service === choice}
                onChange={() => setService(choice)} />
              {choice}
            </label>
          ))}
        </fieldset>
      ) : kind.service && (
        <label className={styles.field}><span>원하는 서비스 <small>(선택)</small></span>
          <input name="serviceName" maxLength={50} defaultValue={defaultService ?? ''} placeholder={kind.servicePlaceholder} />
        </label>
      )}
      <label className={styles.field}><span>{note?.label ?? noteLabel ?? '업체에 남길 말'} <small>(선택)</small></span>
        <textarea name="note" maxLength={500} defaultValue={defaultNote ?? ''}
          placeholder={note?.placeholder ?? kind.notePlaceholder} />
      </label>
    </>
  )
}
