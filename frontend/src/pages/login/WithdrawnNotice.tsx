import { Link } from 'react-router'
import styles from './LoginPage.module.scss'

/** 탈퇴하고 보관 중인 계정으로 로그인하려고 할 때 */
export default function WithdrawnNotice() {
  return (
    <div className={styles.form} role="status">
      <p className={styles.verificationHint}>
        탈퇴한 계정이에요. 탈퇴하고 30일 안이면 본인확인으로 계정과 반려동물 기록을 되살릴 수 있어요.
      </p>
      <Link className={`${styles.secondarySubmit} ${styles.submitLink}`} to="/restore-account">계정 복구하기</Link>
    </div>
  )
}
