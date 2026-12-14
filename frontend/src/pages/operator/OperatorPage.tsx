import { Link, useNavigate } from 'react-router'
import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { Building2, Check, ChevronRight, ClipboardList, LogOut } from 'lucide-react'
import { applicationStatusLabels, businessCategories, logout } from '../../api/businessApplications'
import styles from './OperatorPage.module.scss'
import { apiFetch } from '../../api/http'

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
}

const endpoint = '/api/operator/business-applications'
const categoryLabels = new Map<string, string>(businessCategories)

function categoryNames(categories: string[]) {
  return categories.map((category) => categoryLabels.get(category) ?? category).join(' · ')
}

function StatusBadge({ status }: { status: string }) {
  return <span className={styles.badge} data-status={status}>{applicationStatusLabels[status] ?? status}</span>
}

function ApplicationReview({ detail, onDecide, busy }: {
  detail: ApplicationDetail
  onDecide: (status: 'approved' | 'rejected', reason?: string) => void
  busy: boolean
}) {
  const [showRejection, setShowRejection] = useState(false)
  const [reason, setReason] = useState('')

  function submitRejection(event: FormEvent<HTMLFormElement>) {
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
      </dl>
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
                <button type="button" onClick={() => setShowRejection(false)} disabled={busy}>취소</button>
                <button className={styles.reject} type="submit" disabled={busy || !reason.trim()}>반려 확정</button>
              </div>
            </form>
          ) : (
            <div className={styles.buttons}>
              <button className={styles.reject} type="button" onClick={() => setShowRejection(true)} disabled={busy}>반려</button>
              <button className={styles.approve} type="button" onClick={() => onDecide('approved')} disabled={busy}>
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
  const [loggingOut, setLoggingOut] = useState(false)
  const [notice, setNotice] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    async function load() {
      try {
        const result = await apiFetch(endpoint, { signal: controller.signal, cache: 'no-store' })
        if (result.status === 401) {
          navigate('/?next=operator', { replace: true })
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
      const result = await apiFetch(`${endpoint}/${selected}/decision`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ status, reason }),
      })
      if (result.status === 409) {
        setNotice('이미 처리된 신청이에요. 최신 결과를 불러왔어요.')
      } else if (result.ok) {
        setNotice(status === 'approved' ? '업체 등록을 승인했어요.' : '업체 등록을 반려했어요.')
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

  async function signOut() {
    setLoggingOut(true)
    try {
      await logout()
      navigate('/?next=operator', { replace: true })
    } catch {
      setNotice('로그아웃할 수 없어요. 다시 시도해 주세요.')
      setLoggingOut(false)
    }
  }

  return (
    <main className={styles.console}>
      <aside className={styles.sidebar}>
        <div className={styles.brand}><Building2 size={20} aria-hidden="true" /> 운영자 콘솔</div>
        <nav aria-label="운영 메뉴">
          <Link to="/operator" aria-current="page"><ClipboardList size={18} aria-hidden="true" /> 업체 등록 심사</Link>
        </nav>
        <button type="button" onClick={signOut} disabled={loggingOut}><LogOut size={17} aria-hidden="true" /> 로그아웃</button>
      </aside>
      <div className={styles.content}>
        <h1>업체 등록 심사</h1>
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
      </div>
    </main>
  )
}
