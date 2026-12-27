import { apiError, apiFetch } from './http'
import { notebookEndpoint } from './petNotebook'

/** 몸무게 한 번. 하루에 하나만 있다 */
export type PetWeight = { id: string; petId: string; kg: number; date: string }

/** 바꾼 뒤 그 반려동물의 몸무게 전체(최근 것부터)를 돌려준다. */
async function send(path: string, method: string, data?: { kg: number; date: string }): Promise<PetWeight[]> {
  const response = await apiFetch(notebookEndpoint + path, {
    method, ...(data && { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(data) }),
  })
  if (!response.ok) throw await apiError(response, method === 'DELETE' ? '지우지 못했어요. 다시 시도해 주세요.'
    : '저장하지 못했어요. 다시 시도해 주세요.')
  return response.json()
}

/** id가 있으면 고치고, 없으면 새로 적는다(그날 적은 것이 있으면 새 값으로 바뀐다). */
export const saveWeight = (petId: string, data: { kg: number; date: string }, id?: string) =>
  id ? send(`/weights/${id}`, 'PUT', data) : send(`/pets/${petId}/weights`, 'POST', data)

export const deleteWeight = (id: string) => send(`/weights/${id}`, 'DELETE')

/** 두 몸무게의 차이. 소수 계산 오차를 없앤다 */
export const weightChange = (now: PetWeight, before: PetWeight) => Math.round((now.kg - before.kg) * 100) / 100
