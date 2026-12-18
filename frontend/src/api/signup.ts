import { apiFetch } from './http'
export type BusinessApplication = {
  businessNumber: string
  name: string
  representativeName: string
  openingDate: string
  contactPhone: string
  address: string
  categories: string[]
  /** 동물병원이 공공데이터 목록에서 고른 자기 병원. 목록에 없으면 null */
  placeId: string | null
}

export async function createAccount(email: string, password: string, business?: BusinessApplication) {
  return apiFetch('/api/signup', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password, business }),
  })
}
