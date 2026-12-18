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

/** 사업자등록증이 있으면 multipart로(request는 JSON 부분), 없으면 JSON으로 보낸다. */
export async function createAccount(email: string, password: string, business?: BusinessApplication,
  businessRegistration?: File) {
  if (businessRegistration) {
    const body = new FormData()
    body.append('request', new Blob([JSON.stringify({ email, password, business })], { type: 'application/json' }))
    body.append('businessRegistration', businessRegistration)
    return apiFetch('/api/signup', { method: 'POST', body })
  }
  return apiFetch('/api/signup', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password, business }),
  })
}
