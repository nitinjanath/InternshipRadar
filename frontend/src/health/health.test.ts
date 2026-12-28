import { describe, expect, it } from 'vitest'
import { fetchHealth, summarize, type HealthResponse, type SourceHealth } from './health'

const healthy: HealthResponse = {
  status: 'ok',
  databaseUp: true,
  checkedAt: '2026-12-28T00:00:00Z',
  sources: [],
}

function source(overrides: Partial<SourceHealth>): SourceHealth {
  return {
    id: 'x',
    name: 'x',
    enabled: true,
    lastSuccessAt: null,
    consecutiveFailures: 0,
    nextAttemptAt: null,
    stale: false,
    lastError: null,
    ...overrides,
  }
}

describe('summarize', () => {
  it('says when no sources exist yet', () => {
    expect(summarize(healthy)).toBe('All systems OK. No sources are configured yet.')
  })

  it('counts enabled sources', () => {
    const health: HealthResponse = {
      ...healthy,
      sources: [
        source({ id: 'greenhouse:a', enabled: true }),
        source({ id: 'greenhouse:b', enabled: false }),
      ],
    }
    expect(summarize(health)).toBe('All systems OK. 1 of 2 sources enabled.')
  })

  it('counts stale sources', () => {
    const health: HealthResponse = {
      ...healthy,
      sources: [source({ id: 'greenhouse:a', stale: true }), source({ id: 'greenhouse:b' })],
    }
    expect(summarize(health)).toBe('2 of 2 sources enabled. 1 stale: see the table below.')
  })

  it('reports a database problem', () => {
    expect(summarize({ ...healthy, status: 'degraded', databaseUp: false })).toMatch(/cannot reach the database/)
  })
})

describe('fetchHealth', () => {
  it('returns the parsed body on success', async () => {
    const fakeFetch = async () => new Response(JSON.stringify(healthy), { status: 200 })
    await expect(fetchHealth(fakeFetch as typeof fetch)).resolves.toEqual(healthy)
  })

  it('throws on an HTTP error', async () => {
    const fakeFetch = async () => new Response('oops', { status: 500 })
    await expect(fetchHealth(fakeFetch as typeof fetch)).rejects.toThrow('HTTP 500')
  })
})
