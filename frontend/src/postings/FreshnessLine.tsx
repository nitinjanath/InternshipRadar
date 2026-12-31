import { useEffect, useState } from 'react'
import { fetchFreshness, timeAgo, type Freshness } from './postings'

/**
 * "Checked for new postings 12 min ago · 84 posted in the last day · 610 this week".
 * Shows that the list keeps updating on its own (every source is read every 30 minutes).
 */
export default function FreshnessLine() {
  const [fresh, setFresh] = useState<Freshness | null>(null)

  useEffect(() => {
    fetchFreshness().then(setFresh, () => setFresh(null))
  }, [])

  if (!fresh) return null
  return (
    <p className="freshness" title="Every source is checked for new postings every 30 minutes.">
      <span className="dot" aria-hidden="true" />
      {fresh.lastCheckedAt ? `Checked for new postings ${timeAgo(fresh.lastCheckedAt)}` : 'Waiting for the first check'}
      {' · '}<strong>{fresh.postedLastDay.toLocaleString()}</strong> posted in the last day
      {' · '}<strong>{fresh.postedLastWeek.toLocaleString()}</strong> this week
    </p>
  )
}
