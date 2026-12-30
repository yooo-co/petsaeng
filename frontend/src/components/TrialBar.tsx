import { useEffect, useRef, useState } from 'react'
import type { createBrowserRouter } from 'react-router'
import { logout } from '../api/businessApplications'
import { trialBlockedEvent } from '../api/http'
import { type TrialRole, getTrialRole, startTrial, trialRoles } from '../api/trial'
import styles from './TrialBar.module.scss'

/** 로그인 여부가 바뀌는 화면. 여기를 드나들 때 체험 중인지 다시 확인한다. */
const loginPaths = new Set(['/', '/operator/login', '/login/kakao', '/login/naver', '/login/google', '/signup/social'])

/** 체험 중일 때 화면 맨 위에 보이는 막대. 역할을 바꾸거나 체험을 끝낸다. 막힌 일을 누르면 이유도 알려 준다. */
export default function TrialBar({ router }: { router: ReturnType<typeof createBrowserRouter> }) {
  const [role, setRole] = useState<TrialRole | null>(null)
  const [onLogin, setOnLogin] = useState(() => loginPaths.has(router.state.location.pathname))
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState('')
  const noticeBox = useRef<HTMLParagraphElement>(null)

  useEffect(() => router.subscribe((state) => setOnLogin(loginPaths.has(state.location.pathname))), [router])

  useEffect(() => {
    if (onLogin) return
    const controller = new AbortController()
    getTrialRole(controller.signal).then(setRole).catch(() => {
      if (!controller.signal.aborted) setRole(null)
    })
    return () => controller.abort()
  }, [onLogin])

  useEffect(() => {
    const show = (event: Event) => setNotice((event as CustomEvent<string>).detail)
    window.addEventListener(trialBlockedEvent, show)
    return () => window.removeEventListener(trialBlockedEvent, show)
  }, [])

  // popover로 띄워야 열려 있는 모달보다 위에 보인다.
  useEffect(() => {
    const box = noticeBox.current
    if (!notice || !box) return
    box.showPopover()
    const timer = window.setTimeout(() => setNotice(''), 5000)
    return () => {
      window.clearTimeout(timer)
      if (box.isConnected) box.hidePopover()
    }
  }, [notice])

  async function change(next: TrialRole, home: string) {
    if (busy) return
    setBusy(true)
    try {
      await startTrial(next)
      setRole(next)
      // 이미 그 화면이면 주소가 그대로라 앞 역할로 불러온 내용이 남는다. 새로 연다.
      if (router.state.location.pathname === home) window.location.reload()
      else await router.navigate(home)
    } catch (failure) {
      setNotice(failure instanceof Error ? failure.message : '역할을 바꾸지 못했어요.')
    } finally {
      setBusy(false)
    }
  }

  async function finish() {
    if (busy) return
    setBusy(true)
    try {
      await logout()
      setRole(null)
      await router.navigate('/')
    } catch {
      setNotice('체험을 끝내지 못했어요. 다시 시도해 주세요.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      {role && !onLogin && (
        <div className={styles.bar} role="region" aria-label="체험 안내">
          <span className={styles.text}><strong>체험 중</strong> 가상 데이터예요. 개인정보는 적지 마세요.</span>
          <div className={styles.roles} role="group" aria-label="체험할 역할">
            {trialRoles.map((item) => (
              <button key={item.role} type="button" aria-pressed={item.role === role} disabled={busy}
                onClick={() => void change(item.role, item.home)}>{item.label}</button>
            ))}
          </div>
          <button type="button" className={styles.finish} disabled={busy} onClick={() => void finish()}>체험 끝내기</button>
        </div>
      )}
      <p ref={noticeBox} popover="manual" className={styles.notice} role="alert">{notice}</p>
    </>
  )
}
