import { useId, useState } from 'react'
import { NavLink, useLocation } from 'react-router'
import { BookHeart, CalendarCheck, ChevronDown, ClipboardList, Settings, Stethoscope, type LucideIcon } from 'lucide-react'
import { settingsPages } from './settingsPages'
import styles from './PetNotebook.module.scss'

/** 보호자 메뉴 항목. 넓은 화면은 왼쪽 서랍, 좁은 화면은 햄버거로 여는 메뉴에 들어간다. */
export default function GuardianMenuItems({ onNavigate, pendingReservations = 0, submenu = false }: {
  onNavigate?: () => void
  /** 내가 답할 예약 수(병원이 시각을 바꿔 수락을 기다리는 예약). 있으면 메뉴에 알림 표시 */
  pendingReservations?: number
  /** 설정을 누르면 하위 메뉴를 펼친다(넓은 화면). 좁은 화면은 설정 화면 위의 탭으로 옮겨 다닌다. */
  submenu?: boolean
}) {
  const inSettings = useLocation().pathname.startsWith('/settings')
  return (
    <ul className={styles.menuItems}>
      <li><MenuLink to="/home" icon={BookHeart} label="내 수첩" onNavigate={onNavigate} /></li>
      <li><MenuLink to="/home/entries" icon={ClipboardList} label="일정·기록" onNavigate={onNavigate} /></li>
      <li>
        <MenuLink to="/reservations" icon={CalendarCheck} label="내 예약" onNavigate={onNavigate}
          badge={pendingReservations} />
      </li>
      <li><MenuLink to="/places" icon={Stethoscope} label="병원 찾기" onNavigate={onNavigate} /></li>
      <li>
        {submenu ? <SettingsMenu inSettings={inSettings} /> : (
          <MenuLink to={settingsPages[0].path} icon={Settings} label="설정" onNavigate={onNavigate} active={inSettings} />
        )}
      </li>
    </ul>
  )
}

/** 누르면 펼치고 접는 설정 메뉴. 설정 화면에 있으면 펼쳐 둔다. */
function SettingsMenu({ inSettings }: { inSettings: boolean }) {
  const [open, setOpen] = useState(inSettings)
  const listId = useId()
  return (
    <div className={styles.settingsMenu} data-active={inSettings || undefined}>
      <button type="button" aria-expanded={open} aria-controls={listId} onClick={() => setOpen((previous) => !previous)}>
        <span className={styles.menuIcon}><Settings size={18} aria-hidden="true" /></span>
        <strong>설정</strong>
        <ChevronDown size={18} aria-hidden="true" />
      </button>
      <ul id={listId} hidden={!open}>
        {settingsPages.map(({ path, label }) => <li key={path}><NavLink to={path}>{label}</NavLink></li>)}
      </ul>
    </div>
  )
}

function MenuLink({ to, icon: Icon, label, onNavigate, badge = 0, active }: {
  to: string
  icon: LucideIcon
  label: string
  onNavigate?: () => void
  badge?: number
  /** 하위 화면에 있을 때도 고른 메뉴로 보이게 한다 */
  active?: boolean
}) {
  return (
    <NavLink to={to} end className={styles.menuItem} data-active={active || undefined} onClick={onNavigate}>
      <span className={styles.menuIcon}><Icon size={18} aria-hidden="true" /></span>
      <span className={styles.menuText}>
        <strong>{label}</strong>
        {badge > 0 && <small className={styles.menuAttention}>확인할 예약 {badge}건</small>}
      </span>
      {badge > 0 && <span className={styles.menuBadge} aria-hidden="true">{badge}</span>}
    </NavLink>
  )
}
