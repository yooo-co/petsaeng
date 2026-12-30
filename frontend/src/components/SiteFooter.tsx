import { Link } from 'react-router'
import { privacyInfo } from '../pages/privacy/privacyInfo'
import styles from './SiteFooter.module.scss'

/**
 * 모든 화면 맨 아래의 한 줄 푸터. 화면 틀(GuardianShell, AccountLayout 등)의 마지막에 둔다.
 * 어두운 바탕에서는 --footer-color, --footer-hover로 글자색을 바꾼다.
 */
export default function SiteFooter({ className }: { className?: string }) {
  return (
    <footer className={className ? `${styles.footer} ${className}` : styles.footer}>
      <span>© 2026 펫생</span>
      {/* 가입하며 적던 내용이 사라지지 않게 새 탭으로 연다. */}
      <Link to="/privacy" target="_blank">개인정보처리방침</Link>
      <a href={`mailto:${privacyInfo.email}`} title={privacyInfo.email}>문의 이메일</a>
    </footer>
  )
}
