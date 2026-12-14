import { useEffect, useState } from 'react'
import { checkHealth } from '../../api/health'
import styles from './StatusPage.module.scss'

export default function StatusPage() {
  const [message, setMessage] = useState('API 연결 확인 중')

  useEffect(() => {
    const controller = new AbortController()

    async function loadStatus() {
      try {
        const isHealthy = await checkHealth(controller.signal)
        setMessage(isHealthy ? 'API 연결 정상' : 'API 상태 확인 필요')
      } catch {
        if (!controller.signal.aborted) {
          setMessage('API 연결 실패')
        }
      }
    }

    void loadStatus()
    return () => controller.abort()
  }, [])

  return (
    <main className={styles.page}>
      <div className={styles.card}>
        <span className={styles.icon} aria-hidden="true">🐾</span>
        <h1>Pet Lifecycle Platform</h1>
        <p className={styles.status} role="status">{message}</p>
      </div>
    </main>
  )
}
