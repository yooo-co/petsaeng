import { type ShareItem, shareItems } from '../api/petSharing'
import styles from './ReservationForm.module.scss'

/**
 * 업체에 보여 줄 반려동물 정보 고르기.
 * counts: 항목마다 수첩에 적힌 개수. 0이면 "없음"으로 보인다.
 */
export default function PetSharingFields({ items, onChange, counts, disabled }: {
  items: ShareItem[]
  onChange: (items: ShareItem[]) => void
  counts?: Partial<Record<ShareItem, number>>
  disabled?: boolean
}) {
  return [true, false].map((basic) => (
    <div key={String(basic)} className={styles.shareGroup}>
      <small>{basic ? '진료에 필요한 정보' : '원하면 더 보여 주기'}</small>
      <div>
        {shareItems.filter((item) => item.basic === basic).map((item) => {
          const count = counts?.[item.value]
          return (
            <label key={item.value}>
              <input type="checkbox" checked={items.includes(item.value)} disabled={disabled}
                onChange={(event) => onChange(event.target.checked
                  ? [...items, item.value] : items.filter((value) => value !== item.value))} />
              {item.label}
              {count !== undefined && <span>{count || '없음'}</span>}
            </label>
          )
        })}
      </div>
    </div>
  ))
}

/** 동의하기 전에 알아야 할 내용: 받는 곳, 쓰는 곳, 기간, 거부할 수 있음 */
export function PetSharingTerms({ businessName }: { businessName: string }) {
  return (
    <ul className={styles.shareTerms}>
      <li><b>받는 곳</b> {businessName}</li>
      <li><b>쓰는 곳</b> 이 예약의 진료와 상담</li>
      <li><b>기간</b> 확정된 때부터 방문 7일 뒤까지. 확정 전에는 이름·종·품종·나이만 보여요.</li>
      <li><b>선택</b> 동의하지 않아도 예약할 수 있고, 언제든 멈출 수 있어요.</li>
    </ul>
  )
}
