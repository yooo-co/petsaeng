import { useState, type SubmitEvent } from 'react'
import { Info } from 'lucide-react'
import { businessCategories } from '../../api/businessApplications'
import { type MyBusiness, changeBusinessContact, formatBusinessNumber } from '../../api/businessHome'
import { geocodeAddress } from '../../lib/kakaoMap'
import AccountSettings from '../../components/AccountSettings'
import Modal from '../../components/Modal'
import formStyles from '../../components/ReservationForm.module.scss'
import BusinessAddressFields from '../login/BusinessAddressFields'
import { useBusiness } from './businessContext'
import styles from './BusinessConsole.module.scss'
import accountStyles from '../../components/AccountSettings.module.scss'

const categoryLabels = new Map<string, string>(businessCategories)

/** 업체 정보: 로그인 계정, 업체 연락처(직접 바꿀 수 있음), 심사받은 사업자 정보(보기만) */
export function Component() {
  const { business, onBusinessChanged } = useBusiness()
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState('')

  return (
    <>
      <header className={styles.pageHeader}>
        <h1>업체 정보</h1>
      </header>
      <section className={styles.panel} aria-labelledby="account-title">
        <h2 id="account-title">로그인 계정</h2>
        <AccountSettings runsBusiness />
      </section>
      <section className={styles.panel} aria-labelledby="contact-title">
        <div className={styles.panelTitleRow}>
          <h2 id="contact-title">업체 연락처</h2>
          <button type="button" className={styles.editButton} onClick={() => setEditing(true)}>수정하기</button>
        </div>
        <dl className={accountStyles.rows}>
          <div>
            <dt>업체 전화번호</dt>
            <dd>{business.contactPhone}</dd>
          </div>
          <div>
            <dt>사업장 주소</dt>
            <dd>{business.address}</dd>
          </div>
        </dl>
        <p className={`${styles.hint} ${styles.hintPositive}`}>
          <Info size={15} aria-hidden="true" />
          {business.placeId && !business.petsaengPlace
            ? '전화번호는 업체 찾기에도 바로 반영돼요. 업체 찾기의 주소·지도 위치는 공공데이터를 따라서, 이전했다면 운영팀에 알려 주세요.'
            : '바꾸면 업체 찾기에도 바로 반영돼요.'}
        </p>
        {notice && (
          <p className={`${styles.hint} ${styles.hintAttention}`} role="status">
            <Info size={15} aria-hidden="true" /> {notice}
          </p>
        )}
      </section>
      <section className={styles.panel} aria-labelledby="business-facts-title">
        <h2 id="business-facts-title">사업자 정보</h2>
        <dl className={styles.facts}>
          <div><dt>업체명</dt><dd>{business.name}</dd></div>
          <div><dt>업종</dt><dd>{business.categories.map((item) => categoryLabels.get(item) ?? item).join(' · ')}</dd></div>
          <div><dt>사업자등록번호</dt><dd>{formatBusinessNumber(business.businessNumber)}</dd></div>
          <div><dt>대표자</dt><dd>{business.representativeName}</dd></div>
          <div><dt>개업일</dt><dd>{business.openingDate}</dd></div>
        </dl>
        <p className={`${styles.hint} ${styles.hintAttention}`}>
          <Info size={15} aria-hidden="true" />
          가입 심사에서 확인한 정보라 여기서 바꿀 수 없어요. 바뀌었으면 운영팀에 알려 주세요.
        </p>
      </section>

      <Modal open={editing} title="업체 연락처 바꾸기" size="wide" dismissible={!busy} onClose={() => setEditing(false)}>
        <ContactForm business={business} onBusy={setBusy} onClose={() => setEditing(false)} onSaved={(changed, note) => {
          onBusinessChanged(changed)
          setEditing(false)
          setNotice(note)
        }} />
      </Modal>
    </>
  )
}

function ContactForm({ business, onBusy, onClose, onSaved }: {
  business: MyBusiness
  onBusy: (busy: boolean) => void
  onClose: () => void
  onSaved: (business: MyBusiness, notice: string) => void
}) {
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const address = ['businessAddress', 'businessAddressDetail']
      .map((name) => String(form.get(name) ?? '').trim()).filter(Boolean).join(' ')
    setSaving(true)
    onBusy(true)
    setError('')
    try {
      // 펫생이 직접 올린 병원이면 지도 위치도 새 주소로 옮긴다.
      const moved = address !== business.address && business.petsaengPlace
      const point = moved ? await geocodeAddress(address) : null
      const changed = await changeBusinessContact(business.businessNumber, {
        contactPhone: String(form.get('contactPhone') ?? '').trim(), address,
        latitude: point?.latitude ?? null, longitude: point?.longitude ?? null,
      })
      // 저장이 잘 되면 따로 알리지 않는다(바뀐 값이 바로 보인다). 지도 위치를 못 찾았을 때만 알린다.
      onSaved(changed, moved && !point
        ? '새 주소로 지도 위치를 찾지 못해 업체 찾기의 지역·이름 검색에만 나와요.' : '')
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '저장하지 못했어요.')
    } finally {
      setSaving(false)
      onBusy(false)
    }
  }

  return (
    <form className={formStyles.form} onSubmit={(event) => void submit(event)}>
      <label className={formStyles.field}>업체 전화번호
        <input name="contactPhone" type="tel" required maxLength={30} defaultValue={business.contactPhone} />
      </label>
      <BusinessAddressFields initialAddress={business.address} />
      {error && <p className={formStyles.error} role="alert">{error}</p>}
      <div className={formStyles.actions}>
        <button type="button" className="cancel-button" onClick={onClose} disabled={saving}>취소</button>
        <button type="submit" disabled={saving}>{saving ? '저장 중' : '저장'}</button>
      </div>
    </form>
  )
}
