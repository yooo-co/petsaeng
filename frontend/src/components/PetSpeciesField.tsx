import styles from './ReservationForm.module.scss'

/**
 * 반려동물 종. 병원이 어떤 동물인지 알아야 해서 꼭 받는다.
 * 지금은 강아지만 예약받아서 강아지 하나로 고정해 둔다. 고양이 등을 열 때 선택지를 늘린다.
 */
export default function PetSpeciesField() {
  return (
    <fieldset className={styles.choices}>
      <legend>반려동물 종</legend>
      <label>
        <input type="radio" name="petSpecies" value="dog" checked readOnly />
        강아지
      </label>
      <p className={styles.speciesNote}>지금은 강아지만 예약받아요.</p>
    </fieldset>
  )
}
