import { useNavigate } from 'react-router'
import { useEffect, useState } from 'react'
import type { SubmitEvent } from 'react'
import { Check, ChevronRight } from 'lucide-react'
import { applicationStatusLabels, businessCategories } from '../../api/businessApplications'
import OperatorLayout from './OperatorLayout'
import styles from './OperatorPage.module.scss'
import { apiError, apiFetch } from '../../api/http'
import { geocodeAddress } from '../../lib/kakaoMap'

type Application = {
  businessNumber: string
  name: string
  categories: string[]
  status: string
}

type ApplicationDetail = Application & {
  representativeName: string
  openingDate: string
  contactPhone: string
  address: string
  applicantEmail: string
  rejectionReason: string | null
  /** 동물병원이 가입할 때 고른 공공데이터 병원. 목록에 없다고 했거나 병원이 아니면 null */
  place: {
    id: string
    name: string
    roadAddress: string | null
    lotAddress: string | null
    phone: string | null
    operating: boolean
  } | null
  /** 이름·주소·전화번호가 맞아 보이는지(참고용). phone은 공공데이터에 번호가 없으면 null */
  placeMatch: { name: boolean; address: boolean; phone: boolean | null } | null
  /** 그 병원이 이미 다른 업체와 연결돼 있으면 승인할 수 없다 */
  placeTakenByOther: boolean
  /** 가입 때 올린 사업자등록증 */
  document: { fileName: string; contentType: string; sizeBytes: number } | null
}

const endpoint = '/api/operator/business-applications'
const categoryLabels = new Map<string, string>(businessCategories)

function categoryNames(categories: string[]) {
  return categories.map((category) => categoryLabels.get(category) ?? category).join(' · ')
}

function StatusBadge({ status }: { status: string }) {
  return <span className={styles.badge} data-status={status}>{applicationStatusLabels[status] ?? status}</span>
}

function MatchMark({ value }: { value: boolean | null }) {
  if (value === null) return <span className={styles.matchUnknown}>비교 불가</span>
  return value
    ? <span className={styles.matchYes}><Check size={14} aria-hidden="true" /> 일치</span>
    : <span className={styles.matchNo}>다름</span>
}

/** 사업자 정보와 가입 때 고른 공공데이터 병원을 나란히 비교한다. */
function PlaceComparison({ detail }: { detail: ApplicationDetail }) {
  if (!detail.categories.includes('hospital')) return null
  const place = detail.place
  if (!place) {
    return (
      <section className={styles.placeCompare} aria-label="고른 병원">
        <h3>공공데이터 병원</h3>
        <p className={styles.placeNote}>
          신청자가 &lsquo;목록에 우리 병원이 없어요&rsquo;를 골랐어요. 올린 사업자등록증과 가입 정보를 비교해 확인해 주세요.
          승인하면 이 주소로 업체 찾기에 펫생 등록 병원을 올려요.
        </p>
      </section>
    )
  }
  const match = detail.placeMatch
  return (
    <section className={styles.placeCompare} aria-label="고른 병원과 비교">
      <h3>가입 정보 ↔ 고른 공공데이터 병원</h3>
      {detail.placeTakenByOther && (
        <p className={styles.placeWarning} role="alert">이 병원은 이미 다른 업체와 연결돼 있어서 승인할 수 없어요. 반려해 주세요.</p>
      )}
      {!place.operating && <p className={styles.placeWarning}>공공데이터에서 이 병원은 지금 영업 중이 아니에요.</p>}
      <table>
        <thead>
          <tr><th scope="col"></th><th scope="col">가입 정보</th><th scope="col">공공데이터</th><th scope="col">비교</th></tr>
        </thead>
        <tbody>
          <tr>
            <th scope="row">이름</th><td>{detail.name}</td><td>{place.name}</td>
            <td><MatchMark value={match?.name ?? null} /></td>
          </tr>
          <tr>
            <th scope="row">주소</th><td>{detail.address}</td>
            <td>{place.roadAddress ?? '—'}{place.lotAddress && <small>{place.lotAddress}</small>}</td>
            <td><MatchMark value={match?.address ?? null} /></td>
          </tr>
          <tr>
            <th scope="row">전화</th><td>{detail.contactPhone}</td><td>{place.phone ?? '—'}</td>
            <td><MatchMark value={match?.phone ?? null} /></td>
          </tr>
        </tbody>
      </table>
      <p className={styles.placeNote}>비교 표시는 참고용이에요. 이름이 조금 달라도 주소와 전화번호가 맞으면 같은 병원일 수 있어요.
        승인하면 업체 찾기의 이 병원이 펫생 등록 업체로 표시돼요.</p>
    </section>
  )
}

function ApplicationReview({ detail, onDecide, busy }: {
  detail: ApplicationDetail
  onDecide: (status: 'approved' | 'rejected', reason?: string) => void
  busy: boolean
}) {
  const [showRejection, setShowRejection] = useState(false)
  const [reason, setReason] = useState('')

  function submitRejection(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (reason.trim()) onDecide('rejected', reason.trim())
  }

  return (
    <>
      <header className={styles.detailHeading}>
        <div>
          <h2>{detail.name}</h2>
          <p>{categoryNames(detail.categories)}</p>
        </div>
        <StatusBadge status={detail.status} />
      </header>
      <dl className={styles.facts}>
        <div><dt>사업자등록번호</dt><dd>{detail.businessNumber.replace(/^(\d{3})(\d{2})(\d{5})$/, '$1-$2-$3')}</dd></div>
        <div><dt>대표자명</dt><dd>{detail.representativeName}</dd></div>
        <div><dt>개업일</dt><dd>{detail.openingDate}</dd></div>
        <div><dt>업체 전화번호</dt><dd>{detail.contactPhone}</dd></div>
        <div><dt>사업장 주소</dt><dd>{detail.address}</dd></div>
        <div><dt>신청자 이메일</dt><dd>{detail.applicantEmail}</dd></div>
        {detail.document && (
          <div>
            <dt>사업자등록증</dt>
            <dd>
              <a className={styles.documentLink} href={`${endpoint}/${detail.businessNumber}/document`}
                target="_blank" rel="noreferrer">
                {detail.document.contentType === 'application/pdf' ? 'PDF' : '이미지'} 열어 보기
              </a>
              <small className={styles.documentMeta}>
                {detail.document.fileName} · {Math.max(1, Math.round(detail.document.sizeBytes / 1024))}KB
              </small>
            </dd>
          </div>
        )}
      </dl>
      <PlaceComparison detail={detail} />
      {detail.rejectionReason && (
        <div className={styles.reason}><strong>반려 사유</strong><p>{detail.rejectionReason}</p></div>
      )}
      {detail.status === 'pending_review' && (
        <div className={styles.reviewActions}>
          {showRejection ? (
            <form onSubmit={submitRejection} className={styles.rejectionForm}>
              <label htmlFor="rejection-reason">반려 사유</label>
              <textarea id="rejection-reason" rows={4} maxLength={500} required
                value={reason} onChange={(event) => setReason(event.target.value)} />
              <small>이 내용은 신청자의 신청 내역에 표시돼요.</small>
              <div className={styles.buttons}>
                <button type="button" className="cancel-button" onClick={() => setShowRejection(false)} disabled={busy}>취소</button>
                <button className={styles.reject} type="submit" disabled={busy || !reason.trim()}>반려 확정</button>
              </div>
            </form>
          ) : (
            <div className={styles.buttons}>
              <button className={styles.reject} type="button" onClick={() => setShowRejection(true)} disabled={busy}>반려</button>
              <button className={styles.approve} type="button" onClick={() => onDecide('approved')}
                disabled={busy || detail.placeTakenByOther}>
                <Check size={16} aria-hidden="true" /> 승인
              </button>
            </div>
          )}
        </div>
      )}
    </>
  )
}

export default function OperatorPage() {
  const navigate = useNavigate()
  const [applications, setApplications] = useState<Application[]>([])
  const [selected, setSelected] = useState('')
  const [detail, setDetail] = useState<ApplicationDetail | null>(null)
  const [listState, setListState] = useState<'loading' | 'ready' | 'denied' | 'error'>('loading')
  const [detailError, setDetailError] = useState(false)
  const [refresh, setRefresh] = useState(0)
  const [saving, setSaving] = useState(false)
  const [notice, setNotice] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    async function load() {
      try {
        const result = await apiFetch(endpoint, { signal: controller.signal, cache: 'no-store' })
        if (result.status === 401) {
          navigate('/operator/login', { replace: true })
          return
        }
        if (result.status === 403) {
          setListState('denied')
          return
        }
        if (!result.ok) throw new Error()
        const items: Application[] = await result.json()
        setApplications(items)
        setSelected((previous) => items.some((item) => item.businessNumber === previous)
          ? previous
          : items[0]?.businessNumber ?? '')
        setListState('ready')
      } catch {
        if (!controller.signal.aborted) setListState('error')
      }
    }
    void load()
    return () => controller.abort()
  }, [refresh, navigate])

  useEffect(() => {
    if (!selected) return
    const controller = new AbortController()
    async function load() {
      try {
        const result = await apiFetch(`${endpoint}/${selected}`, { signal: controller.signal, cache: 'no-store' })
        if (!result.ok) throw new Error()
        setDetail(await result.json())
      } catch {
        if (!controller.signal.aborted) setDetailError(true)
      }
    }
    void load()
    return () => controller.abort()
  }, [selected, refresh])

  async function decide(status: 'approved' | 'rejected', reason?: string) {
    if (saving) return
    setSaving(true)
    setNotice('')
    try {
      // 목록에 없는 동물병원은 승인하면 펫생이 병원을 직접 올린다. 지도에 나오도록 주소로 좌표를 찾아 같이 보낸다.
      const unlistedHospital = status === 'approved' && detail?.categories.includes('hospital') && !detail.place
      const point = unlistedHospital && detail ? await geocodeAddress(detail.address) : null
      const result = await apiFetch(`${endpoint}/${selected}/decision`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ status, reason, latitude: point?.latitude ?? null, longitude: point?.longitude ?? null }),
      })
      if (result.status === 403) {
        setNotice((await apiError(result, '이 업체를 처리할 권한이 없어요.')).message)
        return
      }
      if (result.status === 409) {
        setNotice('이미 처리된 신청이에요. 최신 결과를 불러왔어요.')
      } else if (result.ok) {
        setNotice(status === 'rejected' ? '업체 등록을 반려했어요.'
          : !unlistedHospital ? '업체 등록을 승인했어요.'
            : point ? '업체 등록을 승인했어요. 목록에 없던 병원이라 업체 찾기에 펫생 등록 병원으로 올렸어요.'
              : '업체 등록을 승인했어요. 주소로 지도 위치를 찾지 못해 업체 찾기의 지역·검색에만 나와요.')
      } else {
        throw new Error()
      }
      setDetail(null)
      setDetailError(false)
      setRefresh((previous) => previous + 1)
    } catch {
      setNotice('처리 결과를 저장하지 못했어요. 다시 시도해 주세요.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <OperatorLayout title="업체 등록 심사" requires="business_review">
        {notice && <p className={styles.notice} role="status">{notice}</p>}
        {listState === 'denied' && <p role="alert">이 계정에는 운영자 권한이 없어요.</p>}
        {listState === 'loading' && <p role="status">신청 목록을 불러오는 중이에요.</p>}
        {listState === 'error' && <p role="alert">신청 목록을 불러오지 못했어요. 새로고침해 주세요.</p>}
        {listState === 'ready' && (
          <div className={styles.workspace}>
            <section className={styles.panel} aria-labelledby="applications-title">
              <h2 id="applications-title">신청 목록</h2>
              {applications.length ? (
                <ul className={styles.applications}>
                  {applications.map((item) => (
                    <li key={item.businessNumber}>
                      <button type="button" aria-current={selected === item.businessNumber ? 'true' : undefined}
                        disabled={saving} onClick={() => {
                          if (selected === item.businessNumber) return
                          setSelected(item.businessNumber)
                          setDetail(null)
                          setDetailError(false)
                          setNotice('')
                        }}>
                        <span><strong>{item.name}</strong><small>{categoryNames(item.categories)}</small></span>
                        <StatusBadge status={item.status} />
                        <ChevronRight size={16} aria-hidden="true" />
                      </button>
                    </li>
                  ))}
                </ul>
              ) : <p className={styles.empty}>등록 신청이 없어요.</p>}
            </section>
            <section className={styles.panel} aria-label="업체 신청 상세">
              {detail?.businessNumber === selected ? (
                <ApplicationReview key={selected} detail={detail} onDecide={decide} busy={saving} />
              ) : <p className={styles.empty} role="status">{detailError ? '상세 정보를 불러오지 못했어요.'
                : selected ? '상세 정보를 불러오는 중이에요.' : '신청을 선택하면 상세 정보가 표시돼요.'}</p>}
            </section>
          </div>
        )}
    </OperatorLayout>
  )
}
