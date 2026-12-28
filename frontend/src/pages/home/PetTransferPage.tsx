import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { formatDate, sexLabels, speciesLabels } from '../../api/petNotebook'
import {
  type TransferPreview, acceptOffer, acceptTransfer, declineOffer, previewOffer, previewTransfer,
} from '../../api/petTransfer'
import AccountLayout from '../login/AccountLayout'
import loginStyles from '../login/LoginPage.module.scss'
import styles from './PetNotebook.module.scss'

const messages: Record<number, string> = {
  404: '이미 받았거나, 멈췄거나, 기간이 끝난 링크예요. 보낸 분에게 새 링크를 요청해 주세요.',
  409: '내가 만든 링크예요. 새 보호자에게 보내 주세요.',
}
const offerMessages: Record<number, string> = {
  404: '이미 받았거나, 보낸 분이 취소했거나, 기간이 끝났어요.',
}
const failed = '기록을 받지 못했어요. 잠시 후 다시 시도해 주세요.'

/** 새 보호자가 반려동물의 기록을 넘겨받는 화면. 링크(#토큰)로 들어오거나, 수첩의 알림(?offer=)에서 들어온다. */
export function Component() {
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const offer = params.get('offer')
  const token = window.location.hash.slice(1)
  const reasons = offer ? offerMessages : messages
  // 로그인한 뒤: 링크는 이 화면으로 돌아오고, 알림은 수첩에 떠 있다.
  const loginPath = offer ? '/' : `/?next=pet-transfer#${token}`
  const [preview, setPreview] = useState<TransferPreview | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    let left = false
    const request = offer ? previewOffer(offer) : previewTransfer(token)
    request.then(async (response) => {
      if (left) return
      if (response.status === 401) navigate(loginPath, { replace: true })
      else if (response.ok) setPreview(await response.json())
      else setError(reasons[response.status] ?? failed)
    }).catch(() => {
      if (!left) setError(failed)
    })
    return () => { left = true }
  }, [offer, token, reasons, loginPath, navigate])

  async function accept() {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      const response = await (offer ? acceptOffer(offer) : acceptTransfer(token))
      if (response.ok) {
        const { petId }: { petId: string } = await response.json()
        navigate(`/home?pet=${petId}`, { replace: true })
      } else if (response.status === 401) {
        navigate(loginPath, { replace: true })
      } else {
        setError(reasons[response.status] ?? failed)
        if (reasons[response.status]) setPreview(null)
      }
    } catch {
      setError(failed)
    } finally {
      setBusy(false)
    }
  }

  async function decline(id: string) {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      const response = await declineOffer(id)
      // 404면 보낸 분이 먼저 취소한 것이라 결과가 같다.
      if (response.ok || response.status === 404) navigate('/home', { replace: true })
      else if (response.status === 401) navigate(loginPath, { replace: true })
      else setError('처리하지 못했어요. 잠시 후 다시 시도해 주세요.')
    } catch {
      setError('처리하지 못했어요. 잠시 후 다시 시도해 주세요.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <AccountLayout title="기록 넘겨받기">
      {preview ? (
        <>
          <div className={styles.received}>
            <strong>{preview.name}</strong>
            <p>{[preview.breed ?? speciesLabels[preview.species], preview.sex && sexLabels[preview.sex],
              preview.birthDate && `${formatDate(preview.birthDate)}생`].filter(Boolean).join(' · ')}</p>
            <ul>
              <li>건강 기록 <b>{preview.health}건</b></li>
              <li>특이사항 <b>{preview.notes}개</b></li>
              {preview.daily > 0 && <li>미용·기타 기록 <b>{preview.daily}건</b></li>}
            </ul>
          </div>
          <p>받으면 {preview.name}의 새 보호자가 되고, 이전 보호자는 수첩을 더 볼 수 없어요. 이전 보호자의 개인정보는 넘어오지 않아요.</p>
          <p className={styles.muted}>국가동물등록의 소유자 변경 신고는 따로 해야 해요.</p>
          <div className={loginStyles.form}>
            <button className={loginStyles.submit} type="button" disabled={busy} onClick={() => void accept()}>
              {busy ? '처리하는 중' : '기록 넘겨받기'}
            </button>
            {offer && (
              <button className={loginStyles.secondarySubmit} type="button" disabled={busy} onClick={() => void decline(offer)}>
                받지 않기
              </button>
            )}
          </div>
        </>
      ) : !error && <p role="status">확인하는 중이에요.</p>}
      {error && <p role="alert">{error}</p>}
      {offer && (
        <nav className={loginStyles.accountLinks} aria-label="돌아가기"><Link to="/home">내 수첩으로</Link></nav>
      )}
    </AccountLayout>
  )
}
