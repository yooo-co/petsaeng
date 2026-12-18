import styles from './LoginPage.module.scss'

/**
 * 필수 입력 표시(*). 화면 읽기 프로그램은 입력칸의 required로 "필수"를 읽으므로 별표는 숨긴다.
 */
export default function RequiredMark() {
  return <span className={styles.requiredMark} aria-hidden="true">*</span>
}

/** 폼 맨 위 안내: "* 표시는 필수 입력 항목이에요." */
export function RequiredNotice() {
  return (
    <p className={styles.requiredNotice}>
      <RequiredMark /> 표시는 필수 입력 항목이에요.
    </p>
  )
}
