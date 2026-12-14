export async function checkHealth(signal: AbortSignal): Promise<boolean> {
  const response = await fetch('/api/health', { signal })

  if (!response.ok) {
    throw new Error('API request failed')
  }

  const health = await response.json()
  return health.status === 'ok'
}
