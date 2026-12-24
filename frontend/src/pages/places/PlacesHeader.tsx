import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { type MemberProfile, getMemberProfile, memberHome } from '../../api/session'
import Logo from '../../components/Logo'
import GuardianHeader from '../home/GuardianHeader'
import usePendingReservations from '../home/usePendingReservations'
import styles from './PlacesPage.module.scss'

/** 업체 찾기의 위 머리. 로그인하지 않아도 볼 수 있는 화면이라, 보호자에게만 보호자 메뉴를 준다. */
export default function PlacesHeader() {
  // undefined: 확인 중, null: 로그인하지 않음
  const [member, setMember] = useState<MemberProfile | null | undefined>(undefined)

  useEffect(() => {
    const controller = new AbortController()
    getMemberProfile(controller.signal).then(setMember).catch(() => {
      if (!controller.signal.aborted) setMember(null)
    })
    return () => controller.abort()
  }, [])

  const home = member ? memberHome(member) : '/'
  if (home === '/home') return <GuardianPlacesHeader />
  return (
    <header className={styles.header}>
      <Link to={home} aria-label="펫생 홈"><Logo /></Link>
      {member !== undefined && (
        <Link to={home} className={styles.headerLink}>{member ? '업체 화면으로' : '로그인'}</Link>
      )}
    </header>
  )
}

function GuardianPlacesHeader() {
  return <GuardianHeader pending={usePendingReservations()} alwaysMenu />
}
