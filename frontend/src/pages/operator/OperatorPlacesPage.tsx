import { useEffect, useState, type SubmitEvent } from 'react'
import { useNavigate } from 'react-router'
import { ChevronLeft, ChevronRight, Search } from 'lucide-react'
import {
  type OperatorPlacePage, type OperatorPlaceDetail, type OperatorPlaceQuery, type PlaceInfoInput,
  deletePlaceInfo, getOperatorPlace, initials, savePlaceInfo, searchOperatorPlaces,
} from '../../api/operatorPlaces'
import { ApiError } from '../../api/http'
import { type Province, formatVerifiedOn, getRegions } from '../../api/places'
import Select from '../../components/Select'
import OperatorLayout from './OperatorLayout'
import PlaceInfoForm from '../../components/PlaceInfoForm'
import PlaceMergePanel from './PlaceMergePanel'
import styles from './OperatorPage.module.scss'
import placeStyles from './OperatorPlaces.module.scss'

/**
 * 업체 운영 정보 관리. 공공데이터에 없는 운영시간·24시간·야간·응급 진료를 운영자가 확인해 넣는다.
 * 왼쪽 목록은 영업 중인 병원 전체를 가나다순으로 50곳씩 보여 주고, 지역·초성·입력 여부로 거를 수 있다.
 */
const allValue = '__all__'
const firstQuery: OperatorPlaceQuery = {
  q: '', region1: '', region2: '', initial: '', info: 'all', includeClosed: false, sort: 'name', petsaengOnly: false,
  page: 0,
}
const infoOptions = [
  { value: 'all', label: '운영 정보 전체' },
  { value: 'with', label: '입력한 업체' },
  { value: 'without', label: '아직 미입력' },
]
const sortOptions = [
  { value: 'name', label: '가나다순' },
  { value: 'verified', label: '최근 확인순' },
]
export function Component() {
  const navigate = useNavigate()
  const [keyword, setKeyword] = useState('')
  const [query, setQuery] = useState<OperatorPlaceQuery>(firstQuery)
  const [result, setResult] = useState<OperatorPlacePage | null>(null)
  const [regions, setRegions] = useState<Province[]>([])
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
    searchOperatorPlaces(query, controller.signal).then((found) => {
      setResult(found)
      setListState('ready')
    }).catch((failure) => {
      if (controller.signal.aborted) return
      if (failure instanceof ApiError && failure.status === 401) {
        navigate('/operator/login', { replace: true })
      } else {
        setListState(failure instanceof ApiError && failure.status === 403 ? 'denied' : 'error')
      }
    })
    return () => controller.abort()
  }, [query, refresh, navigate])

  useEffect(() => {
    const controller = new AbortController()
    getRegions('hospital', controller.signal).then(setRegions).catch(() => setRegions([]))
    return () => controller.abort()
  }, [])

  useEffect(() => {
    if (!selected) return
    const controller = new AbortController()
    getOperatorPlace(selected, controller.signal).then(setDetail).catch(() => {
      if (!controller.signal.aborted) setDetailError(true)
    })
    return () => controller.abort()
  }, [selected])

  /** 조건을 바꾸면 첫 페이지부터 다시 본다. */
  function change(next: Partial<OperatorPlaceQuery>) {
    setListState('loading')
    setQuery((previous) => ({ ...previous, page: 0, ...next }))
  }

  function submitSearch(event: SubmitEvent) {
    event.preventDefault()
    change({ q: keyword.trim() })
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

  const province = regions.find((item) => item.name === query.region1)

  return (
    <OperatorLayout title="업체 운영 정보" requires="place_info">
      {notice && <p className={styles.notice} role="status">{notice}</p>}
      {listState === 'denied' && <p role="alert">이 계정에는 운영자 권한이 없어요.</p>}
      {listState === 'error' && <p role="alert">업체를 불러오지 못했어요. 새로고침해 주세요.</p>}
      {listState !== 'denied' && (
        <div className={styles.workspace}>
          <section className={styles.panel} aria-labelledby="places-title">
            <h2 id="places-title" className={placeStyles.listTitle}>
              업체 목록{result && <small>{result.total.toLocaleString()}곳</small>}
            </h2>
            <form className={placeStyles.search} role="search" onSubmit={submitSearch}>
              <Search size={16} aria-hidden="true" />
              <input type="search" value={keyword} maxLength={50} aria-label="업체 이름이나 주소"
                placeholder="업체 이름이나 주소" onChange={(event) => setKeyword(event.target.value)} />
              <button type="submit">검색</button>
            </form>
            <div className={placeStyles.listFilters}>
              <Select label="시·도" placeholder="시·도 전체" value={query.region1 || allValue}
                options={[{ value: allValue, label: '시·도 전체' },
                  ...regions.map((item) => ({ value: item.name, label: item.name, hint: item.places.toLocaleString() }))]}
                onChange={(value) => change({ region1: value === allValue ? '' : value, region2: '' })} />
              <Select label="시·군·구" placeholder="시·군·구 전체" value={query.region2 || allValue}
                disabled={!province || province.districts.length === 0}
                options={[{ value: allValue, label: '시·군·구 전체' },
                  ...(province?.districts ?? []).map((item) => ({
                    value: item.name, label: item.name, hint: item.places.toLocaleString(),
                  }))]}
                onChange={(value) => change({ region2: value === allValue ? '' : value })} />
              <Select label="운영 정보 입력 여부" value={query.info} options={infoOptions}
                onChange={(value) => change({ info: value as OperatorPlaceQuery['info'] })} />
              <Select label="정렬" value={query.sort} options={sortOptions}
                onChange={(value) => change({ sort: value as OperatorPlaceQuery['sort'] })} />
            </div>
            <label className={placeStyles.closedToggle}>
              <input type="checkbox" checked={query.includeClosed}
                onChange={(event) => change({ includeClosed: event.target.checked })} />
              폐업·휴업 업체도 보기
            </label>
            <label className={placeStyles.closedToggle}>
              <input type="checkbox" checked={query.petsaengOnly}
                onChange={(event) => change({ petsaengOnly: event.target.checked })} />
              펫생 직접 등록 병원만 (공공데이터 목록에 없던 병원)
            </label>
            <div className={placeStyles.initials} role="group" aria-label="이름 첫 글자">
              {['', ...initials, 'etc'].map((initial) => (
                <button key={initial || 'all'} type="button" aria-pressed={query.initial === initial}
                  onClick={() => change({ initial })}>
                  {initial === '' ? '전체' : initial === 'etc' ? 'A·1' : initial}
                </button>
              ))}
            </div>
            {listState === 'loading' && !result ? <p className={styles.empty} role="status">불러오는 중이에요.</p>
              : result?.places.length ? (
                <ul className={styles.applications} aria-busy={listState === 'loading'}>
                  {result.places.map((place) => (
                    <li key={place.id}>
                      <button type="button" aria-current={selected === place.id ? 'true' : undefined}
                        disabled={saving} onClick={() => choose(place.id)}>
                        <span>
                          <strong>{place.name}{place.petsaeng && <em className={placeStyles.petsaengTag}>펫생 등록</em>}</strong>
                          <small>{place.address ?? place.region ?? '주소 없음'}</small>
                        </span>
                        <span className={styles.badge} data-status={!place.operating ? 'canceled'
                          : place.verifiedOn ? 'approved' : undefined}>
                          {!place.operating ? '폐업' : place.verifiedOn ? `${formatVerifiedOn(place.verifiedOn)} 확인` : '미입력'}
                        </span>
                        <ChevronRight size={16} aria-hidden="true" />
                      </button>
                    </li>
                  ))}
                </ul>
              ) : <p className={styles.empty}>조건에 맞는 업체가 없어요.</p>}
            {result && result.total > result.pageSize && (
              <nav className={placeStyles.pager} aria-label="목록 페이지">
                <button type="button" disabled={result.page === 0 || listState === 'loading'}
                  onClick={() => setQuery((previous) => ({ ...previous, page: previous.page - 1 }))}>
                  <ChevronLeft size={16} aria-hidden="true" /> 이전
                </button>
                <span>
                  {(result.page * result.pageSize + 1).toLocaleString()}–
                  {Math.min((result.page + 1) * result.pageSize, result.total).toLocaleString()}
                  {' / '}{result.total.toLocaleString()}
                </span>
                <button type="button" disabled={(result.page + 1) * result.pageSize >= result.total
                  || listState === 'loading'}
                  onClick={() => setQuery((previous) => ({ ...previous, page: previous.page + 1 }))}>
                  다음 <ChevronRight size={16} aria-hidden="true" />
                </button>
              </nav>
            )}
          </section>
          <section className={styles.panel} aria-label="업체 운영 정보 입력">
            {detail?.id === selected ? (
              <>
                <header className={styles.detailHeading}>
                  <div>
                    <h2>{detail.name}</h2>
                    <p>{detail.address ?? '주소 없음'}{detail.phone && ` · ${detail.phone}`}</p>
                    {detail.partnerName && <p>연결된 업체: {detail.partnerName}</p>}
                  </div>
                  {detail.petsaeng && <span className={placeStyles.petsaengTag}>펫생 등록</span>}
                  {!detail.operating && <span className={styles.badge} data-status="canceled">폐업</span>}
                </header>
                {error && <p className={placeStyles.error} role="alert">{error}</p>}
                <PlaceInfoForm key={`${detail.id}-${detail.info?.verifiedOn ?? 'none'}-${refresh}`} info={detail.info}
                  saving={saving} onSave={(input) => void save(input)} onDelete={() => void remove()} />
                {detail.petsaeng && <PlaceMergePanel key={detail.id} place={detail} onMerged={(merged) => {
                  setSelected(merged.id)
                  setDetail(merged)
                  setNotice(`${detail.name}을(를) 공공데이터의 ${merged.name}(으)로 합쳤어요.`)
                  setRefresh((previous) => previous + 1)
                }} />}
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
