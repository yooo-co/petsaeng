import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { Search } from 'lucide-react'
import { type Place, searchPlaces } from '../../api/places'
import styles from './LoginPage.module.scss'

/** "목록에 없어요"를 골랐을 때 placeChoice 값 */
export const notListed = 'not-listed'

/**
 * 업체 가입에서 동물병원이 공공데이터(행정안전부 인허가) 목록 중 자기 병원을 고른다.
 * 고른 값은 폼의 placeChoice(병원 id 또는 not-listed)로 제출되고, 운영자가 가입 심사에서 사업자 정보와 비교한다.
 * 검색창에서 Enter를 누르면 가입 폼이 제출되지 않고 검색만 한다.
 */
export default function HospitalPicker() {
  const [keyword, setKeyword] = useState('')
  const [results, setResults] = useState<Place[] | null>(null)
  const [status, setStatus] = useState<'idle' | 'loading' | 'error'>('idle')
  const [chosen, setChosen] = useState('')
  const request = useRef<AbortController | null>(null)

  useEffect(() => () => request.current?.abort(), [])

  async function search() {
    const value = keyword.trim()
    if (!value) return
    request.current?.abort()
    const controller = new AbortController()
    request.current = controller
    setStatus('loading')
    try {
      const found = await searchPlaces('hospital', { keyword: value }, controller.signal)
      setResults(found.places)
      setStatus('idle')
    } catch {
      if (!controller.signal.aborted) setStatus('error')
    }
  }

  function searchOnEnter(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key !== 'Enter' || event.nativeEvent.isComposing) return
    event.preventDefault()
    void search()
  }

  return (
    <fieldset className={styles.hospitalPicker}>
      <legend>내 병원 찾기</legend>
      <p className={styles.verificationHint}>
        행정안전부 동물병원 인허가 목록에서 우리 병원을 골라 주세요. 가입 심사 때 운영자가 사업자 정보와 비교해 확인하고,
        승인되면 업체 찾기에 &lsquo;펫생 인증&rsquo;으로 표시돼요.
      </p>
      <div className={styles.hospitalSearch}>
        <input type="search" value={keyword} maxLength={50} placeholder="병원 이름이나 주소" aria-label="병원 이름이나 주소"
          onChange={(event) => setKeyword(event.target.value)} onKeyDown={searchOnEnter} />
        <button type="button" onClick={() => void search()} disabled={status === 'loading'}>
          <Search size={16} aria-hidden="true" /> {status === 'loading' ? '찾는 중' : '찾기'}
        </button>
      </div>
      <p role="status" className={styles.verificationHint}>
        {status === 'error' && '병원을 찾지 못했어요. 잠시 후 다시 시도해 주세요.'}
        {status === 'idle' && results?.length === 0 && '찾는 병원이 없어요. 이름을 줄이거나 주소로 찾아보세요.'}
        {status === 'idle' && results && results.length >= 200 && '결과가 많아요. 이름과 동네를 함께 넣어 보세요.'}
      </p>
      {results && results.length > 0 && (
        <ul className={styles.hospitalResults}>
          {results.map((place) => (
            <li key={place.id}>
              <label data-disabled={place.partner || undefined}>
                <input type="radio" name="placeChoice" value={place.id} checked={chosen === place.id}
                  disabled={place.partner} onChange={() => setChosen(place.id)} />
                <span>
                  <strong>{place.name}</strong>
                  <small>{place.roadAddress ?? place.lotAddress ?? '주소 정보 없음'}{place.phone && ` · ${place.phone}`}</small>
                  {place.partner && <small>이미 펫생에 등록된 병원이에요</small>}
                </span>
              </label>
            </li>
          ))}
        </ul>
      )}
      <label className={styles.notListed}>
        <input type="radio" name="placeChoice" value={notListed} checked={chosen === notListed}
          onChange={() => setChosen(notListed)} />
        목록에 우리 병원이 없어요 (막 개업했거나 인허가 정보가 아직 안 올라온 경우)
      </label>
    </fieldset>
  )
}
