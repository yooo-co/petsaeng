import { useEffect, useId, useRef } from 'react'
import type { ReactNode } from 'react'
import { AnimatePresence, motion } from 'motion/react'
import styles from './Modal.module.scss'

type ModalProps = {
  open: boolean
  title: string
  onClose: () => void
  children: ReactNode
  /** false면 Esc와 바깥 클릭으로 닫히지 않는다. 저장 중처럼 닫으면 안 되는 동안 쓴다. */
  dismissible?: boolean
  /** wide: 입력 칸이 많은 폼용으로 넓게 연다 */
  size?: 'default' | 'wide'
}

/**
 * 브라우저 기본 <dialog>를 쓰는 모달.
 * showModal()이 포커스 가두기와 뒤 화면 비활성화를 맡고, Esc와 바깥 클릭으로 닫힌다.
 * 닫기 버튼은 따로 두지 않는다. 안에 들어가는 폼이 "취소" 버튼을 제공한다.
 * 열고 닫을 때의 움직임은 Motion이 맡고, 기기의 "동작 줄이기" 설정을 따른다(main.tsx의 MotionConfig).
 */
export default function Modal({ open, title, onClose, children, dismissible = true, size = 'default' }: ModalProps) {
  return (
    <AnimatePresence>
      {open && (
        <ModalDialog title={title} onClose={onClose} dismissible={dismissible} size={size}>{children}</ModalDialog>
      )}
    </AnimatePresence>
  )
}

function ModalDialog({ title, onClose, children, dismissible, size }: Omit<ModalProps, 'open'>) {
  const dialog = useRef<HTMLDialogElement>(null)
  // 모달을 연 버튼. 닫힌 뒤 포커스를 여기로 돌려준다. 첫 렌더 때의 값만 쓴다.
  const opener = useRef(document.activeElement instanceof HTMLElement ? document.activeElement : null)
  const titleId = useId()

  useEffect(() => {
    const element = dialog.current
    if (!element) return
    if (!element.open) element.showModal()
    element.querySelector<HTMLElement>('input:not([readonly]), select, textarea, [role="combobox"]')?.focus()
    const returnFocusTo = opener.current
    return () => returnFocusTo?.focus()
  }, [])

  return (
    <motion.dialog
      ref={dialog}
      className={size === 'wide' ? `${styles.dialog} ${styles.wide}` : styles.dialog}
      aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault()
        // 모달 안 드롭다운이 열려 있으면 Esc는 드롭다운만 닫는다.
        if (event.currentTarget.querySelector('[role="listbox"]')) return
        if (dismissible) onClose()
      }}
      onClick={(event) => {
        if (dismissible && event.target === event.currentTarget) onClose()
      }}
      initial={{ opacity: 0, y: 24, scale: 0.98 }}
      animate={{ opacity: 1, y: 0, scale: 1 }}
      exit={{ opacity: 0, y: 16, scale: 0.98 }}
      transition={{ duration: 0.2, ease: 'easeOut' }}
    >
      <div className={styles.content}>
        <h2 id={titleId} className={styles.title}>{title}</h2>
        {children}
      </div>
    </motion.dialog>
  )
}
