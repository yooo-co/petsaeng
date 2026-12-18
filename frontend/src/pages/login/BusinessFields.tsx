import { businessCategories } from '../../api/businessApplications'
import BusinessAddressFields from './BusinessAddressFields'
import HospitalPicker from './HospitalPicker'
import { useState } from 'react'
import type { ChangeEvent } from 'react'
import styles from './LoginPage.module.scss'
import { apiFetch } from '../../api/http'

const statusMessages: Record<string, string> = {
  verified: '계속사업 중이며 등록 정보가 일치해요.',
  mismatch: '등록 정보가 일치하지 않아요. 대표자명과 개업일을 확인해 주세요.',
  suspended: '휴업 상태로 조회됐어요.',
  closed: '폐업 상태로 조회됐어요.',
  not_found: '국세청에 등록된 사업자번호를 찾지 못했어요.',
}

type BusinessFieldsProps = {
  verified: boolean
  onVerifiedChange: (verified: boolean) => void
}

export default function BusinessFields({ verified, onVerifiedChange }: BusinessFieldsProps) {
  const [checking, setChecking] = useState(false)
  const [message, setMessage] = useState('')
  const [hospital, setHospital] = useState(false)

  function clearVerification(event: ChangeEvent<HTMLFieldSetElement>) {
    const field = event.target
    if (field instanceof HTMLInputElement
        && ['businessNumber', 'representativeName', 'openingDate'].includes(field.name)) {
      onVerifiedChange(false)
      setMessage('')
    }
  }

  async function lookup(button: HTMLButtonElement) {
    if (!button.form) return
    const data = new FormData(button.form)
    const businessNumber = String(data.get('businessNumber') ?? '').replace(/[\s-]/g, '')
    const representativeName = String(data.get('representativeName') ?? '').trim()
    const openingDate = String(data.get('openingDate') ?? '')
    if (!/^\d{10}$/.test(businessNumber) || !representativeName || !openingDate) {
      setMessage('사업자등록번호 10자리, 대표자명, 개업일을 모두 입력해 주세요.')
      return
    }

    setChecking(true)
    onVerifiedChange(false)
    setMessage('')
    let message = '조회에 실패했어요. 잠시 후 다시 시도해 주세요.'
    try {
      const response = await apiFetch('/api/businesses/verify', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ businessNumber, representativeName, openingDate }),
      })
      if (response.status === 503) {
        message = '지금은 사업자번호 조회를 사용할 수 없어요.'
      } else if (response.status === 400) {
        message = '사업자등록번호, 대표자명, 개업일을 확인해 주세요.'
      } else if (response.ok) {
        const { status }: { status: string } = await response.json()
        message = statusMessages[status] ?? message
        onVerifiedChange(status === 'verified')
      }
    } catch {
      message = '조회 서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.'
    } finally {
      setChecking(false)
      setMessage(message)
    }
  }

  return (
    <fieldset className={styles.businessDetails} onChange={clearVerification}>
      <legend>업체 정보</legend>
      <div className={`${styles.field} ${styles.businessFullWidth}`}>
        <label htmlFor="business-number">사업자등록번호</label>
        <input id="business-number" name="businessNumber" type="text" inputMode="numeric"
          readOnly={checking} pattern="[0-9]{3}-?[0-9]{2}-?[0-9]{5}" maxLength={12}
          placeholder="123-45-67890" required />
      </div>
      <div className={styles.field}>
        <label htmlFor="business-representative">대표자명</label>
        <input id="business-representative" name="representativeName" readOnly={checking} maxLength={30} aria-describedby="business-representative-hint" required />
        <span id="business-representative-hint" className={styles.verificationHint}>
          사업자등록증에 표시된 이름을 입력해 주세요.
        </span>
      </div>
      <div className={styles.field}>
        <label htmlFor="business-opening-date">개업일</label>
        <input id="business-opening-date" name="openingDate" type="date" readOnly={checking} required />
      </div>
      <div className={`${styles.field} ${styles.businessFullWidth}`}>
        <button className={styles.submit} type="button" disabled={checking}
          onClick={(event) => void lookup(event.currentTarget)}>
          {checking ? '확인 중' : '사업자 정보 확인'}
        </button>
        {message && (message !== statusMessages.verified || verified) && (
          <span className={styles.verificationHint} role="status">{message}</span>
        )}
      </div>
      <div className={styles.field}>
        <label htmlFor="business-name">업체명</label>
        <input id="business-name" name="businessName" autoComplete="organization" maxLength={120} required />
      </div>
      <div className={styles.field}>
        <label htmlFor="business-phone">업체 전화번호</label>
        <input id="business-phone" name="contactPhone" type="tel" autoComplete="tel" maxLength={30} required />
      </div>
      <BusinessAddressFields />
      <fieldset className={styles.businessCategories} onChange={(event) => {
        const field = event.target
        if (field instanceof HTMLInputElement && field.value === 'hospital') setHospital(field.checked)
      }}>
        <legend>업체 유형 <span>(복수 선택)</span></legend>
        <div className={styles.businessCategoryOptions}>
          {businessCategories.map(([value, label]) => (
            <label key={value}>
              <input type="checkbox" name="businessCategories" value={value} />
              {label}
            </label>
          ))}
        </div>
      </fieldset>
      {hospital && <HospitalPicker />}
    </fieldset>
  )
}
