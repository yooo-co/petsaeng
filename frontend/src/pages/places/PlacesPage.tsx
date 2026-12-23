import { useCallback, useEffect, useRef, useState, type SubmitEvent } from 'react'
import { Link } from 'react-router'
import { Circle, CustomOverlayMap, Map, MapMarker, MarkerClusterer } from 'react-kakao-maps-sdk'
import { CalendarPlus, List, LocateFixed, MapPinned, Navigation, RotateCw, Search, X } from 'lucide-react'
import Logo from '../../components/Logo'
import {
  type Bounds, type InfoFilters, type Nearby, type Place, type PlaceCategory, type PlaceQuery, type Province,
  formatDistance, getRegions, infoFilterLabels, noInfoFilters, placeCategories, searchPlaces, todayHours,
} from '../../api/places'
import { kakaoMapConfigured, useKakaoMap } from '../../lib/kakaoMap'
import Select from '../../components/Select'
import PlaceCard from '../../components/PlaceCard'
import Modal from '../../components/Modal'
import ReservationRequestForm from '../../components/ReservationRequestForm'
import styles from './PlacesPage.module.scss'

type Status = 'idle' | 'loading' | 'error'

/** 지금 무엇으로 찾고 있는지. 지도를 움직였을 때 다시 불러올지 정한다. */
type Mode =
  | { kind: 'map' }
  | { kind: 'keyword'; keyword: string }
  | { kind: 'region'; region1: string; region2: string }
  | ({ kind: 'nearby' } & Nearby)

const radiusOptions = [1000, 3000, 5000]
/** Radix Select는 빈 값을 항목으로 못 쓴다. '전체'·'해제'를 이 값으로 대신한다. */
const allRegions = '__all__'
const lastViewKey = 'petsaeng.places.view'
const seoulCityHall = { lat: 37.5665, lng: 126.978, level: 5 }

/** 마지막으로 본 지도 위치. 브라우저 저장소를 못 쓰면 서울시청에서 시작한다. */
function readLastView() {
  try {
    const saved = JSON.parse(localStorage.getItem(lastViewKey) ?? 'null')
    // 한국 밖을 가리키는 값(잘못 저장된 위치)은 쓰지 않는다.
    if (saved?.lat > 32 && saved.lat < 39.5 && saved.lng > 124 && saved.lng < 132 && typeof saved.level === 'number') {
      return saved as typeof seoulCityHall
    }
  } catch { /* 저장소를 못 쓰는 환경 */ }
  return seoulCityHall
}

function saveLastView(target: kakao.maps.Map) {
  try {
    const center = target.getCenter()
    localStorage.setItem(lastViewKey, JSON.stringify({ lat: center.getLat(), lng: center.getLng(), level: target.getLevel() }))
  } catch { /* 저장하지 못해도 화면은 그대로 쓴다 */ }
}

function boundsOf(target: kakao.maps.Map): Bounds {
  const area = target.getBounds()
  return {
    swLat: area.getSouthWest().getLat(), swLng: area.getSouthWest().getLng(),
    neLat: area.getNorthEast().getLat(), neLng: area.getNorthEast().getLng(),
  }
}

function queryOf(mode: Mode, map: kakao.maps.Map | null, filters: InfoFilters): PlaceQuery | null {
  switch (mode.kind) {
    case 'map': return map ? { bounds: boundsOf(map), filters } : null
    case 'keyword': return { keyword: mode.keyword, filters }
    case 'region': return { region1: mode.region1, region2: mode.region2 || undefined, filters }
    case 'nearby': return { near: { lat: mode.lat, lng: mode.lng, radius: mode.radius }, filters }
  }
}

function headingOf(mode: Mode, mapAvailable: boolean) {
  switch (mode.kind) {
    case 'map': return mapAvailable ? '지도 안의 업체' : '업체 찾기'
    case 'keyword': return `'${mode.keyword}' 검색 결과`
    case 'region': return `${mode.region1}${mode.region2 ? ` ${mode.region2}` : ''}`
    case 'nearby': return `내 주변 ${formatDistance(mode.radius)}`
  }
}

const locationErrors: Record<number, string> = {
  1: '위치 권한이 꺼져 있어요. 브라우저 설정에서 허용하거나 지역을 골라 주세요.',
  2: '현재 위치를 찾지 못했어요. 잠시 후 다시 시도하거나 지역을 골라 주세요.',
  3: '위치를 찾는 데 시간이 너무 걸려요. 다시 시도하거나 지역을 골라 주세요.',
}

export function Component() {
  const [category, setCategory] = useState<PlaceCategory>('hospital')
  const [mode, setMode] = useState<Mode>({ kind: 'map' })
  const [results, setResults] = useState<Place[]>([])
  const [truncated, setTruncated] = useState(false)
  const [status, setStatus] = useState<Status>('idle')
  const [keyword, setKeyword] = useState('')
  const [regions, setRegions] = useState<Province[]>([])
  const [radius, setRadius] = useState(3000)
  const [locating, setLocating] = useState(false)
  const [locationError, setLocationError] = useState('')
  const [mapMoved, setMapMoved] = useState(false)
  const [filters, setFilters] = useState<InfoFilters>(noInfoFilters)
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [reserving, setReserving] = useState<Place | null>(null)
  const [reserveNotice, setReserveNotice] = useState('')

  // 예약 요청 안내는 잠시 보여 주고 사라진다.
  useEffect(() => {
    if (!reserveNotice) return
    const timer = window.setTimeout(() => setReserveNotice(''), 6000)
    return () => window.clearTimeout(timer)
  }, [reserveNotice])
  const [view, setView] = useState<'list' | 'map'>('list')
  const [map, setMap] = useState<kakao.maps.Map | null>(null)
  const [initialView] = useState(readLastView)
  const { loading: mapLoading, error: mapError } = useKakaoMap()
  const mapAvailable = kakaoMapConfigured && !mapError
  const request = useRef<AbortController | null>(null)
  const idleTimer = useRef<number | undefined>(undefined)
  // 결과에 맞춰 지도를 옮길 때 생기는 idle에서는 "다시 찾기" 버튼을 띄우지 않는다.
  const movingByCode = useRef(false)

  useEffect(() => () => {
    request.current?.abort()
    window.clearTimeout(idleTimer.current)
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    getRegions(category, controller.signal).then(setRegions).catch(() => {
      if (!controller.signal.aborted) setRegions([])
    })
    return () => controller.abort()
  }, [category])

  // 모바일에서 숨겨 둔 지도를 다시 보이면 크기를 다시 잰다.
  useEffect(() => {
    if (view === 'map') map?.relayout()
  }, [view, map])

  const load = useCallback(async (query: PlaceQuery, kind: PlaceCategory) => {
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
  }, [])

  /** 찾는 방법을 바꾸고 결과를 불러온 뒤, 지도를 결과에 맞춘다. */
  async function run(next: Mode, kind: PlaceCategory = category, target: kakao.maps.Map | null = map,
    nextFilters: InfoFilters = filters) {
    setMode(next)
    setMapMoved(false)
    setSelectedId(null)
    const query = queryOf(next, target, nextFilters)
    if (!query) {
      setResults([])
      return
    }
    const found = await load(query, kind)
    if (!target || !found || next.kind === 'map') return
    const area = new kakao.maps.LatLngBounds()
    if (next.kind === 'nearby') {
      // 반경 원 전체가 보이게 맞춘다.
      const latDelta = next.radius / 111_320
      const lngDelta = latDelta / Math.cos(next.lat * Math.PI / 180)
      area.extend(new kakao.maps.LatLng(next.lat - latDelta, next.lng - lngDelta))
      area.extend(new kakao.maps.LatLng(next.lat + latDelta, next.lng + lngDelta))
    } else {
      const located = found.filter((place) => place.latitude !== null && place.longitude !== null)
      if (located.length === 0) return
      for (const place of located) area.extend(new kakao.maps.LatLng(place.latitude!, place.longitude!))
    }
    movingByCode.current = true
    target.setBounds(area)
  }

  // 지도를 멈추면 위치를 기억하고, 지도 범위로 찾는 중이면 다시 불러온다.
  // 다른 방법으로 찾는 중에 사용자가 지도를 옮기면 "이 지역에서 다시 찾기"를 띄운다.
  const handleIdle = useCallback((target: kakao.maps.Map) => {
    saveLastView(target)
    if (movingByCode.current) {
      movingByCode.current = false
      return
    }
    if (mode.kind !== 'map') {
      setMapMoved(true)
      return
    }
    window.clearTimeout(idleTimer.current)
    idleTimer.current = window.setTimeout(() => void load({ bounds: boundsOf(target), filters }, category), 250)
  }, [mode.kind, load, category, filters])

  function mapCreated(created: kakao.maps.Map) {
    if (map) return
    setMap(created)
    if (mode.kind === 'map') void run(mode, category, created)
  }

  function submitSearch(event: SubmitEvent) {
    event.preventDefault()
    const value = keyword.trim()
    if (value) void run({ kind: 'keyword', keyword: value })
    else backToMap()
  }

  function backToMap() {
    setKeyword('')
    void run({ kind: 'map' })
  }

  function changeCategory(next: PlaceCategory) {
    setCategory(next)
    void run(mode, next)
  }

  function toggleFilter(key: keyof InfoFilters) {
    const next = { ...filters, [key]: !filters[key] }
    setFilters(next)
    if (mode.kind === 'map' && !map) return
    void run(mode, category, map, next)
  }

  function chooseProvince(region1: string) {
    if (region1) void run({ kind: 'region', region1, region2: '' })
    else backToMap()
  }

  function chooseDistrict(region2: string) {
    if (mode.kind === 'region') void run({ ...mode, region2 })
  }

  function findNearby(nextRadius = radius) {
    setLocationError('')
    // 켜진 거리를 다시 누르면 끄고 지도에 보이는 업체로 돌아간다.
    if (mode.kind === 'nearby' && mode.radius === nextRadius) {
      backToMap()
      return
    }
    setRadius(nextRadius)
    if (mode.kind === 'nearby') {
      void run({ ...mode, radius: nextRadius })
      return
    }
    if (!navigator.geolocation) {
      setLocationError('이 브라우저는 위치 찾기를 지원하지 않아요. 지역을 골라 주세요.')
      return
    }
    setLocating(true)
    navigator.geolocation.getCurrentPosition((position) => {
      setLocating(false)
      void run({ kind: 'nearby', lat: position.coords.latitude, lng: position.coords.longitude, radius: nextRadius })
    }, (error) => {
      setLocating(false)
      setLocationError(locationErrors[error.code] ?? locationErrors[2])
    }, { enableHighAccuracy: false, timeout: 10_000, maximumAge: 60_000 })
  }

  /** 지도 버튼: 위치를 새로 받아 지금 고른 반경으로 찾는다. */
  function refreshLocation() {
    setLocationError('')
    if (!navigator.geolocation) {
      setLocationError('이 브라우저는 위치 찾기를 지원하지 않아요. 지역을 골라 주세요.')
      return
    }
    setLocating(true)
    navigator.geolocation.getCurrentPosition((position) => {
      setLocating(false)
      void run({ kind: 'nearby', lat: position.coords.latitude, lng: position.coords.longitude, radius })
    }, (error) => {
      setLocating(false)
      setLocationError(locationErrors[error.code] ?? locationErrors[2])
    }, { enableHighAccuracy: false, timeout: 10_000, maximumAge: 0 })
  }

  function select(place: Place) {
    setSelectedId(place.id)
    if (map && place.latitude !== null && place.longitude !== null) {
      movingByCode.current = true
      map.panTo(new kakao.maps.LatLng(place.latitude, place.longitude))
      setView('map')
    }
  }

  const selected = results.find((place) => place.id === selectedId)
  const located = results.filter((place) => place.latitude !== null && place.longitude !== null)
  const categoryLabel = placeCategories.find((item) => item.id === category)?.label ?? ''
  const province = mode.kind === 'region' ? regions.find((item) => item.name === mode.region1) : undefined
  const filtering = Object.values(filters).some(Boolean)
  const empty = status === 'idle' && results.length === 0
  const emptyMessage = mode.kind === 'map'
    ? (mapAvailable ? '이 지역에는 등록된 업체가 없어요.' : '이름·주소로 검색하거나, 지역을 고르거나, 내 주변에서 찾아보세요.')
    : mode.kind === 'nearby' ? '반경 안에 업체가 없어요. 반경을 넓혀 보세요.'
      : mode.kind === 'keyword' ? '검색 결과가 없어요.' : '이 지역에는 등록된 업체가 없어요.'
  const truncatedMessage = mode.kind === 'map' ? '업체가 많아 가까운 곳부터 일부만 보여 드려요. 지도를 확대해 보세요.'
    : mode.kind === 'nearby' ? '업체가 많아 가까운 곳부터 일부만 보여 드려요. 반경을 줄여 보세요.'
      : mode.kind === 'region' ? '업체가 많아 일부만 보여 드려요. 시·군·구를 골라 보세요.'
        : '결과가 많아 일부만 보여 드려요. 검색어를 더 자세히 입력해 보세요.'

  return (
    <main className={styles.page}>
      <header className={styles.header}>
        <Link to="/home" aria-label="펫생 홈"><Logo /></Link>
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
        {mode.kind === 'keyword' && (
          <button type="button" className={styles.clear} onClick={backToMap} aria-label="검색 지우기">
            <X size={16} aria-hidden="true" />
          </button>
        )}
        <button type="submit">검색</button>
      </form>

      <div className={styles.filters}>
        <div className={styles.regionPicker} role="group" aria-label="지역으로 찾기">
          <Select label="시·도" placeholder="시·도 선택" value={mode.kind === 'region' ? mode.region1 : ''}
            options={[
              ...(mode.kind === 'region' ? [{ value: allRegions, label: '지역 선택 해제' }] : []),
              ...regions.map((item) => ({ value: item.name, label: item.name, hint: item.places.toLocaleString() })),
            ]}
            onChange={(value) => chooseProvince(value === allRegions ? '' : value)} />
          <Select label="시·군·구" placeholder="시·군·구" disabled={!province || province.districts.length === 0}
            value={mode.kind === 'region' ? mode.region2 || allRegions : ''}
            options={[
              { value: allRegions, label: '전체', hint: province?.places.toLocaleString() },
              ...(province?.districts ?? []).map((item) => ({
                value: item.name, label: item.name, hint: item.places.toLocaleString(),
              })),
            ]}
            onChange={(value) => chooseDistrict(value === allRegions ? '' : value)} />
        </div>
        <div className={styles.nearby} role="group" aria-label="내 주변에서 찾기">
          <button type="button" className={styles.nearbyButton} aria-pressed={mode.kind === 'nearby'}
            disabled={locating} onClick={() => (mode.kind === 'nearby' ? backToMap() : findNearby())}>
            <Navigation size={15} aria-hidden="true" /> {locating ? '위치 찾는 중' : '내 주변'}
            {mode.kind === 'nearby' && <X size={14} aria-hidden="true" />}
          </button>
          {radiusOptions.map((option) => (
            <button key={option} type="button" className={styles.radius} disabled={locating}
              aria-pressed={mode.kind === 'nearby' && mode.radius === option}
              aria-label={`반경 ${formatDistance(option)}`} onClick={() => findNearby(option)}>
              {formatDistance(option)}
            </button>
          ))}
        </div>
      </div>
      {locationError && <p className={styles.locationError} role="alert">{locationError}</p>}

      <div className={styles.infoFilters} role="group" aria-label="운영 정보로 거르기">
        {infoFilterLabels.map(([key, text]) => (
          <button key={key} type="button" aria-pressed={filters[key]} onClick={() => toggleFilter(key)}>{text}</button>
        ))}
      </div>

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
            {headingOf(mode, mapAvailable)}
            <span>{results.length}{truncated && '+'}곳</span>
          </h2>
          <p role="status" className={styles.note}>
            {status === 'loading' && '불러오는 중이에요.'}
            {status === 'error' && '업체를 불러오지 못했어요. 잠시 후 다시 시도해 주세요.'}
            {status === 'idle' && truncated && truncatedMessage}
            {empty && (filtering ? '조건에 맞는 업체가 없어요. 운영 정보가 확인된 업체만 걸러져요.' : emptyMessage)}
            {!empty && status === 'idle' && filtering && ' 운영 정보가 확인된 업체만 보여요.'}
          </p>
          <ul className={styles.list}>
            {results.map((place) => (
              <PlaceCard key={place.id} place={place} selected={place.id === selectedId} onSelect={() => select(place)}
                actions={place.partner ? (
                  <button type="button" className={styles.reserve} onClick={() => {
                    setReserveNotice('')
                    setReserving(place)
                  }}>
                    <CalendarPlus size={16} aria-hidden="true" /> 예약 요청
                  </button>
                ) : undefined} />
            ))}
          </ul>
        </section>

        {mapAvailable && (
          <section className={styles.mapArea} aria-label="지도">
            {mapLoading ? <p className={styles.note}>지도를 불러오는 중이에요.</p> : (
              <Map className={styles.map} center={{ lat: initialView.lat, lng: initialView.lng }} level={initialView.level}
                onCreate={mapCreated} onIdle={handleIdle} onClick={() => setSelectedId(null)}>
                {mode.kind === 'nearby' && (
                  <>
                    <Circle center={{ lat: mode.lat, lng: mode.lng }} radius={mode.radius} strokeWeight={2}
                      strokeColor="#634a8e" strokeOpacity={0.7} fillColor="#634a8e" fillOpacity={0.08} />
                    <CustomOverlayMap position={{ lat: mode.lat, lng: mode.lng }} zIndex={2}>
                      <span className={styles.myLocation} aria-label="내 위치" />
                    </CustomOverlayMap>
                  </>
                )}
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
                      {selected.distanceMeters !== null && <span>내 위치에서 {formatDistance(selected.distanceMeters)}</span>}
                      {selected.info && <span>{selected.info.openNow ? '영업 중' : '영업 종료'} · {todayHours(selected.info)}</span>}
                      {selected.phone && <a href={`tel:${selected.phone}`}>{selected.phone}</a>}
                    </div>
                  </CustomOverlayMap>
                )}
              </Map>
            )}
            {mapMoved && (
              <button type="button" className={styles.searchHere} onClick={() => void run({ kind: 'map' })}>
                <RotateCw size={15} aria-hidden="true" /> 이 지역에서 다시 찾기
              </button>
            )}
            <button type="button" className={styles.locate} onClick={refreshLocation} disabled={locating}
              aria-label="내 위치에서 찾기">
              <LocateFixed size={18} aria-hidden="true" />
            </button>
          </section>
        )}
      </div>
      <Modal open={!!reserving} title="예약 요청" onClose={() => setReserving(null)}>
        {reserving && (
          <ReservationRequestForm place={reserving} onClose={() => setReserving(null)} onRequested={(reservation) => {
            setReserving(null)
            setReserveNotice(`${reservation.businessName}에 예약을 요청했어요. 병원이 확정하면 내 수첩의 '내 예약'에서 볼 수 있어요.`)
          }} />
        )}
      </Modal>
      {reserveNotice && <p className={styles.reserveNotice} role="status">{reserveNotice}</p>}
      <p className={styles.source}>병원 정보: 행정안전부 동물병원 조회서비스(공공데이터포털). 실제 운영 여부는 방문 전에 확인해 주세요.</p>
    </main>
  )
}
