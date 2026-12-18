import { Link, useNavigate } from 'react-router'
import { useEffect, useState } from 'react'
import { ExternalLink, Info, MapPinOff, Store } from 'lucide-react'
import { businessCategories, logout } from '../../api/businessApplications'
import { type MyBusiness, formatBusinessNumber, getMyBusinesses, getMyPlace, saveMyPlaceInfo } from '../../api/businessHome'
import type { Place } from '../../api/places'
import type { PlaceInfoInput } from '../../api/operatorPlaces'
import { businessHome } from '../../api/session'
import PlaceCard from '../../components/PlaceCard'
import PlaceInfoForm from '../../components/PlaceInfoForm'
import Select from '../../components/Select'
import styles from './BusinessHomePage.module.scss'

const categoryLabels = new Map<string, string>(businessCategories)

/**
 * 업체 홈. 승인된 업체가 자기 병원의 운영 정보를 직접 고치고, 보호자에게 어떻게 보이는지 미리 본다.
 * 사업자 정보는 심사받은 정보라 여기서는 보여 주기만 한다.
 */
export default function BusinessHomePage() {
  const navigate = useNavigate()
  const [businesses, setBusinesses] = useState<MyBusiness[] | null>(null)
  const [current, setCurrent] = useState('')
  const [error, setError] = useState('')
  const [loggingOut, setLoggingOut] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    getMyBusinesses(controller.signal).then((items) => {
      if (!items) {
        navigate('/', { replace: true })
      } else if (items.length === 0) {
        // 아직 승인된 업체가 없으면 신청 내역으로 보낸다.
        navigate(businessHome(true, false), { replace: true })
      } else {
        setBusinesses(items)
        setCurrent(items[0].businessNumber)
      }
    }).catch(() => {
      if (!controller.signal.aborted) setError('업체 정보를 불러올 수 없어요. 새로고침해 주세요.')
    })
    return () => controller.abort()
  }, [navigate])

  async function signOut() {
    setLoggingOut(true)
    setError('')
    try {
      await logout()
      navigate('/', { replace: true })
    } catch {
      setError('로그아웃할 수 없어요. 다시 시도해 주세요.')
      setLoggingOut(false)
    }
  }

  const business = businesses?.find((item) => item.businessNumber === current)

  return (
    <main className={styles.page}>
      <header className={styles.header}>
        <span><Store size={22} aria-hidden="true" /> 펫생 업체</span>
        {businesses && (
          <button type="button" onClick={signOut} disabled={loggingOut}>
            {loggingOut ? '로그아웃 중' : '로그아웃'}
          </button>
        )}
      </header>
      {error && <p role="alert" className={styles.error}>{error}</p>}
      {business ? (
        <>
          <div className={styles.titleRow}>
            <div>
              <p className={styles.eyebrow}>업체 홈</p>
              <h1>{business.name}</h1>
              <p className={styles.categories}>
                {business.categories.map((category) => categoryLabels.get(category) ?? category).join(' · ')}
              </p>
            </div>
            {businesses && businesses.length > 1 && (
              <div className={styles.switcher}>
                <Select label="업체 고르기" value={current}
                  options={businesses.map((item) => ({ value: item.businessNumber, label: item.name }))}
                  onChange={setCurrent} />
              </div>
            )}
          </div>
          <BusinessWorkspace key={business.businessNumber} business={business} />
        </>
      ) : !error && <p role="status" className={styles.loading}>업체 정보를 불러오는 중이에요.</p>}
    </main>
  )
}

function BusinessWorkspace({ business }: { business: MyBusiness }) {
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

  return (
    <div className={styles.workspace}>
      <section className={styles.panel} aria-labelledby="hours-title">
        <h2 id="hours-title">운영 정보</h2>
        {!business.placeId ? (
          <p className={styles.muted}>
            업체 찾기는 지금 동물병원만 보여 줘요. 다른 업종은 열리는 대로 여기서 운영 정보를 넣을 수 있어요.
          </p>
        ) : (
          <>
            <p className={styles.muted}>
              보호자가 업체 찾기에서 보는 진료 형태와 운영시간이에요. 저장하면 &lsquo;업체 직접 입력&rsquo;으로 바로 반영돼요.
            </p>
            {notice && <p className={styles.notice} role="status">{notice}</p>}
            {saveError && <p className={styles.error} role="alert">{saveError}</p>}
            {placeError ? <p role="alert" className={styles.error}>병원 정보를 불러오지 못했어요. 새로고침해 주세요.</p>
              : place ? (
                <PlaceInfoForm key={formKey} by="business" info={place.info} saving={saving}
                  onSave={(input) => void save(input)} />
              ) : <p role="status" className={styles.muted}>불러오는 중이에요.</p>}
          </>
        )}
      </section>

      <aside className={styles.aside}>
        {business.placeId && (
          <section className={styles.panel} aria-labelledby="preview-title">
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
            <Link className={styles.placesLink} to="/places">
              업체 찾기 열기 <ExternalLink size={14} aria-hidden="true" />
            </Link>
          </section>
        )}

        <section className={styles.panel} aria-labelledby="business-title">
          <h2 id="business-title">업체 기본 정보</h2>
          <dl className={styles.facts}>
            <div><dt>사업자등록번호</dt><dd>{formatBusinessNumber(business.businessNumber)}</dd></div>
            <div><dt>대표자</dt><dd>{business.representativeName}</dd></div>
            <div><dt>개업일</dt><dd>{business.openingDate}</dd></div>
            <div><dt>업체 전화번호</dt><dd>{business.contactPhone}</dd></div>
            <div><dt>사업장 주소</dt><dd>{business.address}</dd></div>
          </dl>
          <p className={styles.hint}>
            <Info size={15} aria-hidden="true" />
            가입 심사에서 확인한 정보라 여기서 바꿀 수 없어요. 바뀌었으면 운영팀에 알려 주세요.
          </p>
        </section>
      </aside>
    </div>
  )
}
