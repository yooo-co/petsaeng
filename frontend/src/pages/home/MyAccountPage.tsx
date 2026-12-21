import { KeyRound } from 'lucide-react'
import AccountSettings from '../../components/AccountSettings'
import GuardianShell from './GuardianShell'
import styles from './PetNotebook.module.scss'

/** 내 정보: 로그인 계정(가입 이메일, 비밀번호 바꾸기)과 본인확인한 이름·휴대폰 */
export function Component() {
  return (
    <GuardianShell title="내 정보">
      <section className={styles.panel} aria-labelledby="my-account">
        <div className={styles.sectionHeading}>
          <h2 id="my-account"><KeyRound size={19} aria-hidden="true" /> 로그인 계정</h2>
        </div>
        <div className={styles.accountBody}><AccountSettings /></div>
      </section>
    </GuardianShell>
  )
}
