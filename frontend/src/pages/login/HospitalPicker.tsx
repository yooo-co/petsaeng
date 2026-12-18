import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { Check, FileText, Search } from 'lucide-react'
import { type Place, searchPlaces } from '../../api/places'
import RequiredMark from './RequiredMark'
import styles from './LoginPage.module.scss'

/** "목록에 없어요"를 골랐을 때 placeChoice 값 */
export const notListed = 'not-listed'

/** 고른 결과. 병원을 골랐으면 place, 목록에 없다고 했으면 'not-listed' */
export type HospitalChoice = Place | typeof notListed | null

/**
 * 업체 가입에서 동물병원이 공공데이터(행정안전부 인허가) 목록 중 자기 병원을 고른다.
 * 하나를 누르면 목록이 접히고 고른 병원만 남는다. 목록에 없으면 체크박스로 알린다. 고른 값은 폼의 placeChoice(병원 id 또는 not-listed)로 제출되고,
 * 운영자가 가입 심사에서 사업자 정보와 비교한다. 검색창에서 Enter를 누르면 가입 폼이 제출되지 않고 검색만 한다.
 */
/** 목록에 없는 병원이 올리는 사업자등록증. 폼의 businessRegistration 파일로 제출된다. */
function BusinessRegistrationUpload() {
  const [error, setError] = useState('')
  const [picked, setPicked] = useState('')

  return (
    <div className={styles.documentUpload}>
      <label htmlFor="business-registration">사업자등록증<RequiredMark /></label>
      <input id="business-registration" name="businessRegistration" type="file" required
        accept=".jpg,.jpeg,.png,.pdf,image/jpeg,image/png,application/pdf" aria-describedby="business-registration-hint"
        onChange={(event) => {
          const file = event.target.files?.[0]
          if (file && file.size > maxDocumentBytes) {
            event.target.value = ''
            setPicked('')
            setError('5MB 이하 파일만 올릴 수 있어요. 사진 크기를 줄이거나 PDF로 올려 주세요.')
            return
          }
          setError('')
          setPicked(file ? `${file.name} (${Math.max(1, Math.round(file.size / 1024))}KB)` : '')
        }} />
      <small id="business-registration-hint" role={error ? 'alert' : undefined}>
        {error || (picked ? `올릴 파일: ${picked}` : 'jpg·png·pdf, 5MB 이하. 운영자만 가입 심사에 써요.')}
      </small>
    </div>
  )
}

const maxDocumentBytes = 5 * 1024 * 1024

export default function HospitalPicker({ choice, onChoose }: {
  choice: HospitalChoice
  onChoose: (choice: HospitalChoice) => void
}) {
  const [keyword, setKeyword] = useState('')
  const [results, setResults] = useState<Place[] | null>(null)
  const [status, setStatus] = useState<'idle' | 'loading' | 'error'>('idle')
  const request = useRef<AbortController | null>(null)
  const input = useRef<HTMLInputElement>(null)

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

  function searchAgain() {
    onChoose(null)
    requestAnimationFrame(() => input.current?.focus())
  }

  const hidden = <input type="hidden" name="placeChoice"
    value={choice === notListed ? notListed : choice ? choice.id : ''} />

  if (choice && choice !== notListed) {
    return (
      <section className={styles.hospitalPicked} aria-label="고른 병원">
        {hidden}
        <div className={styles.hospitalChosen}>
          <Check size={18} aria-hidden="true" />
          <span>
            <strong>{choice.name}</strong>
            <small>{choice.roadAddress ?? choice.lotAddress ?? '주소 정보 없음'}{choice.phone && ` · ${choice.phone}`}</small>
            <small className={styles.prefillNote}>아래 업체 정보에 이 병원의 이름·주소·전화번호를 채웠어요. 다르면 고쳐 주세요.</small>
          </span>
          <button type="button" onClick={searchAgain}>다시 찾기</button>
        </div>
      </section>
    )
  }

  if (choice === notListed) {
    return (
      <section className={styles.hospitalPicked} aria-label="목록에 없는 병원">
        {hidden}
        <div className={`${styles.hospitalChosen} ${styles.hospitalUnlisted}`}>
          <FileText size={18} aria-hidden="true" />
          <span>
            <strong>목록에 없는 병원으로 신청해요</strong>
            <small>막 개업했거나 인허가 정보가 아직 안 올라온 경우예요.</small>
            <small className={styles.prefillNote}>업체 정보를 직접 입력하고, 확인을 위해 사업자등록증을 올려 주세요.</small>
          </span>
          <button type="button" onClick={searchAgain}>목록에서 찾기</button>
          <BusinessRegistrationUpload />
        </div>
      </section>
    )
  }

  return (
    <fieldset className={styles.hospitalPicker}>
      <legend>내 병원 찾기<RequiredMark /></legend>
      {hidden}
      <p className={styles.verificationHint}>
        행정안전부 동물병원 인허가 목록에서 우리 병원을 골라 주세요. 업체 정보가 자동으로 채워지고,
        가입 심사 때 운영자가 사업자 정보와 비교해 확인해요.
      </p>
      <div className={styles.hospitalSearch}>
        <input ref={input} type="search" value={keyword} maxLength={50} placeholder="병원 이름이나 주소"
          aria-label="병원 이름이나 주소" onChange={(event) => setKeyword(event.target.value)} onKeyDown={searchOnEnter} />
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
        <ul className={styles.hospitalResults} aria-label="찾은 병원">
          {results.map((place) => (
            <li key={place.id}>
              <button type="button" disabled={place.partner} onClick={() => onChoose(place)}>
                <strong>{place.name}</strong>
                <small>{place.roadAddress ?? place.lotAddress ?? '주소 정보 없음'}{place.phone && ` · ${place.phone}`}</small>
                {place.partner && <small>이미 펫생에 등록된 병원이에요</small>}
              </button>
            </li>
          ))}
        </ul>
      )}
      <label className={styles.notListed}>
        <input type="checkbox" checked={false} onChange={() => onChoose(notListed)} />
        <span>목록에 우리 병원이 없어요 (막 개업했거나 인허가 정보가 아직 안 올라온 경우)</span>
      </label>
    </fieldset>
  )
}
