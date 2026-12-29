// Internship Radar autofill: background worker. It keeps the server address and token (in chrome.storage.local)
// and is the only part that calls the Internship Radar API, so job sites never see your token.

const DEFAULT_SERVER = 'http://localhost:8080'

async function settings() {
  const { serverUrl, token } = await chrome.storage.local.get(['serverUrl', 'token'])
  return { serverUrl: (serverUrl || DEFAULT_SERVER).replace(/\/+$/, ''), token: token || '' }
}

async function callApi(path, options = {}) {
  const { serverUrl, token } = await settings()
  if (!token) throw new Error('Not connected yet. Open the extension options and paste your token from the Autofill page.')
  let response
  try {
    response = await fetch(serverUrl + path, {
      ...options,
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    })
  } catch {
    throw new Error(`Can't reach Internship Radar at ${serverUrl}. Is it running?`)
  }
  const body = await response.json().catch(() => ({}))
  if (response.status === 401) throw new Error('Your token was not accepted. Make a new one on the Autofill page.')
  if (!response.ok) throw new Error(body.error || `Internship Radar answered HTTP ${response.status}`)
  return body
}

chrome.runtime.onMessage.addListener((message, _sender, reply) => {
  const work = message.type === 'fill-data' ? callApi('/api/autofill/extension/fill-data')
    : message.type === 'draft' ? callApi('/api/autofill/extension/draft', { method: 'POST', body: JSON.stringify(message.body) })
      : Promise.reject(new Error('Unknown request'))
  work.then((data) => reply({ data }), (e) => reply({ error: e.message }))
  return true // the reply comes later
})

// Clicking the toolbar button adds the panel to any page, for application forms on sites not listed in the manifest.
chrome.action.onClicked.addListener(async (tab) => {
  if (!tab.id) return
  await chrome.scripting.executeScript({ target: { tabId: tab.id }, func: () => { window.__radarForce = true } })
  await chrome.scripting.executeScript({ target: { tabId: tab.id }, files: ['fields.js', 'content.js'] })
})
