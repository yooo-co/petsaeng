import { businessCategories } from '../../api/businessApplications'
import BusinessAddressFields from './BusinessAddressFields'
import HospitalPicker, { type HospitalChoice, notListed } from './HospitalPicker'
import { useState } from 'react'
import type { ChangeEvent } from 'react'
import styles from './LoginPage.module.scss'
import RequiredMark from './RequiredMark'
import { apiFetch } from '../../api/http'

const statusMessages: Record<string, string> = {
  verified: '계속사업 중이며 등록 정보가 일치해요.',
  mismatch: '등록 정보가 일치하지 않아요. 대표자명과 개업일을 확인해 주세요.',
  suspended: '휴업 상태로 조회됐어요.',
  closed: '폐업 상태로 조회됐어요.',
  not_found: '국세청에 등록된 사업자번호를 찾지 못했어요.',
}

/** 공공데이터 주소 "서울특별시 강남구 학동로 413, 104호 (청담동)"를 기본 주소와 상세주소로 나눈다. */
function splitAddress(value: string | null) {
  if (!value) return { address: '', detail: '' }
  const withoutNote = value.replace(/\s*\([^)]*\)\s*$/, '').trim()
  const comma = withoutNote.indexOf(',')
  return comma < 0
    ? { address: withoutNote, detail: '' }
    : { address: withoutNote.slice(0, comma).trim(), detail: withoutNote.slice(comma + 1).trim() }
}

/** 지역번호가 빠진 번호(예: 20608673)처럼 그대로 쓰기 어려운 번호는 채우지 않는다. */
function usablePhone(value: string | null) {
  const digits = (value ?? '').replace(/\D/g, '')
  return digits.startsWith('0') && digits.length >= 9 && digits.length <= 11 ? value ?? '' : ''
}

type BusinessFieldsProps = {
  category: string
  onCategoryChange: (category: string) => void
  hospital: HospitalChoice
  onHospitalChange: (hospital: HospitalChoice) => void
  /** 본인확인에서 돌아왔을 때 되살릴 입력값. 업종·병원을 새로 고르면 부모가 버린다. */
  restored: Record<string, string> | null
  onRestoredDiscard: () => void
  verified: boolean
  onVerifiedChange: (verified: boolean) => void
}

/** 업체 등록 신청의 2. 업체 정보 (우리 업체 + 대표자 확인) */
export default function BusinessFields({
  category, onCategoryChange, hospital, onHospitalChange, restored, onRestoredDiscard,
  verified, onVerifiedChange,
}: BusinessFieldsProps) {
  const [checking, setChecking] = useState(false)
  const [message, setMessage] = useState('')
  const chosen = hospital && hospital !== notListed ? hospital : null
  const prefill = chosen ? splitAddress(chosen.roadAddress ?? chosen.lotAddress) : null
  // 병원을 고르거나 바꾸면 업체 정보 칸을 그 병원 값으로 다시 채운다.
  const prefillKey = chosen?.id ?? 'manual'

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
    <fieldset className={styles.businessDetails}>
      <legend>2. 업체 정보</legend>
      <div className={styles.businessSection}>
        <fieldset className={styles.businessCategories}>
          <legend>업종 <RequiredMark /></legend>
          <div className={styles.businessCategoryOptions}>
            {businessCategories.map(([value, label]) => (
              <label key={value}>
                <input type="radio" name="businessCategories" value={value} required checked={category === value}
                  onChange={() => {
                    onCategoryChange(value)
                    onHospitalChange(null)
                    onRestoredDiscard()
                  }} />
                {label}
              </label>
            ))}
          </div>
        </fieldset>
        {category === 'hospital' && <HospitalPicker choice={hospital} onChoose={(choice) => {
          onHospitalChange(choice)
          onRestoredDiscard()
        }} />}
        <div className={styles.field}>
          <label htmlFor="business-name">업체명 <RequiredMark /></label>
          <input key={`name-${prefillKey}`} id="business-name" name="businessName" autoComplete="organization"
            maxLength={120} required defaultValue={restored?.businessName ?? chosen?.name ?? ''} />
        </div>
        <div className={styles.field}>
          <label htmlFor="business-phone">업체 전화번호 <RequiredMark /></label>
          <input key={`phone-${prefillKey}`} id="business-phone" name="contactPhone" type="tel" autoComplete="tel"
            maxLength={30} required defaultValue={restored?.contactPhone ?? usablePhone(chosen?.phone ?? null)} />
        </div>
        <BusinessAddressFields key={`address-${prefillKey}`}
          initialAddress={restored?.businessAddress ?? prefill?.address}
          initialDetail={restored?.businessAddressDetail ?? prefill?.detail} />
      </div>

      <fieldset className={styles.businessSection} onChange={clearVerification}>
        <legend>대표자 확인</legend>
        <div className={`${styles.field} ${styles.businessFullWidth}`}>
          <label htmlFor="business-number">사업자등록번호 <RequiredMark /></label>
          <input id="business-number" name="businessNumber" type="text" inputMode="numeric"
            readOnly={checking} pattern="[0-9]{3}-?[0-9]{2}-?[0-9]{5}" maxLength={12}
            placeholder="123-45-67890" required defaultValue={restored?.businessNumber} />
        </div>
        <div className={styles.field}>
          <label htmlFor="business-representative">대표자명 <RequiredMark /></label>
          <input id="business-representative" name="representativeName" readOnly={checking} maxLength={30}
            aria-describedby="business-representative-hint" required defaultValue={restored?.representativeName} />
          <span id="business-representative-hint" className={styles.verificationHint}>
            사업자등록증에 표시된 이름을 입력해 주세요.
          </span>
        </div>
        <div className={styles.field}>
          <label htmlFor="business-opening-date">개업일 <RequiredMark /></label>
          <input id="business-opening-date" name="openingDate" type="date" readOnly={checking} required
            defaultValue={restored?.openingDate} />
        </div>
        <div className={`${styles.field} ${styles.businessFullWidth}`}>
          <button className={styles.submit} type="button" disabled={checking}
            onClick={(event) => void lookup(event.currentTarget)}>
            {checking ? '확인 중' : verified ? '사업자 정보 확인됨' : '사업자 정보 확인'}
          </button>
          {message && (message !== statusMessages.verified || verified) && (
            <span className={styles.verificationHint} role="status">{message}</span>
          )}
        </div>
      </fieldset>
    </fieldset>
  )
}
