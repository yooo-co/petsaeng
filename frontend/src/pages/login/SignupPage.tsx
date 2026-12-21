import { Link, useNavigate, useSearchParams } from 'react-router'
import { ChevronRight, PawPrint, Store } from 'lucide-react'
import { useEffect, useEffectEvent, useRef, useState } from 'react'
import type { SubmitEvent } from 'react'
import { completeVerification, startIdentityVerification } from '../../api/identityVerification'
import type { VerificationOutcome } from '../../api/identityVerification'
import { createAccount } from '../../api/signup'
import { login } from '../../api/session'
import { takeFamilyInvitePath } from '../../api/petNotebook'
import AccountLayout from './AccountLayout'
import BusinessFields from './BusinessFields'
import PasswordField from './PasswordField'
import { socialProviders } from './socialProviders'
import styles from './LoginPage.module.scss'
import { notListed, type HospitalChoice } from './HospitalPicker'
import RequiredMark, { RequiredNotice } from './RequiredMark'
import { clearSignupDraft, peekSignupDraft, saveSignupDraft } from './signupDraft'

const signupTitles = {
  guardian: '보호자 가입',
  business: '업체 등록',
}

export default function SignupPage() {
  const [params] = useSearchParams()
  const type = params.get('type')
  const title = type === 'guardian' || type === 'business' ? signupTitles[type] : null

  if (title || ['preview', 'identityVerificationId', 'code'].some((key) => params.has(key))) {
    return <SignupForm title={title ?? '회원가입'} businessSignup={type === 'business'} />
  }

  return (
    <AccountLayout title="어떤 용도로 가입하시나요?" variant="signup-choices">
      <nav className={styles.signupChoices} aria-label="가입 유형">
        <Link className={styles.signupChoice} to="/signup?type=guardian">
          <span className={styles.signupChoiceIcon} aria-hidden="true"><PawPrint size={25} /></span>
          <span className={styles.signupChoiceText}>
            <strong>{signupTitles.guardian}</strong>
            <span>반려동물의 건강과 일정을 관리해요.</span>
          </span>
          <ChevronRight className={styles.signupChoiceArrow} size={19} aria-hidden="true" />
        </Link>
        <Link className={`${styles.signupChoice} ${styles.businessChoice}`} to="/signup?type=business">
          <span className={styles.signupChoiceIcon} aria-hidden="true"><Store size={25} /></span>
          <span className={styles.signupChoiceText}>
            <strong>{signupTitles.business}</strong>
            <span>동물병원, 펫미용실, 펫유치원 등에서 이용해요.</span>
          </span>
          <ChevronRight className={styles.signupChoiceArrow} size={19} aria-hidden="true" />
        </Link>
      </nav>
      <nav className={styles.accountLinks} aria-label="계정 메뉴">
        <Link to="/">로그인으로 돌아가기</Link>
      </nav>
    </AccountLayout>
  )
}

/** 본인확인 이름이 대표자명(공동대표면 그중 한 명)과 같은지. 서버도 같은 규칙으로 확인한다. */
function isRepresentative(verifiedName: string, representativeName: string) {
  const compact = (name: string) => name.replace(/\s+/g, '').toLowerCase()
  const name = compact(verifiedName)
  return name !== '' && representativeName.split(/[,·/&]|\s+외\s*|\s*및\s*/).some((candidate) => compact(candidate) === name)
}

function SignupForm({ title, businessSignup }: { title: string; businessSignup: boolean }) {
  const navigate = useNavigate()
  const formRef = useRef<HTMLFormElement>(null)
  // 본인확인 페이지에서 돌아왔으면 그 전에 입력한 내용을 되살린다.
  const [draft] = useState(peekSignupDraft)
  const [restored, setRestored] = useState(draft?.fields ?? null)
  const [category, setCategory] = useState(draft?.category ?? '')
  const [hospital, setHospital] = useState<HospitalChoice>(draft?.hospital ?? null)
  const [message, setMessage] = useState(() => {
    if (!draft) return ''
    // 비밀번호와 사업자등록증 파일은 저장해 두지 않는다.
    return businessSignup && draft.hospital === notListed
      ? '비밀번호와 사업자등록증 파일은 다시 입력해 주세요.'
      : '비밀번호는 다시 입력해 주세요.'
  })
  const [verifyMessage, setVerifyMessage] = useState(() =>
    new URLSearchParams(window.location.search).has('code')
      ? '본인확인을 완료하지 못했어요. 다시 시도해 주세요.'
      : '',
  )
  const [representativeMismatch, setRepresentativeMismatch] = useState(false)
  const [passwordMismatch, setPasswordMismatch] = useState(false)
  const [registering, setRegistering] = useState(false)
  const [businessVerified, setBusinessVerified] = useState(draft?.businessVerified ?? false)
  const [registered, setRegistered] = useState(false)
  const [verifying, setVerifying] = useState(() => {
    const params = new URLSearchParams(window.location.search)
    return params.has('identityVerificationId') && !params.has('code')
  })
  const [outcome, setOutcome] = useState<VerificationOutcome | null>(null)
  const profile = outcome?.profile
  const providerId = new URLSearchParams(window.location.search).get('preview')
  const provider = socialProviders.find(({ id }) => id === providerId)
  const previewEmail = provider ? `demo+${provider.id}@example.test` : ''

  useEffect(clearSignupDraft, [])

  /** 본인확인 결과를 받는다. 업체 등록이면 본인확인 이름이 대표자명과 같은지 바로 알려 준다. */
  function acceptOutcome(result: VerificationOutcome) {
    setOutcome(result)
    const representative = formRef.current?.elements.namedItem('representativeName')
    const mismatch = businessSignup && result.verified && Boolean(result.profile.name)
      && representative instanceof HTMLInputElement && representative.value.trim() !== ''
      && !isRepresentative(result.profile.name ?? '', representative.value)
    setRepresentativeMismatch(mismatch)
    setVerifyMessage(mismatch
      ? `본인확인한 이름(${result.profile.name?.trim()})이 대표자명과 달라요. 대표자 본인 명의의 휴대폰으로 다시 본인확인해 주세요.`
      : '')
  }

  const acceptReturnedOutcome = useEffectEvent(acceptOutcome)

  async function verifyIdentity() {
    if (verifying) return
    if (businessSignup && !businessVerified) {
      setVerifyMessage('사업자 정보 확인을 먼저 해 주세요. 확인한 대표자 명의로 본인확인해요.')
      return
    }
    if (formRef.current) saveSignupDraft(formRef.current, { category, hospital, businessVerified })
    setMessage('')
    setVerifyMessage('')
    setOutcome(null)
    setRepresentativeMismatch(false)
    setVerifying(true)
    try {
      acceptOutcome(await startIdentityVerification(window.location.href))
    } catch (error) {
      setVerifyMessage(error instanceof Error ? error.message : '본인확인을 완료하지 못했어요.')
    } finally {
      // 창을 띄워 끝난 경우(페이지 이동 없음)엔 되살릴 필요가 없다.
      clearSignupDraft()
      setVerifying(false)
    }
  }

  useEffect(() => {
    const location = new URL(window.location.href)
    const id = location.searchParams.get('identityVerificationId')
    const code = location.searchParams.get('code')
    if (!id && code === null) return

    for (const key of ['identityVerificationId', 'code', 'message', 'pgCode', 'pgMessage', 'txId']) {
      location.searchParams.delete(key)
    }
    window.history.replaceState(null, '', location)

    if (code !== null || !id) return

    void completeVerification(id)
      .then(acceptReturnedOutcome)
      .catch((error: Error) => setVerifyMessage(error.message))
      .finally(() => setVerifying(false))
  }, [])

  async function handleSubmit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (verifying || registering || registered) return

    const form = new FormData(event.currentTarget)
    if (!provider) {
      if (form.get('password') !== form.get('passwordConfirmation')) {
        setMessage('')
        setPasswordMismatch(true)
        return
      }
    }

    setPasswordMismatch(false)
    const business = businessSignup ? {
      businessNumber: String(form.get('businessNumber') ?? ''),
      name: String(form.get('businessName') ?? ''),
      representativeName: String(form.get('representativeName') ?? ''),
      openingDate: String(form.get('openingDate') ?? ''),
      contactPhone: String(form.get('contactPhone') ?? ''),
      address: ['businessAddress', 'businessAddressDetail']
        .map((field) => String(form.get(field) ?? '').trim()).filter(Boolean).join(' '),
      categories: form.getAll('businessCategories').map(String),
      placeId: null as string | null,
    } : undefined
    const placeChoice = String(form.get('placeChoice') ?? '')
    const registration = form.get('businessRegistration')
    const businessRegistration = registration instanceof File && registration.size > 0 ? registration : undefined
    if (business?.categories.includes('hospital') && placeChoice !== notListed) business.placeId = placeChoice || null

    if (business && outcome?.verified && profile?.name
      && !isRepresentative(profile.name, business.representativeName)) {
      setMessage(`본인확인한 이름(${profile.name.trim()})이 대표자명과 달라요. 대표자 본인 명의의 휴대폰으로 다시 본인확인해 주세요.`)
      return
    }

    if (business && !businessVerified) {
      setMessage('가입을 계속하려면 사업자 정보를 먼저 확인해 주세요.')
      return
    }

    if (business && business.categories.length === 0) {
      setMessage('업종을 선택해 주세요.')
      return
    }

    if (business?.categories.includes('hospital') && !placeChoice) {
      setMessage('내 병원 찾기에서 우리 병원을 고르거나 \'목록에 없어요\'를 선택해 주세요.')
      return
    }

    if (business?.categories.includes('hospital') && placeChoice === notListed && !businessRegistration) {
      setMessage('목록에 없는 병원은 사업자등록증을 올려 주세요.')
      return
    }

    if (business && !outcome?.verified) {
      setMessage('대표자 휴대폰 본인확인을 마쳐 주세요.')
      return
    }

    if (outcome?.verified) {
      if (provider) {
        setMessage('소셜 가입은 미리보기예요. 소셜 계정 연결 후 가입할 수 있어요.')
        return
      }

      const email = String(form.get('email') ?? '')
      const password = String(form.get('password') ?? '')
      if (password.length < 8 || password.length > 128 || !password.trim()) {
        setMessage('비밀번호는 8자 이상 128자 이하로 입력해 주세요.')
        return
      }

      setMessage('')
      setRegistering(true)
      try {
        const response = await createAccount(email, password, business, businessRegistration)
        if (response.status === 201) {
          if (!business) {
            const session = await login(email, password).catch(() => null)
            if (session?.ok) {
              navigate(takeFamilyInvitePath() ?? '/home', { replace: true })
              return
            }
          }
          setRegistered(true)
          setOutcome(null)
        } else if (response.status === 409) {
          const conflict = await response.json().catch(() => null)
          setMessage(conflict?.code === 'business_already_registered'
            ? '이미 등록된 업체예요. 업체 관리자에게 초대를 요청해 주세요.'
            : conflict?.code === 'place_already_linked'
              ? '고른 병원은 이미 다른 업체가 가입 신청했거나 등록했어요. 우리 병원이 맞다면 고객센터로 알려 주세요.'
              : '이미 가입한 계정이 있어요. 로그인 화면에서 계정을 찾아보세요.')
        } else if (response.status === 412) {
          setBusinessVerified(false)
          setMessage('사업자 정보 확인이 만료되었거나 변경됐어요. 다시 확인해 주세요.')
        } else if (response.status === 428) {
          setOutcome(null)
          setMessage('본인확인 시간이 만료됐어요. 다시 본인확인해 주세요.')
        } else if (response.status === 413) {
          setMessage('사업자등록증 파일이 너무 커요. 5MB 이하로 올려 주세요.')
        } else if (response.status === 400) {
          const invalid = await response.json().catch(() => null)
          setMessage(invalid?.code === 'business_document_required' ? '목록에 없는 병원은 사업자등록증을 올려 주세요.'
            : invalid?.code === 'business_document_invalid' ? '사업자등록증은 jpg, png, pdf 파일만 올릴 수 있어요.'
            : invalid?.code === 'representative_mismatch' ? '본인확인한 이름이 대표자명과 달라요. 대표자 본인 명의의 휴대폰으로 다시 본인확인해 주세요.'
              : businessSignup ? '계정과 업체 정보를 다시 확인해 주세요.' : '이메일과 비밀번호를 다시 확인해 주세요.')
        } else {
          setMessage('가입을 완료할 수 없어요. 잠시 후 다시 시도해 주세요.')
        }
      } catch {
        setMessage('가입 서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.')
      } finally {
        setRegistering(false)
      }
      return
    }

    await verifyIdentity()
  }

  if (registered) {
    return (
      <AccountLayout title={businessSignup ? '업체 등록 신청 완료' : '가입 완료'}>
        <p role="status">{businessSignup ? '업체 등록 신청이 접수됐어요. 현재 확인 중이며, 로그인하면 신청 상태를 볼 수 있어요.' : '회원 계정이 저장됐어요.'}</p>
        <nav className={styles.accountLinks} aria-label="계정 메뉴">
          <Link to="/">로그인 화면으로 돌아가기</Link>
        </nav>
      </AccountLayout>
    )
  }

  const profileFields = profile && (
    <fieldset className={`${styles.verifiedProfile} ${businessSignup ? styles.businessFullWidth : ''}`}>
      <legend>본인확인 정보</legend>
      {[
        { id: 'name', label: '이름', value: profile.name },
        { id: 'birth-date', label: '생년월일', value: profile.birthDate },
        { id: 'phone-number', label: '휴대폰 번호', value: profile.phoneNumber },
      ].map(({ id, label, value }) => (
        <div className={id === 'phone-number' ? `${styles.field} ${styles.verifiedWide}` : styles.field} key={id}>
          <label htmlFor={`verified-${id}`}>{label}</label>
          <input id={`verified-${id}`} value={value?.trim() || '제공되지 않음'} readOnly />
        </div>
      ))}
    </fieldset>
  )

  const accountFields = (
    <>
      <div className={`${styles.field} ${businessSignup ? styles.businessFullWidth : ''}`}>
        <label htmlFor="signup-email">이메일<RequiredMark /></label>
        <input
          id="signup-email"
          name="email"
          type="email"
          autoComplete={provider ? 'off' : 'username'}
          defaultValue={restored?.email ?? previewEmail}
          readOnly={Boolean(provider)}
          placeholder="name@example.com"
          required
        />
      </div>
      {!provider && (
        <>
          <PasswordField
            id="signup-password"
            name="password"
            label="비밀번호"
            markRequired
            autoComplete="new-password"
          />
          <PasswordField
            id="signup-password-confirmation"
            name="passwordConfirmation"
            label="비밀번호 확인"
            markRequired
            autoComplete="new-password"
            error={passwordMismatch ? '비밀번호가 일치하지 않아요.' : undefined}
          />
        </>
      )}
    </>
  )

  const identityDone = Boolean(outcome?.verified) && !representativeMismatch
  const identityNote = outcome?.warning ?? verifyMessage

  // 업체 등록 맨 아래 버튼: 사업자 정보 확인 → 대표자 휴대폰 본인확인 → 업체 등록 신청 순서로 바뀐다.
  const businessActions = (
    <div className={styles.businessActions}>
      {profileFields}
      <p className={identityNote ? styles.attentionHint : styles.verificationHint} role="status">
        {identityNote || (!businessVerified
          ? '사업자 정보 확인을 마치면 대표자 본인확인을 할 수 있어요.'
          : identityDone
            ? '대표자 본인확인이 완료됐어요. 업체 등록을 신청해 주세요.'
            : '대표자 본인 명의의 휴대폰으로 본인확인해야 해요.')}
      </p>
      {identityDone ? (
        <button className={styles.submit} type="submit" disabled={registering || !businessVerified}>
          {registering ? '신청 중' : '업체 등록 신청'}
        </button>
      ) : (
        <button className={styles.submit} type="button" disabled={!businessVerified || verifying}
          onClick={() => void verifyIdentity()}>
          {verifying ? '본인확인 진행 중' : profile ? '다시 본인확인' : '대표자 휴대폰으로 본인확인'}
        </button>
      )}
    </div>
  )

  return (
    <AccountLayout title={provider ? '가입 마무리' : title} variant={businessSignup ? 'business-signup' : undefined}>
      {provider && (
        <p className={styles.signupDescription}>
          {provider.name} 가입 미리보기예요. 아래 이메일은 예시입니다.
        </p>
      )}
      <form
        ref={formRef}
        className={businessSignup ? `${styles.form} ${styles.businessForm}` : styles.form}
        onSubmit={handleSubmit}
        onChange={(event) => {
          setMessage('')
          if (!provider) {
            const form = new FormData(event.currentTarget)
            const confirmation = form.get('passwordConfirmation')
            setPasswordMismatch(Boolean(confirmation) && form.get('password') !== confirmation)
          }
        }}
      >
        <RequiredNotice />
        {businessSignup ? (
          <>
            <fieldset className={styles.businessDetails}>
              <legend>1. 로그인 계정</legend>
              {accountFields}
            </fieldset>
            <BusinessFields
              category={category}
              onCategoryChange={setCategory}
              hospital={hospital}
              onHospitalChange={setHospital}
              restored={restored}
              onRestoredDiscard={() => setRestored(null)}
              verified={businessVerified}
              onVerifiedChange={(verified) => {
                setBusinessVerified(verified)
                if (verified && !outcome) setVerifyMessage('')
              }}
            />
            {businessActions}
          </>
        ) : (
          <>
            {accountFields}
            {profileFields}
            {outcome?.verified ? (
              <button className={styles.submit} type="submit" disabled={registering}>
                {registering ? '가입 중' : '가입하기'}
              </button>
            ) : (
              <>
                <p className={styles.verificationHint}>가입을 완료하려면 휴대폰으로 본인확인을 진행해 주세요.</p>
                <button className={styles.submit} type="submit" disabled={verifying}>
                  {verifying ? '본인확인 진행 중' : profile ? '다른 수단으로 본인확인' : '휴대폰으로 본인확인'}
                </button>
              </>
            )}
          </>
        )}
      </form>
      <p className={styles.message} role="status">
        {businessSignup ? message : outcome?.verified ? message || '본인확인이 완료됐어요.' : outcome?.warning ?? (message || verifyMessage)}
      </p>
      <nav className={styles.accountLinks} aria-label="계정 메뉴">
        <Link to="/signup">가입 유형 다시 선택</Link>
        <Link to="/">로그인으로 돌아가기</Link>
      </nav>
    </AccountLayout>
  )
}
