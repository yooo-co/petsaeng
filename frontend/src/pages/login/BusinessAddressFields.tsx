import { useRef, useState } from 'react'
import RequiredMark from './RequiredMark'
import styles from './LoginPage.module.scss'

type PostcodeResult = {
  address: string
  roadAddress: string
  zonecode: string
}

type PostcodeWidget = new (options: {
  oncomplete: (result: PostcodeResult) => void
  width: string
  height: string
}) => { embed: (element: HTMLElement) => void }

type PostcodeWindow = Window & { kakao?: { Postcode?: PostcodeWidget } }

let postcodeScript: Promise<PostcodeWidget> | undefined

function loadPostcode() {
  const browser = window as PostcodeWindow
  const widget = browser.kakao?.Postcode
  if (widget) return Promise.resolve(widget)

  postcodeScript ??= new Promise<PostcodeWidget>((resolve, reject) => {
    const script = document.createElement('script')
    script.src = 'https://t1.kakaocdn.net/mapjsapi/bundle/postcode/prod/postcode.v2.js'
    script.async = true
    const fail = () => {
      script.remove()
      postcodeScript = undefined
      reject(new Error('주소 검색을 불러올 수 없어요.'))
    }
    script.onerror = fail
    script.onload = () => {
      const loadedWidget = browser.kakao?.Postcode
      if (loadedWidget) resolve(loadedWidget)
      else fail()
    }
    document.head.append(script)
  })
  return postcodeScript
}

/** initialAddress·initialDetail: 고른 병원 주소로 미리 채울 때. 바뀌면 부모가 key를 바꿔 다시 그린다. */
export default function BusinessAddressFields({ initialAddress = '', initialDetail = '' }: {
  initialAddress?: string
  initialDetail?: string
}) {
  const [address, setAddress] = useState(initialAddress)
  const [postcode, setPostcode] = useState('')
  const [searchMessage, setSearchMessage] = useState('')
  const dialogRef = useRef<HTMLDialogElement>(null)
  const containerRef = useRef<HTMLDivElement>(null)
  const detailRef = useRef<HTMLInputElement>(null)
  const searchVersion = useRef(0)

  async function openSearch() {
    const dialog = dialogRef.current
    const container = containerRef.current
    if (!dialog || !container) return

    const version = ++searchVersion.current
    container.replaceChildren()
    setSearchMessage('주소 검색을 불러오는 중이에요.')
    dialog.showModal()

    try {
      const Postcode = await loadPostcode()
      if (!dialog.open || version !== searchVersion.current) return
      setSearchMessage('')
      new Postcode({
        width: '100%',
        height: '100%',
        oncomplete: (result) => {
          if (!dialog.open || version !== searchVersion.current) return
          setAddress(result.address || result.roadAddress)
          setPostcode(result.zonecode)
          dialog.close()
          detailRef.current?.focus()
        },
      }).embed(container)
    } catch {
      if (version === searchVersion.current) {
        setSearchMessage('주소 검색을 불러올 수 없어요. 창을 닫고 직접 입력해 주세요.')
      }
    }
  }

  return (
    <div className={`${styles.field} ${styles.businessFullWidth}`}>
      <label htmlFor="business-address">사업장 주소 <RequiredMark /></label>
      <div className={styles.businessLookup}>
        <input id="business-address" name="businessAddress" autoComplete="address-line1"
          maxLength={165} required value={address} placeholder="도로명 또는 지번 주소"
          onChange={(event) => {
            setAddress(event.target.value)
            setPostcode('')
          }} />
        <button type="button" className={styles.submit} onClick={openSearch}>주소 찾기</button>
      </div>
      {postcode && <span className={styles.verificationHint} role="status">우편번호 {postcode}</span>}
      <label htmlFor="business-address-detail">상세주소 <span className={styles.verificationHint}>(선택)</span></label>
      <input ref={detailRef} id="business-address-detail" name="businessAddressDetail"
        autoComplete="address-line2" maxLength={84} placeholder="층, 호수 등" defaultValue={initialDetail} />

      <dialog ref={dialogRef} className={styles.addressDialog} aria-labelledby="address-search-title"
        onClose={() => containerRef.current?.replaceChildren()}>
        <header>
          <h2 id="address-search-title">주소 찾기</h2>
          <button type="button" onClick={() => dialogRef.current?.close()}>닫기</button>
        </header>
        {searchMessage && <p role="status">{searchMessage}</p>}
        <div ref={containerRef} className={styles.addressSearchFrame} />
      </dialog>
    </div>
  )
}
