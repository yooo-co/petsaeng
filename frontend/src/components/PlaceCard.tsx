import type { ReactNode } from 'react'
import { BadgeCheck, Phone } from 'lucide-react'
import {
  type Place, dayNames, formatDistance, formatHolidayRule, formatHours, koreanToday, todayHours,
} from '../api/places'
import styles from './PlaceCard.module.scss'

/** 운영 정보 배지: 영업 중/종료, 24시간, 야간, 응급 */
function InfoBadges({ place }: { place: Place }) {
  const info = place.info
  if (!info) return <small className={styles.noInfo}>운영 정보 미확인</small>
  return (
    <span className={styles.infoLine}>
      <span className={styles.badge} data-tone={info.openNow ? 'open' : 'closed'}>
        {info.openNow ? '영업 중' : '영업 종료'}
      </span>
      {info.open24Hours && <span className={styles.badge} data-tone="accent">24시간</span>}
      {info.nightCare && !info.open24Hours && <span className={styles.badge} data-tone="accent">야간 진료</span>}
      {info.emergency && <span className={styles.badge} data-tone="alert">응급 진료</span>}
      {/* 24시간이면 배지로 충분해서 "24시간 운영"을 또 쓰지 않는다. 다만 오늘 공휴일이라 다르게 열면 알린다. */}
      {(!info.open24Hours || (info.todayHoliday && info.holidayMode !== 'open'))
        && <span className={styles.today}>{todayHours(info)}</span>}
    </span>
  )
}

/** 고른 업체의 요일별 운영시간, 메모, 출처·확인일 */
function InfoDetails({ place }: { place: Place }) {
  const info = place.info
  if (!info) {
    return <p className={styles.infoMissing}>아직 운영시간을 확인하지 못했어요. 방문 전에 전화로 확인해 주세요.</p>
  }
  const today = koreanToday()
  return (
    <div className={styles.infoDetails}>
      {!info.open24Hours && (
        <dl className={styles.week}>
          {[1, 2, 3, 4, 5, 6, 7].map((day) => {
            const hours = info.hours.find((item) => item.day === day)
            return (
              <div key={day} data-today={day === today || undefined}>
                <dt>{dayNames[day]}</dt>
                <dd>{hours ? formatHours(hours) : '휴무'}</dd>
              </div>
            )
          })}
        </dl>
      )}
      {formatHolidayRule(info) && <p className={styles.infoNote}>{formatHolidayRule(info)}</p>}
      {info.note && <p className={styles.infoNote}>{info.note}</p>}
    </div>
  )
}

/**
 * 업체 찾기 목록의 업체 카드. 업체 홈의 미리보기에서도 같은 모양으로 쓴다.
 * 고르면(selected) 요일별 운영시간이 펼쳐진다. onSelect가 없으면 누를 수 없는 미리보기다.
 */
export default function PlaceCard({ place, selected, onSelect, actions }: {
  place: Place
  selected: boolean
  onSelect?: () => void
  /** 고른 카드 아래에 붙는 버튼(예: 예약 요청) */
  actions?: ReactNode
}) {
  const content = (
    <>
      <strong>
        {place.name}
        {place.partner && <span className={styles.partner}><BadgeCheck size={14} aria-hidden="true" /> 펫생 인증</span>}
        {place.distanceMeters !== null && <span className={styles.distance}>{formatDistance(place.distanceMeters)}</span>}
      </strong>
      <span>{place.roadAddress ?? place.lotAddress ?? '주소 정보 없음'}</span>
      <InfoBadges place={place} />
      {place.latitude === null && <small>지도 위치 정보가 없어요</small>}
    </>
  )
  return (
    <li className={styles.card} data-selected={selected || undefined}>
      {onSelect ? (
        <button type="button" className={styles.summary} aria-current={selected || undefined} onClick={onSelect}>
          {content}
        </button>
      ) : <div className={styles.summary}>{content}</div>}
      {selected && <InfoDetails place={place} />}
      {selected && actions && <div className={styles.actions}>{actions}</div>}
      {place.phone && (
        <a className={styles.phone} href={`tel:${place.phone}`} aria-label={`${place.name}에 전화하기`}>
          <Phone size={15} aria-hidden="true" /> {place.phone}
        </a>
      )}
    </li>
  )
}
