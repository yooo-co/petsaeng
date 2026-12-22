import { useEffect, useState } from 'react'
import styles from './ServerWakeNotice.module.scss'

/** 이만큼 기다려도 답이 없으면 서버가 깨어나는 중으로 보고 안내를 띄운다. */
const noticeDelay = 2_500
const retryDelay = 5_000
/** 이보다 오래 걸리면 문구를 바꾼다. */
const slowDelay = 120_000

async function isServerReady(signal: AbortSignal) {
  try {
    const response = await fetch('/api/health', { cache: 'no-store', signal })
    // 서버가 켜지는 동안 호스팅이 대신 주는 HTML 화면을 정상 응답으로 보지 않는다.
    return response.ok && (await response.json())?.status === 'ok'
  } catch {
    return false
  }
}

/**
 * 무료 서버는 한동안 접속이 없으면 잠든다. 화면이 열리자마자 서버를 불러 깨우고,
 * 오래 걸리면 고장이 아니라 준비 중이라는 것을 알린다.
 */
export default function ServerWakeNotice() {
  const [notice, setNotice] = useState<'hidden' | 'waking' | 'slow'>('hidden')

  useEffect(() => {
    const abort = new AbortController()
    let retry: number | undefined
    const showWaking = window.setTimeout(() => setNotice('waking'), noticeDelay)
    const showSlow = window.setTimeout(() => setNotice('slow'), slowDelay)
    const clearNotices = () => {
      window.clearTimeout(showWaking)
      window.clearTimeout(showSlow)
    }

    async function check() {
      const ready = await isServerReady(abort.signal)
      if (abort.signal.aborted) return
      if (ready) {
        clearNotices()
        setNotice('hidden')
      } else {
        retry = window.setTimeout(check, retryDelay)
      }
    }
    void check()

    return () => {
      abort.abort()
      clearNotices()
      window.clearTimeout(retry)
    }
  }, [])

  return (
    <div className={styles.region} role="status">
      {notice !== 'hidden' && (
        <p className={styles.notice}>
          {notice === 'waking'
            ? '서버를 깨우고 있어요. 1분 정도 걸릴 수 있어요.'
            : '서버 연결이 늦어지고 있어요. 잠시 뒤 새로고침해 주세요.'}
        </p>
      )}
    </div>
  )
}
