import { useNavigate } from 'react-router'
import { useEffect, useState } from 'react'
import { applicationStatusLabels, getBusinessApplications, logout as endSession } from '../../api/businessApplications'
import type { BusinessApplication } from '../../api/businessApplications'
import { businessHome } from '../../api/session'
import AccountLayout from './AccountLayout'
import styles from './LoginPage.module.scss'
import { apiFetch } from '../../api/http'

export default function BusinessApplicationsPage() {
  const navigate = useNavigate()
  const [applications, setApplications] = useState<BusinessApplication[] | null>(null)
  const [loadError, setLoadError] = useState(false)
  const [loggingOut, setLoggingOut] = useState(false)
  const [logoutError, setLogoutError] = useState(false)
  const [confirming, setConfirming] = useState('')
  const [canceling, setCanceling] = useState(false)
  const [notice, setNotice] = useState('')
  const [refresh, setRefresh] = useState(0)

  useEffect(() => {
    const controller = new AbortController()

    async function loadApplications() {
      try {
        const items = await getBusinessApplications(controller.signal)
        if (controller.signal.aborted) return
        if (!items) {
          navigate('/', { replace: true })
          return
        }
        const destination = businessHome(items.length > 0, items.some(({ status }) => status === 'approved'))
        if (destination !== '/account/business-applications') {
          navigate(destination, { replace: true })
          return
        }
        setApplications(items)
      } catch {
        if (!controller.signal.aborted) setLoadError(true)
      }
    }

    void loadApplications()
    return () => controller.abort()
  }, [refresh, navigate])

  async function cancelApplication(businessNumber: string) {
    if (canceling) return
    setCanceling(true)
    setNotice('')
    try {
      const response = await apiFetch(`/api/me/business-applications/${businessNumber}/cancel`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: '{}',
      })
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (response.status === 409) {
        setNotice('이미 심사가 처리되어 취소할 수 없어요.')
        setRefresh((previous) => previous + 1)
      } else if (response.ok) {
        setApplications((items) => items?.map((item) => item.businessNumber === businessNumber
          ? { ...item, status: 'canceled' }
          : item) ?? null)
        setNotice('업체 등록 신청을 취소했어요.')
      } else {
        throw new Error('신청을 취소할 수 없어요.')
      }
      setConfirming('')
    } catch {
      setNotice('신청을 취소할 수 없어요. 다시 시도해 주세요.')
    } finally {
      setCanceling(false)
    }
  }

  async function logout() {
    setLoggingOut(true)
    setLogoutError(false)
    try {
      await endSession()
      navigate('/', { replace: true })
    } catch {
      setLogoutError(true)
      setLoggingOut(false)
    }
  }

  return (
    <AccountLayout title="내 업체 신청 상태">
      {loadError ? (
        <p role="alert">신청 내역을 불러올 수 없어요. 잠시 후 새로고침해 주세요.</p>
      ) : applications === null ? (
        <p role="status">신청 내역을 불러오는 중이에요.</p>
      ) : (
        <ul className={styles.applicationList}>
          {applications.map(({ businessNumber, name, status, rejectionReason }) => (
            <li key={businessNumber}>
              <strong>{name}</strong>
              <span className={styles.applicationStatus} data-status={status}>
                {applicationStatusLabels[status] ?? '상태를 확인할 수 없어요'}
              </span>
              {rejectionReason && <p className={styles.rejectionReason}>반려 사유 · {rejectionReason}</p>}
              {status === 'pending_review' && (
                <div className={styles.applicationActions}>
                  {confirming === businessNumber ? (
                    <>
                      <p>업체 등록 신청을 취소할까요?</p>
                      <button type="button" disabled={canceling} onClick={() => setConfirming('')}>돌아가기</button>
                      <button type="button" disabled={canceling} onClick={() => void cancelApplication(businessNumber)}>
                        {canceling ? '처리 중' : '신청 취소 확정'}
                      </button>
                    </>
                  ) : (
                    <button type="button" disabled={canceling} onClick={() => {
                      setNotice('')
                      setConfirming(businessNumber)
                    }}>신청 취소</button>
                  )}
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
      {notice && <p role="status">{notice}</p>}
      <div className={styles.form}>
        <button className={styles.submit} type="button" onClick={logout} disabled={loggingOut}>
          {loggingOut ? '로그아웃 중' : '로그아웃'}
        </button>
      </div>
      {logoutError && <p role="alert">로그아웃할 수 없어요. 다시 시도해 주세요.</p>}
    </AccountLayout>
  )
}
