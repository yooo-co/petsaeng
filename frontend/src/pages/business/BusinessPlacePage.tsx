import { Link } from 'react-router'
import { useEffect, useState } from 'react'
import { ExternalLink, Info, MapPinOff } from 'lucide-react'
import { getMyPlace, saveMyPlaceInfo } from '../../api/businessHome'
import type { Place } from '../../api/places'
import type { PlaceInfoInput } from '../../api/operatorPlaces'
import PlaceCard from '../../components/PlaceCard'
import PlaceInfoForm from '../../components/PlaceInfoForm'
import { useBusiness } from './businessContext'
import styles from './BusinessConsole.module.scss'

/** 우리 병원 정보: 업체 찾기에 보이는 운영 정보를 직접 고치고, 보호자에게 어떻게 보이는지 미리 본다. */
export function Component() {
  const { business } = useBusiness()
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
        <header className={styles.pageHeader}><h1>우리 병원 정보</h1></header>
        <p className={styles.muted}>업체 찾기는 지금 동물병원만 보여 줘요.</p>
      </>
    )
  }

  return (
    <>
      <header className={styles.pageHeader}>
        <h1>우리 병원 정보</h1>
        <p>보호자가 업체 찾기에서 보는 진료 형태와 운영시간이에요. 저장하면 바로 반영돼요.</p>
      </header>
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
    </>
  )
}
