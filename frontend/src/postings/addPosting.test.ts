import { describe, expect, it } from 'vitest'
import { addPosting, emptyPosting, validatePosting } from './addPosting'

describe('validatePosting', () => {
  it('needs a company, a title and a web URL', () => {
    expect(validatePosting(emptyPosting)).toEqual([
      'Company is required.',
      'Title is required.',
      'URL must start with http:// or https://.',
    ])
    expect(validatePosting({ ...emptyPosting, company: 'Acme', title: 'Intern', url: 'javascript:alert(1)' }))
      .toEqual(['URL must start with http:// or https://.'])
  })

  it('accepts a complete posting; location and description are optional', () => {
    expect(validatePosting({ ...emptyPosting, company: 'Acme', title: 'Intern', url: ' https://acme.example/j/1 ' }))
      .toEqual([])
  })
})

describe('addPosting', () => {
  it('posts trimmed fields and sends a blank location as null', async () => {
    let sent: RequestInit | undefined
    const fakeFetch = (async (_url: string, init: RequestInit) => {
      sent = init
      return new Response(JSON.stringify({ id: 7, visible: true }), { status: 201 })
    }) as unknown as typeof fetch

    const added = await addPosting(
      { company: ' Acme ', title: 'Intern ', location: '  ', url: 'https://acme.example/j/1', description: '' },
      fakeFetch,
    )

    expect(added).toEqual({ id: 7, visible: true })
    expect(sent?.method).toBe('POST')
    expect(JSON.parse(String(sent?.body))).toEqual({
      company: 'Acme', title: 'Intern', location: null, url: 'https://acme.example/j/1', description: '',
    })
  })
})
