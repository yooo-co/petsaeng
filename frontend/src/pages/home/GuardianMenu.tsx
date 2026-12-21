import { NavLink } from 'react-router'
import { BookHeart, CalendarCheck, CircleUserRound, Stethoscope, type LucideIcon } from 'lucide-react'
import styles from './PetNotebook.module.scss'

/** 보호자 화면 왼쪽의 메뉴 서랍 */
export default function GuardianMenu() {
  return (
    <nav className={`${styles.panel} ${styles.menuPanel}`} aria-label="보호자 메뉴">
      <h2>메뉴</h2>
      <ul className={styles.menuItems}>
        <li><MenuLink to="/home" icon={BookHeart} label="내 수첩" /></li>
        <li><MenuLink to="/reservations" icon={CalendarCheck} label="내 예약" /></li>
        <li><MenuLink to="/places" icon={Stethoscope} label="병원 찾기" /></li>
        <li><MenuLink to="/me" icon={CircleUserRound} label="내 정보" /></li>
      </ul>
    </nav>
  )
}

function MenuLink({ to, icon: Icon, label }: { to: string; icon: LucideIcon; label: string }) {
  return (
    <NavLink to={to} end className={styles.menuItem}>
      <span className={styles.menuIcon}><Icon size={18} aria-hidden="true" /></span>
      <strong>{label}</strong>
    </NavLink>
  )
}
