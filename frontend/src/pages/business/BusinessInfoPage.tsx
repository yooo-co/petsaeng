import { Info } from 'lucide-react'
import { businessCategories } from '../../api/businessApplications'
import { formatBusinessNumber } from '../../api/businessHome'
import { useBusiness } from './businessContext'
import styles from './BusinessConsole.module.scss'

const categoryLabels = new Map<string, string>(businessCategories)

/** 가입 심사에서 확인한 업체 정보. 여기서는 보여 주기만 한다. */
export function Component() {
  const { business } = useBusiness()
  return (
    <>
      <header className={styles.pageHeader}>
        <h1>업체 정보</h1>
      </header>
      <section className={styles.panel} aria-label="업체 기본 정보">
        <dl className={styles.facts}>
          <div><dt>업체명</dt><dd>{business.name}</dd></div>
          <div><dt>업종</dt><dd>{business.categories.map((item) => categoryLabels.get(item) ?? item).join(' · ')}</dd></div>
          <div><dt>사업자등록번호</dt><dd>{formatBusinessNumber(business.businessNumber)}</dd></div>
          <div><dt>대표자</dt><dd>{business.representativeName}</dd></div>
          <div><dt>개업일</dt><dd>{business.openingDate}</dd></div>
          <div><dt>업체 전화번호</dt><dd>{business.contactPhone}</dd></div>
          <div><dt>사업장 주소</dt><dd>{business.address}</dd></div>
        </dl>
        <p className={styles.hint}>
          <Info size={15} aria-hidden="true" />
          가입 심사에서 확인한 정보라 여기서 바꿀 수 없어요. 바뀌었으면 운영팀에 알려 주세요.
        </p>
      </section>
    </>
  )
}
