// Internship Radar autofill: runs on application pages. Adds a small panel that
//  1. fills the fields it recognises from your Internship Radar details, and
//  2. lists the open-ended questions, each with a "Draft" button that asks Claude for a first draft.
// It never submits the form and never clicks the page's buttons: you review everything and press Submit.
(function () {
  'use strict'
  if (window.__radarAutofill) return // already added (the toolbar button can inject it a second time)
  window.__radarAutofill = true

  const F = self.RadarFields
  const FILLED_STYLE = '2px solid #0f766e'
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

  // ---------- Talking to the extension's background worker (which holds the token) ----------

  function ask(message) {
    return new Promise((resolve, reject) => {
      chrome.runtime.sendMessage(message, (reply) => {
        if (chrome.runtime.lastError) return reject(new Error(chrome.runtime.lastError.message))
        if (!reply || reply.error) return reject(new Error(reply ? reply.error : 'No reply from the extension'))
        resolve(reply.data)
      })
    })
  }

  // ---------- Reading the page ----------

  function visible(el) {
    return el.offsetParent !== null || el.getClientRects().length > 0
  }

  /** The question text for a field, trying the ways real forms label things. */
  function labelOf(el) {
    const byIds = (ids) => ids.split(/\s+/).map((id) => document.getElementById(id)?.textContent || '').join(' ')
    if (el.getAttribute('aria-labelledby')) {
      const t = byIds(el.getAttribute('aria-labelledby'))
      if (t.trim()) return t
    }
    if (el.getAttribute('aria-label')) return el.getAttribute('aria-label')
    if (el.id) {
      const l = document.querySelector(`label[for="${CSS.escape(el.id)}"]`)
      if (l) return l.textContent
    }
    const wrapping = el.closest('label')
    if (wrapping && el.type !== 'radio' && el.type !== 'checkbox') return wrapping.textContent
    // Lever: the question text sits in .application-label, beside the answer's own wrapper.
    const leverLabel = el.closest('.application-question')?.querySelector('.application-label')
    if (leverLabel) return leverLabel.textContent
    const legend = el.closest('fieldset')?.querySelector('legend')
    if (legend) return legend.textContent
    return el.getAttribute('placeholder') || ''
  }

  /** The text of one radio choice ("Yes", "No, I do not"), not the question it belongs to. */
  function choiceText(radio) {
    const own = radio.closest('label') || (radio.id && document.querySelector(`label[for="${CSS.escape(radio.id)}"]`))
    return (own && own.textContent.trim()) || radio.value
  }

  /** Every question on the page, once each: text fields, dropdowns, Greenhouse comboboxes and radio groups. */
  function scan() {
    const fields = []
    const seenRadioGroups = new Set()
    const els = document.querySelectorAll(
      'input:not([type=hidden]):not([type=file]):not([type=submit]):not([type=button]):not([type=checkbox]), textarea, select')
    for (const el of els) {
      // Sites often hide the real radio button and draw their own, so for radios the label must be visible.
      const shown = el.type === 'radio' ? visible(el.closest('label') || el) : visible(el)
      if (el.disabled || el.readOnly || !shown || el.closest('#radar-autofill-host')) continue
      if (el.type === 'radio') {
        const group = el.name || el.id
        if (seenRadioGroups.has(group)) continue
        seenRadioGroups.add(group)
        const radios = [...document.querySelectorAll(`input[type=radio][name="${CSS.escape(el.name)}"]`)]
        fields.push({ kind: 'radio', el, radios, label: labelOf(el) })
        continue
      }
      const kind = el.getAttribute('role') === 'combobox' ? 'combobox'
        : el.tagName === 'SELECT' ? 'select'
          : el.tagName === 'TEXTAREA' ? 'textarea' : 'text'
      fields.push({ kind, el, label: labelOf(el) })
    }
    for (const f of fields) f.key = F.classify(f.label, f.el.name, f.el.id)
    return fields
  }

  // ---------- Filling ----------

  /** Set a value the way typing would, so React-based forms (like Greenhouse's) notice the change. */
  function setValue(el, value) {
    const proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype
      : el.tagName === 'SELECT' ? HTMLSelectElement.prototype : HTMLInputElement.prototype
    Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, value)
    el.dispatchEvent(new Event('input', { bubbles: true }))
    el.dispatchEvent(new Event('change', { bubbles: true }))
  }

  function mark(el) {
    el.style.outline = FILLED_STYLE
    el.style.outlineOffset = '1px'
  }

  /** A full mouse press, like a real click. Greenhouse's dropdowns ignore a lone mousedown or key press. */
  function press(el) {
    for (const type of ['pointerdown', 'mousedown', 'pointerup', 'mouseup', 'click']) {
      const Event = type.startsWith('pointer') ? PointerEvent : MouseEvent
      el.dispatchEvent(new Event(type, {
        bubbles: true, cancelable: true, view: window, button: 0,
        buttons: type.endsWith('down') ? 1 : 0, pointerType: 'mouse', isPrimary: true,
      }))
    }
  }

  /**
   * Greenhouse's dropdowns: open the menu and press the matching option. For a search box (like the city
   * field) type the value first and take the first suggestion. Returns true on success.
   */
  async function chooseInCombobox(input, value, isSearch) {
    if (comboboxHasValue(input)) return false
    press(input.closest('.select__control') || input)
    if (isSearch) setValue(input, String(value))
    const findOptions = () => [...document.querySelectorAll(`[id^="react-select-${CSS.escape(input.id)}-option"]`)]
    let options = []
    for (let i = 0; i < 15 && options.length === 0; i++) { // search suggestions can take a moment
      await sleep(150)
      options = findOptions()
    }
    const index = isSearch ? (options.length ? 0 : -1) : F.pickOption(options.map((o) => o.textContent), value)
    if (index === -1) {
      if (isSearch) setValue(input, '') // don't leave half-typed text behind
      input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true }))
      input.blur()
      return false
    }
    press(options[index])
    await sleep(100)
    return comboboxHasValue(input)
  }

  function comboboxHasValue(input) {
    const control = input.closest('.select__control')
    return Boolean(control && control.querySelector('[class*="single-value"], [class*="multi-value"]'))
  }

  /** Fill one field. Fields that already have something in them are never overwritten. */
  async function fill(field, value) {
    const el = field.el
    if (field.kind === 'text' || field.kind === 'textarea') {
      if (typeof value !== 'string' || el.value.trim()) return false
      setValue(el, value)
      mark(el)
      return true
    }
    if (field.kind === 'select') {
      if (el.selectedIndex > 0 && el.value) return false
      const i = F.pickOption([...el.options].map((o) => o.textContent), value)
      if (i <= -1) return false
      setValue(el, el.options[i].value)
      mark(el)
      return true
    }
    if (field.kind === 'radio') {
      if (field.radios.some((r) => r.checked)) return false
      const i = F.pickOption(field.radios.map(choiceText), value)
      if (i === -1) return false
      field.radios[i].click()
      mark(field.radios[i].closest('label') || field.radios[i])
      return true
    }
    if (field.kind === 'combobox') {
      const ok = await chooseInCombobox(el, value, field.key === 'city')
      if (ok) mark(el.closest('.select__control') || el)
      return ok
    }
    return false
  }

  // ---------- Page facts for drafts ----------

  function jobFacts() {
    const text = (sel) => document.querySelector(sel)?.textContent?.trim() || ''
    // Lever titles its pages "Company - Job title"; Greenhouse has an h1 and says "at Company" in the title.
    const lever = location.hostname === 'jobs.lever.co' ? document.title.split(' - ') : []
    const jobTitle = lever.length > 1 ? lever.slice(1).join(' - ') : text('.job__title h1, .posting-headline h2') || text('h1')
    const company = lever.length > 1 ? lever[0]
      : document.querySelector('meta[property="og:site_name"]')?.content
        || (document.title.match(/ at ([^|–]+)/) || [])[1]
        || location.pathname.split('/').filter(Boolean)[0] || ''
    const description = (document.querySelector('.job__description, [data-qa="job-description"], .posting-page .section-wrapper')
      || document.body).innerText.slice(0, 15000)
    return { jobTitle: jobTitle.slice(0, 300), company: company.trim().slice(0, 200), jobDescription: description }
  }

  // ---------- The panel (in a shadow root, so the page's styles can't touch it) ----------

  const host = document.createElement('div')
  host.id = 'radar-autofill-host'
  host.style.cssText = 'position:fixed;right:16px;bottom:16px;z-index:2147483647'
  const shadow = host.attachShadow({ mode: 'open' })
  shadow.innerHTML = `
    <style>
      .panel { width: 300px; max-height: 70vh; overflow: auto; font: 13px/1.45 system-ui, sans-serif; color: #1c2430;
               background: #fff; border: 1px solid #e3e7ec; border-radius: 12px; box-shadow: 0 8px 24px rgba(16,24,40,.16); }
      header { display: flex; align-items: center; justify-content: space-between; padding: 10px 12px;
               border-bottom: 1px solid #e3e7ec; font-weight: 700; }
      header button { border: none; background: none; cursor: pointer; color: #667085; font-size: 16px; }
      .body { padding: 10px 12px; display: flex; flex-direction: column; gap: 8px; }
      button.main { background: #0f766e; color: #fff; border: none; border-radius: 8px; padding: 8px; font-weight: 600; cursor: pointer; }
      button.main:disabled { opacity: .6; cursor: default; }
      .status { color: #475467; white-space: pre-line; }
      .q { display: flex; gap: 6px; align-items: flex-start; border-top: 1px solid #f0f2f5; padding-top: 6px; }
      .q span { flex: 1; }
      .q button { border: 1px solid #b5ded9; background: #e6f4f2; color: #115e59; border-radius: 6px; padding: 2px 8px; cursor: pointer; font-weight: 600; }
      .q button:disabled { opacity: .6; cursor: default; }
      .note { color: #667085; font-size: 12px; }
      .collapsed .body { display: none; }
      .collapsed { width: auto; }
    </style>
    <div class="panel">
      <header><span>Internship Radar</span><button class="toggle" title="Minimise">–</button></header>
      <div class="body">
        <button class="main fill">Fill my details</button>
        <div class="status">Fills what it recognises. Fields you've typed in are left alone.</div>
        <div class="questions"></div>
        <div class="note">Nothing is submitted for you. Review every field, attach your resume, then press Submit yourself.</div>
      </div>
    </div>`
  // Show the panel only where there's an application form: at least two fields we recognise. Pages that
  // build their form late get a few more looks. The toolbar button (window.__radarForce) shows it anyway.
  ;(async () => {
    for (let i = 0; i < 6; i++) {
      if (window.__radarForce || scan().filter((f) => f.key).length >= 2) {
        document.documentElement.appendChild(host)
        return
      }
      await sleep(1000)
    }
  })()

  const $ = (sel) => shadow.querySelector(sel)
  const status = (text) => { $('.status').textContent = text }
  $('.toggle').addEventListener('click', () => $('.panel').classList.toggle('collapsed'))

  $('.fill').addEventListener('click', async () => {
    const button = $('.fill')
    button.disabled = true
    status('Filling…')
    try {
      const data = await ask({ type: 'fill-data' })
      const fields = scan()
      let filled = 0
      const missing = []
      for (const field of fields) {
        if (!field.key) continue
        const value = F.valueFor(field.key, data)
        if (value === null) { missing.push(F.cleanLabel(field.label) || field.key); continue }
        if (await fill(field, value)) filled++
      }
      status(`Filled ${filled} field${filled === 1 ? '' : 's'} (outlined in green).`
        + (missing.length ? `\nNot in your details yet: ${missing.slice(0, 4).join('; ')}${missing.length > 4 ? '…' : ''}` : ''))
      showQuestions(fields, data.aiDraftsEnabled)
    } catch (e) {
      status(e.message)
    } finally {
      button.disabled = false
    }
  })

  /** Open-ended questions (textareas we couldn't match to a detail), each with a Draft button. */
  function showQuestions(fields, aiOn) {
    const box = $('.questions')
    box.textContent = ''
    const questions = fields.filter((f) => f.kind === 'textarea' && !f.key && !F.isSensitive(f.label) && F.cleanLabel(f.label))
    if (!questions.length) return
    const heading = document.createElement('div')
    heading.innerHTML = '<strong>Written questions</strong>'
    box.appendChild(heading)
    if (!aiOn) {
      const off = document.createElement('div')
      off.className = 'note'
      off.textContent = 'AI drafts are off. Set ANTHROPIC_API_KEY for the Internship Radar server to switch them on.'
      box.appendChild(off)
    }
    for (const q of questions) {
      const row = document.createElement('div')
      row.className = 'q'
      const text = document.createElement('span')
      const label = F.cleanLabel(q.label)
      text.textContent = label.length > 90 ? label.slice(0, 90) + '…' : label
      const button = document.createElement('button')
      button.textContent = 'Draft'
      button.disabled = !aiOn
      button.addEventListener('click', () => draft(q.el, label, button))
      row.append(text, button)
      box.appendChild(row)
    }
  }

  async function draft(textarea, question, button) {
    if (textarea.value.trim() && !confirm('Replace what is in this box with an AI draft?')) return
    button.disabled = true
    button.textContent = 'Drafting…'
    try {
      const { draft } = await ask({ type: 'draft', body: { question, ...jobFacts() } })
      setValue(textarea, draft)
      mark(textarea)
      textarea.scrollIntoView({ block: 'center', behavior: 'smooth' })
      status('Draft added. Read it and make it yours before submitting.')
    } catch (e) {
      status(e.message)
    } finally {
      button.disabled = false
      button.textContent = 'Draft'
    }
  }
})()
