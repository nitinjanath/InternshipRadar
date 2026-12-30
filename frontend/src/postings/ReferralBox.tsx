import { useState } from 'react'
import type { ReferralDraft } from './postings'

/** The referral draft under a posting: editable here, copied with one click, never sent by the app. */
export default function ReferralBox({ draft }: { draft: ReferralDraft }) {
  const [text, setText] = useState(draft.message)
  const [copied, setCopied] = useState(false)
  const copy = () => navigator.clipboard?.writeText(text).then(() => setCopied(true))
  return (
    <div className="referral">
      <div className="referral-head">
        <strong>{draft.subject}</strong>
        <span className="hint">Fill in the [brackets], then send it yourself. Internship Radar never sends it.</span>
      </div>
      <textarea value={text} rows={10} onChange={(e) => { setText(e.target.value); setCopied(false) }} />
      <div className="row-buttons">
        <button onClick={copy}>{copied ? 'Copied' : 'Copy message'}</button>
      </div>
    </div>
  )
}
