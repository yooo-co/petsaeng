import { useNavigate } from 'react-router'
import { useEffect, useState } from 'react'
import { Store } from 'lucide-react'
import { getBusinessApplications, logout } from '../../api/businessApplications'
import type { BusinessApplication } from '../../api/businessApplications'
import { businessHome } from '../../api/session'
import styles from './GuardianHomePage.module.scss'

export default function BusinessHomePage() {
  const navigate = useNavigate()
  const [businesses, setBusinesses] = useState<BusinessApplication[] | null>(null)
  const [error, setError] = useState('')
  const [loggingOut, setLoggingOut] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    async function load() {
      try {
        const items = await getBusinessApplications(controller.signal)
        if (controller.signal.aborted) return
        if (!items) {
          navigate('/', { replace: true })
          return
        }
        const approved = items.filter(({ status }) => status === 'approved')
        if (approved.length === 0) {
          navigate(businessHome(items.length > 0, false), { replace: true })
          return
        }
        setBusinesses(approved)
      } catch {
        if (!controller.signal.aborted) setError('업체 정보를 불러올 수 없어요. 새로고침해 주세요.')
      }
    }
    void load()
    return () => controller.abort()
  }, [navigate])

  async function signOut() {
    setLoggingOut(true)
    setError('')
    try {
      await logout()
      navigate('/', { replace: true })
    } catch {
      setError('로그아웃할 수 없어요. 다시 시도해 주세요.')
      setLoggingOut(false)
    }
  }

  return (
    <main className={styles.page}>
      <header className={styles.header}>
        <span><Store size={22} aria-hidden="true" /> Pet Lifecycle</span>
        {businesses && (
          <button type="button" onClick={signOut} disabled={loggingOut}>
            {loggingOut ? '로그아웃 중' : '로그아웃'}
          </button>
        )}
      </header>
      {error && <p role="alert" className={styles.error}>{error}</p>}
      {businesses ? (
        <section className={styles.welcome}>
          <Store size={32} aria-hidden="true" />
          <h1>업체 홈</h1>
          {businesses.map(({ businessNumber, name }) => <p key={businessNumber}>{name}</p>)}
        </section>
      ) : !error && <p role="status">업체 정보를 불러오는 중이에요.</p>}
    </main>
  )
}
