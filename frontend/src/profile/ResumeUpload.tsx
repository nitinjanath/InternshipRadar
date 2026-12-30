import { useState, type DragEvent } from 'react'
import { resumeFileProblem, uploadResume, wordCount, type Profile } from './profile'

interface Props {
  text: string
  onUploaded: (profile: Profile, fileName: string) => void
  onTextChange: (text: string) => void
}

/**
 * The resume card: drop or choose a PDF, Word or text file. The server reads its text, saves it and re-ranks;
 * the file itself isn't kept. The text that was read can be checked and corrected below.
 */
export default function ResumeUpload({ text, onUploaded, onTextChange }: Props) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [fileName, setFileName] = useState<string | null>(null)
  const [dragging, setDragging] = useState(false)

  async function send(file: File | undefined) {
    if (!file) return
    const problem = resumeFileProblem(file)
    if (problem) return setError(problem)
    setBusy(true)
    setError(null)
    try {
      onUploaded(await uploadResume(file), file.name)
      setFileName(file.name)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  function drop(e: DragEvent) {
    e.preventDefault()
    setDragging(false)
    send(e.dataTransfer.files[0])
  }

  const hasResume = text.trim().length > 0
  return (
    <>
      {hasResume && (
        <div className="resume-on-file">
          <span className="check" aria-hidden>✓</span>
          <div>
            <strong>{fileName ?? 'Resume on file'}</strong>
            <span className="muted">{wordCount(text).toLocaleString()} words read. Technical terms in it count as skills.</span>
          </div>
        </div>
      )}
      <label
        className={`dropzone${dragging ? ' dragging' : ''}${hasResume ? ' compact' : ''}${busy ? ' busy' : ''}`}
        onDragOver={(e) => (e.preventDefault(), setDragging(true))}
        onDragLeave={() => setDragging(false)}
        onDrop={drop}
      >
        <input type="file" accept=".pdf,.docx,.txt,application/pdf" disabled={busy}
          onChange={(e) => (send(e.target.files?.[0]), (e.target.value = ''))} />
        {busy ? (
          <><strong>Reading your resume…</strong><span className="hint">Then re-ranking every posting for you; this takes a few seconds.</span></>
        ) : (
          <>
            <strong>{hasResume ? 'Upload a new version' : 'Upload your resume'}</strong>
            <span>Drop the file here or <u>choose a file</u></span>
            <span className="hint">PDF, Word (.docx) or .txt, up to 5 MB. Only the text is kept, never the file.</span>
          </>
        )}
      </label>
      {error && <p className="error-box">{error}</p>}
      {hasResume && (
        <details className="resume-text">
          <summary>Check the text we read</summary>
          <p className="hint">Fix anything that came out wrong, then press Save profile.</p>
          <textarea value={text} onChange={(e) => onTextChange(e.target.value)} maxLength={50000} />
        </details>
      )}
    </>
  )
}
