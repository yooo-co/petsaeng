import { memo, useEffect, useId, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import styles from './Modal.module.scss'

/** 닫히는 움직임의 길이(ms). Modal.module.scss의 dialog-out과 같다. */
const closeDuration = 200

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
 * 열고 닫을 때의 움직임은 CSS가 맡고, 기기의 "동작 줄이기" 설정을 따른다(Modal.module.scss).
 */
export default function Modal({ open, ...props }: ModalProps) {
  const [present, setPresent] = useState(open)
  if (open && !present) setPresent(true)

  useEffect(() => {
    if (open) return
    const timer = window.setTimeout(() => setPresent(false), closeDuration)
    return () => window.clearTimeout(timer)
  }, [open])

  return present && <ModalDialog {...props} closing={!open} />
}

function ModalDialog({ closing, title, onClose, children, dismissible = true, size = 'default' }: Omit<ModalProps, 'open'> & { closing: boolean }) {
  const dialog = useRef<HTMLDialogElement>(null)
  // 모달을 연 버튼. 닫힌 뒤 포커스를 여기로 돌려준다. 첫 렌더 때의 값만 쓴다.
  const opener = useRef(document.activeElement instanceof HTMLElement ? document.activeElement : null)
  const titleId = useId()
  // 바깥(배경)에서 누르고 바깥에서 뗀 클릭만 닫기로 본다. 안에서 글자를 드래그해 선택하다가 바깥에서 떼면
  // 브라우저는 그 클릭을 dialog 자신에게 보내서, 이걸 막지 않으면 모달이 닫혀 버린다.
  const pressedOnBackdrop = useRef(false)

  useEffect(() => {
    const element = dialog.current
    if (!element) return
    if (!element.open) element.showModal()
    element.querySelector<HTMLElement>('input:not([readonly]), select, textarea, [role="combobox"]')?.focus()
    const returnFocusTo = opener.current
    return () => returnFocusTo?.focus()
  }, [])

  return (
    <dialog
      ref={dialog}
      className={size === 'wide' ? `${styles.dialog} ${styles.wide}` : styles.dialog}
      data-closing={closing || undefined}
      aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault()
        // 모달 안 드롭다운이 열려 있으면 Esc는 드롭다운만 닫는다.
        if (event.currentTarget.querySelector('[role="listbox"]')) return
        if (dismissible) onClose()
      }}
      onPointerDown={(event) => {
        pressedOnBackdrop.current = event.target === event.currentTarget
      }}
      onClick={(event) => {
        const fromBackdrop = pressedOnBackdrop.current && event.target === event.currentTarget
        pressedOnBackdrop.current = false
        if (dismissible && fromBackdrop) onClose()
      }}
    >
      <ModalContent closing={closing} title={title} titleId={titleId}>{children}</ModalContent>
    </dialog>
  )
}

/** 닫을 때 제목과 내용을 함께 비우는 화면이 많아서, 닫히는 동안에는 다시 그리지 않고 닫기 직전 모습을 둔다. */
const ModalContent = memo(function ModalContent({ title, titleId, children }: {
  closing: boolean
  title: string
  titleId: string
  children: ReactNode
}) {
  return (
    <div className={styles.content}>
      <h2 id={titleId} className={styles.title}>{title}</h2>
      {children}
    </div>
  )
}, (_, next) => next.closing)
