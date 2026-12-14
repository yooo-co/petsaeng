import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { CustomOverlayMap, Map, MapMarker, MarkerClusterer } from 'react-kakao-maps-sdk'
import { BadgeCheck, List, LocateFixed, MapPinned, PawPrint, Phone, Search, X } from 'lucide-react'
import { type Bounds, type Place, type PlaceCategory, placeCategories, searchPlaces } from '../../api/places'
import { kakaoMapConfigured, useKakaoMap } from '../../lib/kakaoMap'
import styles from './PlacesPage.module.scss'

const seoulCityHall = { lat: 37.5665, lng: 126.978 }

type Status = 'idle' | 'loading' | 'error'

function boundsOf(target: kakao.maps.Map): Bounds {
  const area = target.getBounds()
  return {
    swLat: area.getSouthWest().getLat(), swLng: area.getSouthWest().getLng(),
    neLat: area.getNorthEast().getLat(), neLng: area.getNorthEast().getLng(),
  }
}

export function Component() {
  const [category, setCategory] = useState<PlaceCategory>('hospital')
  const [results, setResults] = useState<Place[]>([])
  const [truncated, setTruncated] = useState(false)
  const [status, setStatus] = useState<Status>('idle')
  const [keyword, setKeyword] = useState('')
  const [activeKeyword, setActiveKeyword] = useState('')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [view, setView] = useState<'list' | 'map'>('list')
  const [map, setMap] = useState<kakao.maps.Map | null>(null)
  const { loading: mapLoading, error: mapError } = useKakaoMap()
  const mapAvailable = kakaoMapConfigured && !mapError
  const request = useRef<AbortController | null>(null)
  const idleTimer = useRef<number | undefined>(undefined)

  const load = useCallback(async (query: { bounds?: Bounds; keyword?: string }, kind: PlaceCategory = category) => {
    request.current?.abort()
    const controller = new AbortController()
    request.current = controller
    setStatus('loading')
    try {
      const found = await searchPlaces(kind, query, controller.signal)
      setResults(found.places)
      setTruncated(found.truncated)
      setStatus('idle')
      return found.places
    } catch {
      if (!controller.signal.aborted) setStatus('error')
      return null
    }
  }, [category])

  useEffect(() => () => {
    request.current?.abort()
    window.clearTimeout(idleTimer.current)
  }, [])

  const loadVisible = useCallback((target: kakao.maps.Map) => load({ bounds: boundsOf(target) }), [load])

  // 모바일에서 숨겨 둔 지도를 다시 보이면 크기를 다시 잰다.
  useEffect(() => {
    if (view === 'map') map?.relayout()
  }, [view, map])

  // 지도를 움직이고 멈추면 보이는 범위 안의 업체를 다시 불러온다. 검색어가 있으면 검색 결과를 유지한다.
  const handleIdle = useCallback((target: kakao.maps.Map) => {
    if (activeKeyword) return
    window.clearTimeout(idleTimer.current)
    idleTimer.current = window.setTimeout(() => void loadVisible(target), 250)
  }, [activeKeyword, loadVisible])

  async function submitSearch(event: FormEvent) {
    event.preventDefault()
    const value = keyword.trim()
    if (!value) return clearSearch()
    setActiveKeyword(value)
    setSelectedId(null)
    const found = await load({ keyword: value })
    const located = found?.filter((place) => place.latitude !== null && place.longitude !== null) ?? []
    if (map && located.length > 0) {
      const area = new kakao.maps.LatLngBounds()
      for (const place of located) area.extend(new kakao.maps.LatLng(place.latitude!, place.longitude!))
      map.setBounds(area)
    }
  }

  function clearSearch() {
    setKeyword('')
    setActiveKeyword('')
    setSelectedId(null)
    if (map) void loadVisible(map)
    else setResults([])
  }

  function changeCategory(next: PlaceCategory) {
    setCategory(next)
    setSelectedId(null)
    if (activeKeyword) void load({ keyword: activeKeyword }, next)
    else if (map) void load({ bounds: boundsOf(map) }, next)
  }

  function mapCreated(created: kakao.maps.Map) {
    if (map) return
    setMap(created)
    if (!activeKeyword) void loadVisible(created)
  }

  function select(place: Place) {
    setSelectedId(place.id)
    if (map && place.latitude !== null && place.longitude !== null) {
      map.panTo(new kakao.maps.LatLng(place.latitude, place.longitude))
      setView('map')
    }
  }

  function locate() {
    navigator.geolocation?.getCurrentPosition((position) => {
      map?.setLevel(5)
      map?.panTo(new kakao.maps.LatLng(position.coords.latitude, position.coords.longitude))
    })
  }

  const selected = results.find((place) => place.id === selectedId)
  const located = results.filter((place) => place.latitude !== null && place.longitude !== null)
  const categoryLabel = placeCategories.find((item) => item.id === category)?.label ?? ''

  return (
    <main className={styles.page}>
      <header className={styles.header}>
        <Link to="/home"><PawPrint size={19} aria-hidden="true" /> 펫생</Link>
      </header>
      <h1 className={styles.title}>업체 찾기</h1>

      <div className={styles.categories} role="group" aria-label="업종">
        {placeCategories.map((item) => (
          <button key={item.id} type="button" aria-pressed={item.id === category} disabled={!item.enabled}
            onClick={() => changeCategory(item.id)}>
            {item.label}{!item.enabled && <small>준비 중</small>}
          </button>
        ))}
      </div>

      <form className={styles.search} role="search" onSubmit={submitSearch}>
        <Search size={18} aria-hidden="true" />
        <input type="search" value={keyword} maxLength={50} onChange={(event) => setKeyword(event.target.value)}
          placeholder={`${categoryLabel} 이름이나 주소로 검색`} aria-label={`${categoryLabel} 검색`} />
        {activeKeyword && (
          <button type="button" className={styles.clear} onClick={clearSearch} aria-label="검색 지우기">
            <X size={16} aria-hidden="true" />
          </button>
        )}
        <button type="submit">검색</button>
      </form>

      {mapAvailable && (
        <div className={styles.viewToggle} role="group" aria-label="보기 방식">
          <button type="button" aria-pressed={view === 'list'} onClick={() => setView('list')}>
            <List size={16} aria-hidden="true" /> 목록
          </button>
          <button type="button" aria-pressed={view === 'map'} onClick={() => setView('map')}>
            <MapPinned size={16} aria-hidden="true" /> 지도
          </button>
        </div>
      )}

      <div className={styles.layout} data-view={view} data-map={mapAvailable}>
        <section className={styles.results} aria-labelledby="place-results">
          <h2 id="place-results" className={styles.resultsHeading}>
            {activeKeyword ? `'${activeKeyword}' 검색 결과` : mapAvailable ? '지도 안의 업체' : '검색 결과'}
            <span>{results.length}{truncated && '+'}곳</span>
          </h2>
          <p role="status" className={styles.note}>
            {status === 'loading' && '불러오는 중이에요.'}
            {status === 'error' && '업체를 불러오지 못했어요. 잠시 후 다시 시도해 주세요.'}
            {status === 'idle' && truncated && (activeKeyword
              ? '결과가 많아 일부만 보여 드려요. 검색어를 더 자세히 입력해 보세요.'
              : '업체가 많아 가까운 곳부터 일부만 보여 드려요. 지도를 확대해 보세요.')}
            {status === 'idle' && !mapAvailable && !activeKeyword && results.length === 0
              && '이름이나 주소로 검색해 보세요.'}
            {status === 'idle' && results.length === 0 && (activeKeyword || mapAvailable)
              && (activeKeyword ? '검색 결과가 없어요.' : '이 지역에는 등록된 업체가 없어요.')}
          </p>
          <ul className={styles.list}>
            {results.map((place) => (
              <li key={place.id}>
                <button type="button" aria-current={place.id === selectedId || undefined} onClick={() => select(place)}>
                  <strong>
                    {place.name}
                    {place.partner && <span className={styles.partner}><BadgeCheck size={14} aria-hidden="true" /> 펫생 인증</span>}
                  </strong>
                  <span>{place.roadAddress ?? place.lotAddress ?? '주소 정보 없음'}</span>
                  {place.latitude === null && <small>지도 위치 정보가 없어요</small>}
                </button>
                {place.phone && (
                  <a className={styles.phone} href={`tel:${place.phone}`} aria-label={`${place.name}에 전화하기`}>
                    <Phone size={15} aria-hidden="true" /> {place.phone}
                  </a>
                )}
              </li>
            ))}
          </ul>
        </section>

        {mapAvailable && (
          <section className={styles.mapArea} aria-label="지도">
            {mapLoading ? <p className={styles.note}>지도를 불러오는 중이에요.</p> : (
              <Map className={styles.map} center={seoulCityHall} level={5} onCreate={mapCreated} onIdle={handleIdle}
                onClick={() => setSelectedId(null)}>
                <MarkerClusterer averageCenter minLevel={7}>
                  {located.map((place) => (
                    <MapMarker key={place.id} position={{ lat: place.latitude!, lng: place.longitude! }}
                      title={place.name} onClick={() => setSelectedId(place.id)} />
                  ))}
                </MarkerClusterer>
                {selected && selected.latitude !== null && selected.longitude !== null && (
                  <CustomOverlayMap position={{ lat: selected.latitude, lng: selected.longitude }} yAnchor={1.45}
                    zIndex={3}>
                    <div className={styles.overlay}>
                      <strong>{selected.name}</strong>
                      <span>{selected.roadAddress ?? selected.lotAddress}</span>
                      {selected.phone && <a href={`tel:${selected.phone}`}>{selected.phone}</a>}
                    </div>
                  </CustomOverlayMap>
                )}
              </Map>
            )}
            <button type="button" className={styles.locate} onClick={locate} aria-label="내 위치로 이동">
              <LocateFixed size={18} aria-hidden="true" />
            </button>
          </section>
        )}
      </div>
      <p className={styles.source}>병원 정보: 행정안전부 동물병원 조회서비스(공공데이터포털). 실제 운영 여부는 방문 전에 확인해 주세요.</p>
    </main>
  )
}

export default Component
