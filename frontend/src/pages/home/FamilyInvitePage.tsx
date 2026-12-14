import { useNavigate } from 'react-router'
import { useState } from 'react'
import { postNotebook } from '../../api/petNotebook'
import AccountLayout from '../login/AccountLayout'
import styles from '../login/LoginPage.module.scss'

export default function FamilyInvitePage() {
  const navigate = useNavigate()
  const token = window.location.hash.slice(1)
  const [joining, setJoining] = useState(false)
  const [error, setError] = useState('')

  async function accept() {
    setJoining(true)
    setError('')
    try {
      const response = await postNotebook('/family-invites/accept', { token })
      if (response.ok) {
        navigate('/home', { replace: true })
      } else if (response.status === 401) {
        navigate(`/?next=family-invite#${token}`, { replace: true })
      } else if (response.status === 404) {
        setError('사용되었거나 만료된 초대 링크예요. 새 링크를 요청해 주세요.')
      } else if (response.status === 409) {
        setError('내가 만든 초대 링크는 수락할 수 없어요.')
      } else {
        setError('초대를 수락할 수 없어요. 다시 시도해 주세요.')
      }
    } catch {
      setError('초대를 수락할 수 없어요. 다시 시도해 주세요.')
    } finally {
      setJoining(false)
    }
  }

  return (
    <AccountLayout title="반려동물 수첩 초대">
      <p>초대를 수락하면 가족이 공유한 반려동물의 일정과 기록을 볼 수 있어요.</p>
      <div className={styles.form}>
        <button className={styles.submit} type="button" disabled={joining || !token} onClick={accept}>
          {joining ? '확인 중' : '가족 초대 수락'}
        </button>
      </div>
      {error && <p role="alert">{error}</p>}
    </AccountLayout>
  )
}
