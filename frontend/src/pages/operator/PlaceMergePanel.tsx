import { useState, type SubmitEvent } from 'react'
import { GitMerge, Search } from 'lucide-react'
import { type OperatorPlaceDetail, type OperatorPlacePage, mergePlace, searchOperatorPlaces } from '../../api/operatorPlaces'
import styles from './OperatorPlaces.module.scss'

/**
 * 펫생이 직접 등록한 병원(공공데이터 목록에 없어 사업자등록증으로 가입한 병원)을,
 * 나중에 공공데이터에 올라온 같은 병원으로 합친다. 연결된 업체와 운영 정보가 옮겨 간다.
 */
export default function PlaceMergePanel({ place, onMerged }: {
  place: OperatorPlaceDetail
  onMerged: (merged: OperatorPlaceDetail) => void
}) {
  const [keyword, setKeyword] = useState(place.name)
  const [found, setFound] = useState<OperatorPlacePage['places'] | null>(null)
  const [state, setState] = useState<'idle' | 'loading' | 'merging' | 'error'>('idle')
  const [confirming, setConfirming] = useState('')
  const [error, setError] = useState('')

  async function search(event: SubmitEvent) {
    event.preventDefault()
    const q = keyword.trim()
    if (!q) return
    setState('loading')
    setConfirming('')
    setError('')
    try {
      const page = await searchOperatorPlaces({
        q, region1: '', region2: '', initial: '', info: 'all', includeClosed: false, sort: 'name',
        petsaengOnly: false, page: 0,
      }, new AbortController().signal)
      setFound(page.places.filter((item) => !item.petsaeng && item.id !== place.id))
      setState('idle')
    } catch {
      setState('error')
    }
  }

  async function merge(into: string) {
    setState('merging')
    setError('')
    try {
      onMerged(await mergePlace(place.id, into))
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '합치지 못했어요.')
      setState('idle')
    }
  }

  return (
    <section className={styles.merge} aria-labelledby="merge-title">
      <h3 id="merge-title"><GitMerge size={16} aria-hidden="true" /> 공공데이터 병원과 합치기</h3>
      <p>
        이 병원은 공공데이터 목록에 없어 펫생이 직접 등록했어요. 공공데이터에 같은 병원이 올라왔으면 합쳐 주세요.
        연결된 업체와 더 최근의 운영 정보가 그 병원으로 옮겨 가고, 이 병원은 지워져요.
      </p>
      <form className={styles.search} role="search" onSubmit={(event) => void search(event)}>
        <Search size={16} aria-hidden="true" />
        <input type="search" value={keyword} maxLength={50} aria-label="합칠 병원 이름이나 주소"
          onChange={(event) => setKeyword(event.target.value)} />
        <button type="submit" disabled={state === 'loading' || state === 'merging'}>찾기</button>
      </form>
      {state === 'error' && <p role="alert">병원을 찾지 못했어요. 다시 시도해 주세요.</p>}
      {error && <p className={styles.error} role="alert">{error}</p>}
      {found && (found.length === 0 ? <p role="status">공공데이터에서 같은 이름의 병원을 찾지 못했어요.</p> : (
        <ul className={styles.mergeCandidates}>
          {found.map((candidate) => (
            <li key={candidate.id}>
              <span><strong>{candidate.name}</strong><small>{candidate.address ?? candidate.region ?? '주소 없음'}</small></span>
              {confirming === candidate.id ? (
                <span className={styles.confirm}>
                  합칠까요?
                  <button type="button" onClick={() => setConfirming('')} disabled={state === 'merging'}>아니요</button>
                  <button type="button" className={styles.mergeButton} onClick={() => void merge(candidate.id)}
                    disabled={state === 'merging'}>{state === 'merging' ? '합치는 중' : '합치기'}</button>
                </span>
              ) : (
                <button type="button" onClick={() => setConfirming(candidate.id)} disabled={state === 'merging'}>
                  이 병원과 합치기
                </button>
              )}
            </li>
          ))}
        </ul>
      ))}
    </section>
  )
}
