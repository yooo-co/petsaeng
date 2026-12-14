import { useEffect, useId, useRef } from 'react'
import type { ReactNode } from 'react'
import { AnimatePresence, motion } from 'motion/react'
import { X } from 'lucide-react'
import styles from './Modal.module.scss'

type ModalProps = {
  open: boolean
  title: string
  onClose: () => void
  children: ReactNode
}

/**
 * 브라우저 기본 <dialog>를 쓰는 모달.
 * showModal()이 포커스 가두기와 뒤 화면 비활성화를 맡고, Esc와 바깥 클릭으로 닫힌다.
 * 열고 닫을 때의 움직임은 Motion이 맡고, 기기의 "동작 줄이기" 설정을 따른다(main.tsx의 MotionConfig).
 */
export default function Modal({ open, title, onClose, children }: ModalProps) {
  return (
    <AnimatePresence>
      {open && <ModalDialog title={title} onClose={onClose}>{children}</ModalDialog>}
    </AnimatePresence>
  )
}

function ModalDialog({ title, onClose, children }: Omit<ModalProps, 'open'>) {
  const dialog = useRef<HTMLDialogElement>(null)
  // 모달을 연 버튼. 닫힌 뒤 포커스를 여기로 돌려준다. 첫 렌더 때의 값만 쓴다.
  const opener = useRef(document.activeElement instanceof HTMLElement ? document.activeElement : null)
  const titleId = useId()

  useEffect(() => {
    const element = dialog.current
    if (!element) return
    if (!element.open) element.showModal()
    element.querySelector<HTMLElement>('input:not([readonly]), select, textarea')?.focus()
    const returnFocusTo = opener.current
    return () => returnFocusTo?.focus()
  }, [])

  return (
    <motion.dialog
      ref={dialog}
      className={styles.dialog}
      aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault()
        onClose()
      }}
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
      initial={{ opacity: 0, y: 24, scale: 0.98 }}
      animate={{ opacity: 1, y: 0, scale: 1 }}
      exit={{ opacity: 0, y: 16, scale: 0.98 }}
      transition={{ duration: 0.2, ease: 'easeOut' }}
    >
      <div className={styles.content}>
        <header className={styles.header}>
          <h2 id={titleId}>{title}</h2>
          <button type="button" className={styles.close} aria-label="닫기" onClick={onClose}>
            <X size={20} aria-hidden="true" />
          </button>
        </header>
        {children}
      </div>
    </motion.dialog>
  )
}
