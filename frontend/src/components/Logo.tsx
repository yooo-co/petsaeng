import logo from '../assets/petsaeng-logo.png'
import styles from './Logo.module.scss'

/** 펫생 로고(발바닥 + 펫생 글자). 높이로 크기를 정하고 너비는 비율대로 따라간다(기본 2rem). */
export default function Logo({ className }: { className?: string }) {
  return <img className={[styles.logo, className].filter(Boolean).join(' ')} src={logo} alt="펫생" />
}
