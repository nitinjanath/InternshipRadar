// Types and helpers for GET /api/health. Kept free of React so they are easy to unit test.

export interface SourceHealth {
  id: string
  name: string
  enabled: boolean
  lastSuccessAt: string | null
  consecutiveFailures: number
  nextAttemptAt: string | null
  stale: boolean
  lastError: string | null
}

export interface HealthResponse {
  status: 'ok' | 'degraded'
  databaseUp: boolean
  checkedAt: string
  sources: SourceHealth[]
}

export async function fetchHealth(fetchFn: typeof fetch = fetch): Promise<HealthResponse> {
  const response = await fetchFn('/api/health')
  if (!response.ok) {
    throw new Error(`Health check failed with HTTP ${response.status}`)
  }
  return (await response.json()) as HealthResponse
}

/** One plain-English line for the top of the health page. */
export function summarize(health: HealthResponse): string {
  if (!health.databaseUp) {
    return 'The app is running, but it cannot reach the database.'
  }
  const count = health.sources.length
  if (count === 0) {
    return 'All systems OK. No sources are configured yet.'
  }
  const enabled = health.sources.filter((s) => s.enabled)
  const stale = enabled.filter((s) => s.stale).length
  const base = `${enabled.length} of ${count} sources enabled.`
  return stale === 0 ? `All systems OK. ${base}` : `${base} ${stale} stale: see the table below.`
}
