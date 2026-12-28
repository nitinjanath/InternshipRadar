import { useEffect, useState } from 'react'
import { fetchPostings, pageCount, timeAgo, type PostingPage } from './postings'

const PAGE_SIZE = 50

export default function PostingsPage() {
  const [page, setPage] = useState(0)
  const [internshipsOnly, setInternshipsOnly] = useState(true)
  const [data, setData] = useState<PostingPage | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    fetchPostings(page, PAGE_SIZE, internshipsOnly)
      .then((d) => !cancelled && (setData(d), setError(null)))
      .catch((e: Error) => !cancelled && setError(e.message))
    return () => {
      cancelled = true
    }
  }, [page, internshipsOnly])

  const toggle = (
    <label className="toggle">
      <input
        type="checkbox"
        checked={!internshipsOnly}
        onChange={(e) => {
          setInternshipsOnly(!e.target.checked)
          setPage(0)
        }}
      />{' '}
      Show all jobs, not just internships
    </label>
  )

  if (error) return <p className="bad">{error}</p>
  if (!data) return <p>Loading…</p>
  if (data.total === 0) {
    return (
      <>
        {toggle}
        <p>No open postings yet. The first fetch runs a few seconds after the app starts; check the Health tab.</p>
      </>
    )
  }

  const pages = pageCount(data)
  return (
    <>
      {toggle}
      <p className="muted">
        {data.total.toLocaleString()} open {internshipsOnly ? 'internships' : 'jobs'}, newest first. Ranking comes
        in a later slice.
      </p>
      <table>
        <thead>
          <tr>
            <th>Title</th>
            <th>Company</th>
            <th>Location</th>
            <th>Posted</th>
          </tr>
        </thead>
        <tbody>
          {data.items.map((p) => (
            <tr key={p.id}>
              <td>
                {p.url ? <a href={p.url} target="_blank" rel="noreferrer">{p.title}</a> : p.title}
                {!internshipsOnly && p.internship && <span className="tag">internship</span>}
              </td>
              <td>{p.company}</td>
              <td>{p.location ?? '—'}</td>
              <td title={`First seen ${timeAgo(p.firstSeenAt)} via ${p.source}`}>
                {timeAgo(p.postedAt ?? p.firstSeenAt)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <nav className="pager">
        <button disabled={page === 0} onClick={() => setPage(page - 1)}>← Newer</button>
        <span>Page {page + 1} of {pages}</span>
        <button disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>Older →</button>
      </nav>
    </>
  )
}
