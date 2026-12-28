import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { subscribeMyReservations } from '../../api/myReservationEvents'
import type { Pet } from '../../api/petNotebook'
import {
  type OptionalItem, type TransferState, cancelTransfer, createTransfer, getTransfer, optionalItems, sendTransfer,
} from '../../api/petTransfer'
import styles from './PetNotebook.module.scss'

const ways = [
  { value: 'member', label: '펫생 회원에게 바로 보내기' },
  { value: 'link', label: '링크로 보내기 (아직 회원이 아니어도 돼요)' },
] as const

const sendErrors: Record<number, string> = {
  400: '이메일을 확인해 주세요.',
  409: '내 이메일이에요. 새 보호자의 이메일을 적어 주세요.',
  422: '이 이메일로 가입한 회원이 없어요. 링크로 보내면 새 보호자가 가입하면서 받을 수 있어요.',
  429: '오늘은 더 보낼 수 없어요. 내일 다시 보내거나 링크로 보내 주세요.',
}

/** 모달 안에 들어가는 '기록 넘겨주기'. 가입한 회원에게 바로 보내거나 링크를 만들고, 멈춘다. */
export default function PetTransfer({ pet, close }: { pet: Pet; close: () => void }) {
  const navigate = useNavigate()
  const [state, setState] = useState<TransferState | null>(null)
  const [items, setItems] = useState<OptionalItem[]>(optionalItems.map(({ value }) => value))
  const [way, setWay] = useState<typeof ways[number]['value']>('member')
  const [email, setEmail] = useState('')
  const [link, setLink] = useState('')
  const [version, setVersion] = useState(0)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    getTransfer(pet.id, controller.signal).then(async (response) => {
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (!response.ok) throw new Error()
      setState(await response.json())
    }).catch(() => {
      if (!controller.signal.aborted) setError('불러오지 못했어요. 창을 닫고 다시 열어 주세요.')
    })
    return () => controller.abort()
  }, [pet.id, navigate, version])

  // 창을 열어 둔 사이 새 보호자가 받지 않기로 하면 바로 맞춘다.
  useEffect(() => subscribeMyReservations((type) => {
    if (type === 'transfer') setVersion((previous) => previous + 1)
  }), [])

  /** 보내고, 로그인이 풀렸으면 첫 화면으로. 실패하면 null */
  async function send(request: Promise<Response>, failed: string, reasons: Record<number, string> = {}) {
    setBusy(true)
    setMessage('')
    setError('')
    try {
      const response = await request
      if (response.status === 401) {
        navigate('/', { replace: true })
        return null
      }
      if (!response.ok) {
        setError(reasons[response.status] ?? failed)
        return null
      }
      return response
    } catch {
      setError(failed)
      return null
    } finally {
      setBusy(false)
    }
  }

  async function create() {
    const response = await send(createTransfer(pet.id, items), '링크를 만들지 못했어요. 다시 시도해 주세요.')
    if (!response) return
    const { token }: { token: string } = await response.json()
    setLink(`${window.location.origin}/pet-transfer#${token}`)
  }

  async function sendToMember() {
    if (!await send(sendTransfer(pet.id, items, email), '보내지 못했어요. 다시 시도해 주세요.', sendErrors)) return
    setEmail('')
    setVersion((previous) => previous + 1)
    setMessage('보냈어요. 새 보호자의 수첩에 알림이 떠요.')
  }

  async function stop() {
    const direct = !link && !!state?.email
    if (!await send(cancelTransfer(pet.id), '멈추지 못했어요. 다시 시도해 주세요.')) return
    setLink('')
    setState((previous) => previous && { ...previous, expiresAt: null, email: null })
    setMessage(direct ? '보내기를 취소했어요. 새 보호자의 알림도 사라져요.' : '링크를 멈췄어요. 이제 이 링크로는 받을 수 없어요.')
  }

  async function copy() {
    try {
      await navigator.clipboard.writeText(link)
      setMessage('링크를 복사했어요.')
    } catch {
      setError('자동으로 복사하지 못했어요. 링크를 직접 복사해 주세요.')
    }
  }

  const waiting = !link && !!state?.expiresAt
  return (
    <div className={styles.transfer}>
      <p className={styles.muted}>
        입양이나 양도로 보호자가 바뀔 때, {pet.name}의 수첩을 새 보호자가 그대로 이어받게 해요.
      </p>
      {link ? (
        <>
          <div className={styles.inviteBox}>
            <label>새 보호자에게 보낼 링크<input value={link} readOnly onFocus={(event) => event.target.select()} /></label>
            <button type="button" onClick={() => void copy()}>링크 복사</button>
            <p>7일 안에 한 명이 받을 수 있어요. 꼭 새 보호자에게만 보내 주세요.</p>
          </div>
          <p className={styles.transferNote}>새 보호자가 받기 전까지는 지금처럼 쓸 수 있고, 언제든 멈출 수 있어요.</p>
        </>
      ) : waiting && state?.email ? (
        <p className={styles.transferNote}>
          <strong>{state.email}</strong> 회원이 받기를 기다리고 있어요({formatDay(state.expiresAt!)}까지).
          받기 전까지는 지금처럼 쓸 수 있고, 언제든 취소할 수 있어요. 다시 보내면 앞에 보낸 것은 취소돼요.
        </p>
      ) : waiting ? (
        <p className={styles.transferNote}>
          보낸 링크가 새 보호자를 기다리고 있어요({formatDay(state!.expiresAt!)}까지). 링크를 잃어버렸으면 새로 만들어 주세요.
          새로 만들면 앞의 링크는 쓸 수 없어요.
        </p>
      ) : null}
      {!link && (
        <>
          <section>
            <h3>늘 함께 넘어가요</h3>
            <p>기본 정보와 등록번호, 몸무게, 진료·건강검진·예방접종·투약 기록, 병원이 남긴 기록, 알레르기·질병·성격 메모</p>
          </section>
          <fieldset className={styles.transferItems}>
            <legend>함께 넘길지 골라 주세요</legend>
            {optionalItems.map(({ value, label }) => (
              <label key={value}>
                <input type="checkbox" checked={items.includes(value)} onChange={(event) => setItems((previous) =>
                  event.target.checked ? [...previous, value] : previous.filter((item) => item !== value))} />
                {label}
              </label>
            ))}
            {items.length < optionalItems.length && (
              <p className={styles.transferWarning}>고르지 않은 것은 새 보호자가 받을 때 지워져요.</p>
            )}
          </fieldset>
          <section>
            <h3>새 보호자가 받으면</h3>
            <ul>
              <li>나{state?.family ? `와 함께 돌보던 가족 ${state.family}명은` : '는'} {pet.name}의 수첩을 더 볼 수 없어요. 되돌릴 수 없어요.</li>
              {!!state?.upcoming && <li>다가오는 예약 {state.upcoming}건은 넘어가지 않아요. 필요 없으면 먼저 취소해 주세요.</li>}
              <li>국가동물등록의 소유자 변경 신고는 따로 해야 해요.</li>
            </ul>
          </section>
          <fieldset className={styles.transferItems}>
            <legend>어떻게 보낼까요?</legend>
            {ways.map(({ value, label }) => (
              <label key={value}>
                <input type="radio" name="transfer-way" checked={way === value} onChange={() => {
                  setWay(value)
                  setError('')
                }} />
                {label}
              </label>
            ))}
          </fieldset>
          {way === 'member' && (
            <form id="transfer-member" className={styles.transferEmail} onSubmit={(event) => {
              event.preventDefault()
              void sendToMember()
            }}>
              <label>새 보호자가 가입한 이메일
                <input type="email" value={email} maxLength={254} required autoComplete="off" placeholder="name@example.com"
                  onChange={(event) => {
                    setEmail(event.target.value)
                    setError('')
                  }} />
              </label>
              <p>새 보호자의 수첩에 알림이 뜨고, 7일 안에 받아야 넘어가요.</p>
            </form>
          )}
        </>
      )}
      {error && <p className={styles.error} role="alert">{error}</p>}
      {message && <p className={styles.muted} role="status">{message}</p>}
      <div className={styles.buttons}>
        {(link || waiting) && (
          <button type="button" className={styles.careDelete} disabled={busy} onClick={() => void stop()}>
            {!link && state?.email ? '보내기 취소' : '링크 멈추기'}
          </button>
        )}
        <button type="button" className="cancel-button" disabled={busy} onClick={close}>닫기</button>
        {!link && way === 'member' && (
          <button type="submit" form="transfer-member" className={styles.primary} disabled={busy || !state}>
            {busy ? '보내는 중' : waiting ? '다시 보내기' : '보내기'}
          </button>
        )}
        {!link && way === 'link' && (
          <button type="button" className={styles.primary} disabled={busy || !state} onClick={() => void create()}>
            {busy ? '만드는 중' : waiting ? '새 링크 만들기' : '넘겨줄 링크 만들기'}
          </button>
        )}
      </div>
    </div>
  )
}

function formatDay(value: string) {
  const day = new Date(value)
  return `${day.getMonth() + 1}월 ${day.getDate()}일`
}
