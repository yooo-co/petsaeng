import AccountLayout from './AccountLayout'
import styles from './LoginPage.module.scss'

/** 간편 로그인에서 돌아와 결과를 기다리는 동안. 카드 틀은 그대로 두고 내용 자리에 돌아가는 표시만 보인다. */
export default function SocialLoading() {
  return (
    <AccountLayout>
      <div className={styles.loading} role="status">
        <span className={styles.spinner} />
        <span className="sr-only">로그인하고 있어요.</span>
      </div>
    </AccountLayout>
  )
}
