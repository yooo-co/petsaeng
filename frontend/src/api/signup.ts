export type BusinessApplication = {
  businessNumber: string
  name: string
  representativeName: string
  openingDate: string
  contactPhone: string
  address: string
  categories: string[]
}

export async function createAccount(email: string, password: string, business?: BusinessApplication) {
  return fetch('/api/signup', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password, business }),
  })
}
