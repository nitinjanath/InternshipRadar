import { useState } from 'react'
import { addPosting, emptyPosting, validatePosting, type NewPosting } from './addPosting'

/** A small form to add a posting the sources don't have. Calls onAdded after a successful save. */
export default function AddPostingForm({ onAdded, onCancel }: { onAdded: (message: string) => void; onCancel: () => void }) {
  const [form, setForm] = useState<NewPosting>(emptyPosting)
  const [problems, setProblems] = useState<string[]>([])
  const [saving, setSaving] = useState(false)

  const set = (change: Partial<NewPosting>) => setForm({ ...form, ...change })

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    const found = validatePosting(form)
    setProblems(found)
    if (found.length) return
    setSaving(true)
    try {
      const added = await addPosting(form)
      onAdded(added.visible
        ? 'Added. It shows in your list if it passes your profile filters.'
        : 'Saved, but another source already lists this job, so that copy is shown instead.')
      setForm(emptyPosting)
    } catch (err) {
      setProblems([(err as Error).message])
    } finally {
      setSaving(false)
    }
  }

  return (
    <form className="card add-posting" onSubmit={submit}>
      <h3>Add a posting by hand</h3>
      <input placeholder="Company *" value={form.company} onChange={(e) => set({ company: e.target.value })} />
      <input placeholder="Title *" value={form.title} onChange={(e) => set({ title: e.target.value })} />
      <input placeholder="Location" value={form.location} onChange={(e) => set({ location: e.target.value })} />
      <input placeholder="Posting URL * (https://…)" value={form.url} onChange={(e) => set({ url: e.target.value })} />
      <textarea placeholder="Description (paste it for better scoring)" rows={5} value={form.description}
        onChange={(e) => set({ description: e.target.value })} />
      {problems.map((p) => <p key={p} className="bad">{p}</p>)}
      <div>
        <button className="primary" type="submit" disabled={saving}>{saving ? 'Saving…' : 'Add posting'}</button>{' '}
        <button type="button" onClick={onCancel}>Cancel</button>
      </div>
    </form>
  )
}
