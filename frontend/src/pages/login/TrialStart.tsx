import { useState } from 'react'
import { useNavigate } from 'react-router'
import { Building2, PawPrint, ShieldCheck } from 'lucide-react'
import { type TrialRole, startTrial, trialRoles } from '../../api/trial'
import styles from './TrialStart.module.scss'

const icons = { guardian: PawPrint, hospital: Building2, operator: ShieldCheck }

/** 가입하지 않고 가상 데이터로 둘러보는 체험 버튼 */
export default function TrialStart() {
  const navigate = useNavigate()
  const [starting, setStarting] = useState<TrialRole | null>(null)
  const [error, setError] = useState('')

  async function start(role: TrialRole, home: string) {
    if (starting) return
    setStarting(role)
    setError('')
    try {
      await startTrial(role)
      navigate(home)
    } catch (failure) {
      setError(failure instanceof Error && failure.name === 'Error' ? failure.message
        : '서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.')
      setStarting(null)
    }
  }

  return (
    <section className={styles.trial} aria-labelledby="trial-title">
      <h2 id="trial-title">가입 없이 체험하기</h2>
      <p className={styles.guide}>역할을 고르면 가상 데이터로 바로 볼 수 있어요</p>
      <div className={styles.roles}>
        {trialRoles.map(({ role, label, hint, home }) => {
          const Icon = icons[role]
          return (
            <button key={role} type="button" data-role={role} disabled={!!starting} onClick={() => void start(role, home)}>
              <span className={styles.icon}><Icon size={20} aria-hidden="true" /></span>
              <strong>{starting === role ? '여는 중' : label}</strong>
              <small>{hint}</small>
            </button>
          )
        })}
      </div>
      {error && <p role="alert">{error}</p>}
    </section>
  )
}
