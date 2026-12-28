// Types and helpers for GET /api/health. Kept free of React so they are easy to unit test.

export interface SourceHealth {
  name: string
  enabled: boolean
  lastSuccessAt: string | null
  consecutiveFailures: number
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
  const enabled = health.sources.filter((s) => s.enabled).length
  return `All systems OK. ${enabled} of ${count} sources enabled.`
}
