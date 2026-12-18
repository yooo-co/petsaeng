import { Eye, EyeOff } from 'lucide-react'
import { useState } from 'react'
import type { ReactNode } from 'react'
import RequiredMark from './RequiredMark'
import styles from './LoginPage.module.scss'

type PasswordFieldProps = {
  id: string
  name: string
  label: string
  autoComplete: 'current-password' | 'new-password'
  placeholder?: string
  error?: ReactNode
  /** 가입 화면처럼 필수 표시(*)를 붙일 때 */
  markRequired?: boolean
}

export default function PasswordField({
  id,
  name,
  label,
  autoComplete,
  placeholder,
  error,
  markRequired = false,
}: PasswordFieldProps) {
  const [visible, setVisible] = useState(false)
  const errorId = `${id}-error`
  const Icon = visible ? EyeOff : Eye

  return (
    <div className={styles.field}>
      <label htmlFor={id}>{label}{markRequired && <> <RequiredMark /></>}</label>
      <div className={styles.password}>
        <input
          id={id}
          name={name}
          type={visible ? 'text' : 'password'}
          autoComplete={autoComplete}
          placeholder={placeholder}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? errorId : undefined}
          required
        />
        <button
          className={styles.toggle}
          type="button"
          aria-controls={id}
          aria-label={`${label} ${visible ? '숨기기' : '보기'}`}
          onClick={() => setVisible((previous) => !previous)}
        >
          <Icon size={19} aria-hidden="true" />
        </button>
      </div>
      {error && <p className={styles.fieldError} id={errorId} role="alert">{error}</p>}
    </div>
  )
}
