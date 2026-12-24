import { useState } from 'react'
import { Trash2 } from 'lucide-react'
import styles from './PetNotebook.module.scss'

/** 수첩 편집 창의 맨 아랫줄: 왼쪽 휴지통(고칠 때만), 오른쪽 취소·저장. 휴지통을 누르면 한 번 더 묻는다. */
export default function EditorButtons({ busy, onClose, submitLabel = '저장', canSubmit = true, what, onDelete }: {
  busy: boolean
  onClose: () => void
  submitLabel?: string
  canSubmit?: boolean
  /** 지우는 것의 이름. 예: 일정 */
  what?: string
  onDelete?: () => void
}) {
  const [confirming, setConfirming] = useState(false)

  if (confirming && onDelete) {
    return (
      <div className={styles.careConfirm}>
        <span>이 {what}을 지울까요?</span>
        <button type="button" disabled={busy} onClick={() => setConfirming(false)}>아니요</button>
        <button type="button" className={styles.dangerButton} disabled={busy} onClick={onDelete}>
          {busy ? '지우는 중' : '지우기'}
        </button>
      </div>
    )
  }
  return (
    <div className={styles.buttons}>
      {onDelete && (
        <button type="button" className={styles.careDelete} disabled={busy} aria-label={`${what} 삭제`} title="삭제"
          onClick={() => setConfirming(true)}>
          <Trash2 size={19} aria-hidden="true" />
        </button>
      )}
      <button type="button" className="cancel-button" disabled={busy} onClick={onClose}>취소</button>
      {canSubmit && (
        <button type="submit" className={styles.primary} disabled={busy}>{busy ? '저장 중' : submitLabel}</button>
      )}
    </div>
  )
}
