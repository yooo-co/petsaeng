import type { ReactNode } from 'react'
import SiteFooter from '../../components/SiteFooter'
import GuardianHeader from './GuardianHeader'
import GuardianMenuItems from './GuardianMenu'
import usePendingReservations from './usePendingReservations'
import styles from './PetNotebook.module.scss'

/**
 * 보호자 화면의 틀: 위 머리(펫생, 로그아웃), 제목, 왼쪽 서랍(side + 메뉴), 오른쪽 본문.
 * 좁은 화면에서는 왼쪽 메뉴 대신 머리의 햄버거 메뉴를 쓴다.
 * side: 메뉴 위에 둘 패널(수첩의 반려동물 목록 등)
 * floatingButton: 오른쪽 아래에 떠 있는 버튼(AI에게 물어보기)이 있는 화면. 푸터가 가려지지 않게 자리를 남긴다
 */
export default function GuardianShell({ title, side, floatingButton = false, children }: {
  title: string
  side?: ReactNode
  floatingButton?: boolean
  children: ReactNode
}) {
  const pending = usePendingReservations()

  return (
    <main className={styles.page}>
      <GuardianHeader pending={pending} />
      <div className={styles.heading}>
        <h1>{title}</h1>
      </div>
      <div className={styles.dashboard}>
        <div className={styles.side}>
          {side}
          <nav className={`${styles.panel} ${styles.menuPanel}`} aria-label="보호자 메뉴">
            <h2>메뉴</h2>
            <GuardianMenuItems pendingReservations={pending} submenu />
          </nav>
        </div>
        <div className={styles.sections}>{children}</div>
      </div>
      <SiteFooter className={floatingButton ? styles.footerAboveButton : undefined} />
    </main>
  )
}
