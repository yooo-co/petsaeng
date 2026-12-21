import type { ReactNode } from 'react'
import Logo from '../../components/Logo'
import styles from './LoginPage.module.scss'

type AccountLayoutProps = {
  title: string
  variant?: 'signup-choices' | 'business-signup'
  children: ReactNode
}

export default function AccountLayout({ title, children, variant }: AccountLayoutProps) {
  const panelClass = [styles.panel, variant && styles.signupPanel,
    variant === 'business-signup' && styles.businessPanel].filter(Boolean).join(' ')

  return (
    <main className={styles.page}>
      <div className={panelClass}>
        <div className={styles.brand}>
          <Logo className={styles.brandLogo} />
          <p className={styles.tagline}>반려동물의 생애 기록을 한곳에서</p>
        </div>
        <section className={styles.content} aria-labelledby="account-title">
          <h1 id="account-title">{title}</h1>
          {children}
        </section>
      </div>
    </main>
  )
}
