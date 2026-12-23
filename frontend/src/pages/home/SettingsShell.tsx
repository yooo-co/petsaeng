import type { ReactNode } from 'react'
import { NavLink } from 'react-router'
import GuardianShell from './GuardianShell'
import { settingsPages } from './settingsPages'
import styles from './PetNotebook.module.scss'

/** 설정 화면의 틀. 좁은 화면에서는 하위 메뉴가 없어서 위에 탭을 둔다. */
export default function SettingsShell({ children }: { children: ReactNode }) {
  return (
    <GuardianShell title="설정">
      <nav className={styles.settingsTabs} aria-label="설정">
        {settingsPages.map(({ path, label }) => <NavLink key={path} to={path} replace>{label}</NavLink>)}
      </nav>
      {children}
    </GuardianShell>
  )
}
