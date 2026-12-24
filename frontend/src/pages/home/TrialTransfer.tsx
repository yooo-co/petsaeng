import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { getTrialTransfer } from '../../api/trial'
import styles from './PetNotebook.module.scss'

/** 체험에서만: 다른 보호자가 보낸 '기록 넘겨받기' 링크를 열어 볼 수 있게 안내한다. */
export default function TrialTransfer() {
  const [token, setToken] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    getTrialTransfer(controller.signal).then(setToken).catch(() => {})
    return () => controller.abort()
  }, [])

  if (!token) return null
  return (
    <p className={styles.trialTransfer}>
      <span><strong>체험</strong> 다른 보호자가 강아지 ‘두부’의 기록을 넘겨주려고 링크를 보냈어요.</span>
      <Link to={`/pet-transfer#${token}`}>받아 보기</Link>
    </p>
  )
}
