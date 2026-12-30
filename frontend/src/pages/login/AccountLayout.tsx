import type { ReactNode } from 'react'
import Logo from '../../components/Logo'
import SiteFooter from '../../components/SiteFooter'
import styles from './LoginPage.module.scss'

type AccountLayoutProps = {
  /** 없으면 카드 틀과 로고만 두고 내용 자리에 children만 보인다(SocialLoading) */
  title?: string
  variant?: 'signup-choices' | 'business-signup'
  /** 제목 위에 따로 두는 묶음(로그인 화면의 체험하기) */
  lead?: ReactNode
  children: ReactNode
}

export default function AccountLayout({ title, children, variant, lead }: AccountLayoutProps) {
  const panelClass = [styles.panel, variant && styles.signupPanel,
    variant === 'business-signup' && styles.businessPanel].filter(Boolean).join(' ')

  return (
    <main className={styles.page}>
      <div className={panelClass}>
        <div className={styles.brand}>
          <Logo className={styles.brandLogo} />
          <p className={styles.tagline}>반려동물의 생애 기록을 한곳에서</p>
        </div>
        <section className={styles.content} aria-labelledby={title && 'account-title'}>
          {lead}
          {title && <h1 id="account-title">{title}</h1>}
          {children}
        </section>
      </div>
      <SiteFooter />
    </main>
  )
}
