import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { ChevronRight, Search } from 'lucide-react'
import {
  type OperatorPlace, type OperatorPlaceDetail, type PlaceInfoInput, OperatorRequestError,
  deletePlaceInfo, getOperatorPlace, savePlaceInfo, searchOperatorPlaces,
} from '../../api/operatorPlaces'
import { formatVerifiedOn } from '../../api/places'
import OperatorLayout from './OperatorLayout'
import PlaceInfoForm from './PlaceInfoForm'
import styles from './OperatorPage.module.scss'
import placeStyles from './OperatorPlaces.module.scss'

/**
 * 업체 운영 정보 관리. 공공데이터에 없는 운영시간·24시간·야간·응급 진료를 운영자가 확인해 넣는다.
 * 검색어가 없으면 정보를 넣은 업체를 최근 확인순으로 보여 준다.
 */
export function Component() {
  const navigate = useNavigate()
  const [keyword, setKeyword] = useState('')
  const [query, setQuery] = useState('')
  const [places, setPlaces] = useState<OperatorPlace[]>([])
  const [listState, setListState] = useState<'loading' | 'ready' | 'denied' | 'error'>('loading')
  const [selected, setSelected] = useState('')
  const [detail, setDetail] = useState<OperatorPlaceDetail | null>(null)
  const [detailError, setDetailError] = useState(false)
  const [saving, setSaving] = useState(false)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const [refresh, setRefresh] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    searchOperatorPlaces(query ? { q: query } : { withInfo: true }, controller.signal).then((found) => {
      setPlaces(found)
      setListState('ready')
    }).catch((failure) => {
      if (controller.signal.aborted) return
      if (failure instanceof OperatorRequestError && failure.status === 401) {
        navigate('/?next=operator', { replace: true })
      } else {
        setListState(failure instanceof OperatorRequestError && failure.status === 403 ? 'denied' : 'error')
      }
    })
    return () => controller.abort()
  }, [query, refresh, navigate])

  useEffect(() => {
    if (!selected) return
    const controller = new AbortController()
    getOperatorPlace(selected, controller.signal).then(setDetail).catch(() => {
      if (!controller.signal.aborted) setDetailError(true)
    })
    return () => controller.abort()
  }, [selected])

  function submitSearch(event: FormEvent) {
    event.preventDefault()
    setListState('loading')
    setQuery(keyword.trim())
  }

  function choose(id: string) {
    if (id === selected) return
    setSelected(id)
    setDetail(null)
    setDetailError(false)
    setNotice('')
    setError('')
  }

  async function save(input: PlaceInfoInput) {
    if (!detail) return
    setSaving(true)
    setNotice('')
    setError('')
    try {
      setDetail(await savePlaceInfo(detail.id, input))
      setNotice(`${detail.name} 운영 정보를 저장했어요.`)
      setRefresh((previous) => previous + 1)
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '저장하지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  async function remove() {
    if (!detail) return
    setSaving(true)
    setNotice('')
    setError('')
    try {
      await deletePlaceInfo(detail.id)
      setDetail({ ...detail, info: null })
      setNotice(`${detail.name} 운영 정보를 지웠어요.`)
      setRefresh((previous) => previous + 1)
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '지우지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <OperatorLayout title="업체 운영 정보">
      {notice && <p className={styles.notice} role="status">{notice}</p>}
      {listState === 'denied' && <p role="alert">이 계정에는 운영자 권한이 없어요.</p>}
      {listState === 'error' && <p role="alert">업체를 불러오지 못했어요. 새로고침해 주세요.</p>}
      {listState !== 'denied' && (
        <div className={styles.workspace}>
          <section className={styles.panel} aria-labelledby="places-title">
            <h2 id="places-title">{query ? `'${query}' 검색 결과` : '정보를 넣은 업체'}</h2>
            <form className={placeStyles.search} role="search" onSubmit={submitSearch}>
              <Search size={16} aria-hidden="true" />
              <input type="search" value={keyword} maxLength={50} aria-label="업체 이름이나 주소"
                placeholder="업체 이름이나 주소" onChange={(event) => setKeyword(event.target.value)} />
              <button type="submit">검색</button>
            </form>
            {listState === 'loading' ? <p className={styles.empty} role="status">불러오는 중이에요.</p>
              : places.length ? (
                <ul className={styles.applications}>
                  {places.map((place) => (
                    <li key={place.id}>
                      <button type="button" aria-current={selected === place.id ? 'true' : undefined}
                        disabled={saving} onClick={() => choose(place.id)}>
                        <span><strong>{place.name}</strong><small>{place.address ?? '주소 없음'}</small></span>
                        <span className={styles.badge} data-status={place.verifiedOn ? 'approved'
                          : place.operating ? undefined : 'canceled'}>
                          {place.verifiedOn ? `${formatVerifiedOn(place.verifiedOn)} 확인`
                            : place.operating ? '미입력' : '폐업'}
                        </span>
                        <ChevronRight size={16} aria-hidden="true" />
                      </button>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className={styles.empty}>
                  {query ? '찾는 업체가 없어요.' : '아직 운영 정보를 넣은 업체가 없어요. 업체를 검색해서 시작하세요.'}
                </p>
              )}
            {places.length === 50 && <p className={styles.empty}>최대 50곳까지 보여요. 검색어를 더 자세히 넣어 주세요.</p>}
          </section>
          <section className={styles.panel} aria-label="업체 운영 정보 입력">
            {detail?.id === selected ? (
              <>
                <header className={styles.detailHeading}>
                  <div>
                    <h2>{detail.name}</h2>
                    <p>{detail.address ?? '주소 없음'}{detail.phone && ` · ${detail.phone}`}</p>
                  </div>
                  {!detail.operating && <span className={styles.badge} data-status="canceled">폐업</span>}
                </header>
                {error && <p className={placeStyles.error} role="alert">{error}</p>}
                <PlaceInfoForm key={`${detail.id}-${detail.info?.verifiedOn ?? 'none'}-${refresh}`} info={detail.info}
                  saving={saving} onSave={(input) => void save(input)} onDelete={() => void remove()} />
              </>
            ) : (
              <p className={styles.empty} role="status">
                {detailError ? '업체 정보를 불러오지 못했어요.'
                  : selected ? '불러오는 중이에요.' : '왼쪽에서 업체를 고르면 운영 정보를 넣을 수 있어요.'}
              </p>
            )}
          </section>
        </div>
      )}
    </OperatorLayout>
  )
}

export default Component
