/**
 * 반려동물 종. 백엔드 PetSpecies.KNOWN과 같다. 종을 늘릴 때는 여기와 백엔드에 한 줄씩 더한다.
 * other(기타)는 어떤 동물인지 직접 적는다.
 * 지금 보호자는 강아지만 예약을 요청할 수 있고(guardianSpecies), 업체가 직접 넣는 예약은 모든 종을 넣을 수 있다.
 */
export const speciesOptions = [
  { code: 'dog', label: '강아지' },
  { code: 'cat', label: '고양이' },
  { code: 'rabbit', label: '토끼' },
  { code: 'small', label: '햄스터·기니피그 등' },
  { code: 'ferret', label: '페럿' },
  { code: 'bird', label: '새' },
  { code: 'reptile', label: '파충류' },
] as const

/** 보호자가 예약을 요청할 수 있는 종. 다른 종을 열 때 여기에 더한다(백엔드 PetSpecies.GUARDIAN과 같이) */
export const guardianSpecies = ['dog']

export const otherSpecies = { code: 'other', label: '기타(직접 입력)' } as const

/** 예약에 남길 종. note는 other일 때 어떤 동물인지 */
export type SpeciesChoice = { code: string; note: string }

/** 'cat' → '고양이', other는 적은 이름 */
export function speciesLabel(code: string | null | undefined, note?: string | null) {
  if (!code) return ''
  if (code === 'other') return note || '기타'
  return speciesOptions.find((option) => option.code === code)?.label ?? code
}
