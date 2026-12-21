import { Link, useSearchParams } from 'react-router'
import { useEffect, useState } from 'react'
import { ExternalLink, Info, MapPinOff } from 'lucide-react'
import { getMyPlace, saveMyPlaceInfo } from '../../api/businessHome'
import type { Place } from '../../api/places'
import type { PlaceInfoInput } from '../../api/operatorPlaces'
import PlaceCard from '../../components/PlaceCard'
import PlaceInfoForm from '../../components/PlaceInfoForm'
import { usesSlots } from '../../api/reservations'
import ClosureCalendar from './ClosureCalendar'
import { reservationCategory, useBusiness } from './businessContext'
import styles from './BusinessConsole.module.scss'

const tabs = [
  { id: 'hours', label: '운영시간·공휴일' },
  { id: 'closures', label: '휴진 일정' },
] as const

/**
 * 운영 관리: 언제 문을 여는지 한곳에서 정한다.
 * - 운영시간·공휴일(처음 탭): 업체 찾기에 보이는 진료 형태·요일별 운영시간·공휴일 운영을 고치고 미리 본다.
 * - 휴진 일정: 달력에서 날짜를 골라 그날 휴진할 시간을 정한다(예약을 칸으로 받는 병원).
 */
export function Component() {
  const { business } = useBusiness()
  const [params, setParams] = useSearchParams()
  const calendar = usesSlots(reservationCategory(business) ?? '')
  const tab = calendar && params.get('tab') === 'closures' ? 'closures' : 'hours'
  const [place, setPlace] = useState<Place | null>(null)
  const [placeError, setPlaceError] = useState(false)
  const [saving, setSaving] = useState(false)
  const [notice, setNotice] = useState('')
  const [saveError, setSaveError] = useState('')
  const [formKey, setFormKey] = useState(0)

  useEffect(() => {
    if (!business.placeId) return
    const controller = new AbortController()
    getMyPlace(business.businessNumber, controller.signal).then(setPlace).catch(() => {
      if (!controller.signal.aborted) setPlaceError(true)
    })
    return () => controller.abort()
  }, [business])

  async function save(input: PlaceInfoInput) {
    setSaving(true)
    setNotice('')
    setSaveError('')
    try {
      setPlace(await saveMyPlaceInfo(business.businessNumber, input))
      setFormKey((previous) => previous + 1)
      setNotice('운영 정보를 저장했어요. 업체 찾기에 바로 반영돼요.')
    } catch (failure) {
      setSaveError(failure instanceof Error ? failure.message : '저장하지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  if (!business.placeId) {
    return (
      <>
        <header className={styles.pageHeader}><h1>운영 관리</h1></header>
        <p className={styles.muted}>업체 찾기는 지금 동물병원만 보여 줘요.</p>
      </>
    )
  }

  return (
    <>
      <header className={styles.pageHeader}>
        <h1>운영 관리</h1>
        <p>운영시간·공휴일·휴진을 한곳에서 정해요. 업체 찾기와 보호자 예약 화면에 바로 반영돼요.</p>
      </header>
      {calendar && (
        <div className={styles.tabs} role="tablist" aria-label="운영 관리">
          {tabs.map(({ id, label }) => (
            <button key={id} type="button" role="tab" aria-selected={tab === id}
              onClick={() => setParams(id === 'hours' ? {} : { tab: id }, { replace: true })}>
              {label}
            </button>
          ))}
        </div>
      )}
      {tab === 'closures' ? (
        placeError ? <p role="alert" className={styles.error}>병원 정보를 불러오지 못했어요. 새로고침해 주세요.</p>
          : place ? <ClosureCalendar businessNumber={business.businessNumber} info={place.info} />
            : <p role="status" className={styles.muted}>불러오는 중이에요.</p>
      ) : (
      <div className={styles.split}>
        <section className={styles.panel} aria-labelledby="hours-title">
          <h2 id="hours-title">운영 정보</h2>
          {notice && <p className={styles.notice} role="status">{notice}</p>}
          {saveError && <p className={styles.error} role="alert">{saveError}</p>}
          {placeError ? <p role="alert" className={styles.error}>병원 정보를 불러오지 못했어요. 새로고침해 주세요.</p>
            : place ? (
              <PlaceInfoForm key={formKey} by="business" info={place.info} saving={saving}
                onSave={(input) => void save(input)} />
            ) : <p role="status" className={styles.muted}>불러오는 중이에요.</p>}
        </section>
        <section className={`${styles.panel} ${styles.sticky}`} aria-labelledby="preview-title">
          <h2 id="preview-title">업체 찾기 미리보기</h2>
          <p className={styles.muted}>보호자에게 이렇게 보여요.</p>
          {place && (
            <ul className={styles.preview}>
              <PlaceCard place={place} selected />
            </ul>
          )}
          {business.petsaengPlace && (
            <p className={styles.hint}>
              <Info size={15} aria-hidden="true" />
              공공데이터 목록에 아직 없어 펫생이 직접 올린 병원이에요. 나중에 목록에 올라오면 운영팀이 합쳐 드려요.
            </p>
          )}
          {!business.onMap && (
            <p className={styles.hint}>
              <MapPinOff size={15} aria-hidden="true" />
              주소로 지도 위치를 찾지 못해 지역·이름 검색에만 나와요. 주소가 바뀌었으면 운영팀에 알려 주세요.
            </p>
          )}
          <Link className={styles.textLink} to="/places">
            업체 찾기 열기 <ExternalLink size={14} aria-hidden="true" />
          </Link>
        </section>
      </div>
      )}
    </>
  )
}
