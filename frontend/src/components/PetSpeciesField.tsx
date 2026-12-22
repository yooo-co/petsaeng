import { type SpeciesChoice, otherSpecies, speciesOptions } from '../api/species'
import Select from './Select'
import styles from './ReservationForm.module.scss'

/**
 * 반려동물 종(꼭 고른다). 병원이 어떤 동물인지 미리 알 수 있게 한다.
 * only가 있으면 그 종만 고를 수 있다(보호자: 지금은 강아지만). 없으면 모든 종과 기타(직접 입력)를 고를 수 있다(업체).
 */
export default function PetSpeciesField({ value, onChange, only }: {
  value: SpeciesChoice
  onChange: (value: SpeciesChoice) => void
  only?: readonly string[]
}) {
  const options = only
    ? speciesOptions.filter((option) => only.includes(option.code))
    : [...speciesOptions, otherSpecies]
  return (
    <div className={styles.speciesRow}>
      <label className={styles.field}>
        <span>반려동물 종</span>
        <Select label="반려동물 종" placeholder="종 선택" value={value.code}
          options={options.map((option) => ({ value: option.code, label: option.label }))}
          onChange={(code) => onChange({ code, note: code === otherSpecies.code ? value.note : '' })} />
        <input className={styles.requiredMark} tabIndex={-1} aria-hidden="true" required value={value.code}
          onChange={() => {}} onInvalid={(event) => event.currentTarget.setCustomValidity('반려동물 종을 골라 주세요.')}
          onInput={(event) => event.currentTarget.setCustomValidity('')} />
      </label>
      {value.code === otherSpecies.code && (
        <label className={styles.field}>
          <span>어떤 동물인가요?</span>
          <input value={value.note} required maxLength={30} autoComplete="off" placeholder="예: 고슴도치"
            onChange={(event) => onChange({ ...value, note: event.target.value })} />
        </label>
      )}
    </div>
  )
}
