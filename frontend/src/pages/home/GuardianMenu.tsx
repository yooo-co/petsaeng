import { NavLink } from 'react-router'
import { BookHeart, CalendarCheck, CircleUserRound, Stethoscope, type LucideIcon } from 'lucide-react'
import styles from './PetNotebook.module.scss'

/** 보호자 메뉴 항목. 넓은 화면은 왼쪽 서랍, 좁은 화면은 햄버거로 여는 메뉴에 들어간다. */
export default function GuardianMenuItems({ onNavigate, pendingReservations = 0 }: {
  onNavigate?: () => void
  /** 내가 답할 예약 수(병원이 시각을 바꿔 수락을 기다리는 예약). 있으면 메뉴에 알림 표시 */
  pendingReservations?: number
}) {
  return (
    <ul className={styles.menuItems}>
      <li><MenuLink to="/home" icon={BookHeart} label="내 수첩" onNavigate={onNavigate} /></li>
      <li>
        <MenuLink to="/reservations" icon={CalendarCheck} label="내 예약" onNavigate={onNavigate}
          badge={pendingReservations} />
      </li>
      <li><MenuLink to="/places" icon={Stethoscope} label="병원 찾기" onNavigate={onNavigate} /></li>
      <li><MenuLink to="/me" icon={CircleUserRound} label="내 정보" onNavigate={onNavigate} /></li>
    </ul>
  )
}

function MenuLink({ to, icon: Icon, label, onNavigate, badge = 0 }: {
  to: string
  icon: LucideIcon
  label: string
  onNavigate?: () => void
  badge?: number
}) {
  return (
    <NavLink to={to} end className={styles.menuItem} onClick={onNavigate}>
      <span className={styles.menuIcon}><Icon size={18} aria-hidden="true" /></span>
      <span className={styles.menuText}>
        <strong>{label}</strong>
        {badge > 0 && <small className={styles.menuAttention}>확인할 예약 {badge}건</small>}
      </span>
      {badge > 0 && <span className={styles.menuBadge} aria-hidden="true">{badge}</span>}
    </NavLink>
  )
}
