import { apiError, apiFetch } from './http'
import { notebookEndpoint } from './petNotebook'

/** AI 답의 근거가 된 수첩 자료 */
type QuestionSource = {
  id: string
  kind: 'record' | 'schedule' | 'reservation' | 'care-note' | 'weight'
  /** "2026-11-03". 특이사항은 null */
  date: string | null
  /** 분류(진료, 예방접종 등). 특이사항은 알레르기, 질병·약 등 */
  label: string
  title: string
}

/** found가 false면 answer는 기록에서 찾지 못했다는 안내다 */
export type QuestionAnswer = { answer: string; found: boolean; sources: QuestionSource[] }

/** 반려동물의 수첩 기록에 대해 AI에게 묻는다. 서버가 권한을 먼저 확인하고 그 반려동물의 기록만 넘긴다. */
export async function askAboutPet(petId: string, question: string): Promise<QuestionAnswer> {
  const response = await apiFetch(`${notebookEndpoint}/pets/${petId}/questions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ question }),
  })
  if (!response.ok) throw await apiError(response, 'AI가 지금 답하지 못했어요. 잠시 후 다시 물어봐 주세요.')
  return response.json()
}
