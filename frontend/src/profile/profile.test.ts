import { describe, expect, it } from 'vitest'
import { joinList, MAX_RESUME_BYTES, parseYear, resumeFileProblem, splitList, uploadResume, wordCount } from './profile'

describe('splitList', () => {
  it('splits on commas and new lines and drops blanks', () => {
    expect(splitList('Java, Python\nSQL,, \n')).toEqual(['Java', 'Python', 'SQL'])
    expect(splitList('')).toEqual([])
  })

  it('round-trips with joinList', () => {
    expect(splitList(joinList(['New York', 'Remote']))).toEqual(['New York', 'Remote'])
  })
})

describe('parseYear', () => {
  it('returns null for empty or invalid input', () => {
    expect(parseYear('2029')).toBe(2029)
    expect(parseYear('')).toBeNull()
    expect(parseYear('soon')).toBeNull()
  })
})

describe('resume files', () => {
  it('accepts PDF, Word and text files up to 5 MB', () => {
    expect(resumeFileProblem({ name: 'Resume.PDF', size: 200_000 })).toBeNull()
    expect(resumeFileProblem({ name: 'cv.docx', size: 1 })).toBeNull()
    expect(resumeFileProblem({ name: 'cv.txt', size: MAX_RESUME_BYTES })).toBeNull()
  })

  it('explains what it does not accept', () => {
    expect(resumeFileProblem({ name: 'cv.doc', size: 1 })).toContain('.docx or PDF')
    expect(resumeFileProblem({ name: 'me.png', size: 1 })).toContain('PDF, Word (.docx) or .txt')
    expect(resumeFileProblem({ name: 'cv.pdf', size: MAX_RESUME_BYTES + 1 })).toContain('too large')
  })

  it('uploads as a form, letting the browser set the multipart header', async () => {
    let seen: RequestInit | undefined
    const fakeFetch = async (_url: string, init?: RequestInit) => {
      seen = init
      return new Response(JSON.stringify({ resumeText: 'Java' }), { status: 200 })
    }
    const file = new File(['%PDF'], 'cv.pdf')
    const profile = await uploadResume(file, fakeFetch as typeof fetch)
    expect(profile.resumeText).toBe('Java')
    expect(seen?.method).toBe('POST')
    expect(seen?.body).toBeInstanceOf(FormData)
    expect((seen?.body as FormData).get('file')).toBeInstanceOf(File)
    expect(seen?.headers).toBeUndefined()
  })

  it('counts words', () => expect(wordCount('  Java,  SQL\nReact ')).toBe(3))
})
