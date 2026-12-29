// Saves the server address and token, then checks them by asking for your fill data.
const server = document.getElementById('server')
const token = document.getElementById('token')
const status = document.getElementById('status')

chrome.storage.local.get(['serverUrl', 'token']).then((s) => {
  server.value = s.serverUrl || 'http://localhost:8080'
  token.value = s.token || ''
})

document.getElementById('save').addEventListener('click', async () => {
  const url = server.value.trim().replace(/\/+$/, '') || 'http://localhost:8080'
  let origin
  try {
    origin = new URL(url).origin
  } catch {
    status.textContent = 'That address is not a valid URL.'
    return
  }
  // localhost is allowed by the manifest; a deployed server needs your one-time permission.
  if (!/^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(origin)) {
    const granted = await chrome.permissions.request({ origins: [origin + '/*'] })
    if (!granted) {
      status.textContent = 'The extension needs permission to talk to that address.'
      return
    }
  }
  await chrome.storage.local.set({ serverUrl: url, token: token.value.trim() })
  status.textContent = 'Testing…'
  chrome.runtime.sendMessage({ type: 'fill-data' }, (reply) => {
    if (!reply || reply.error) {
      status.textContent = `Saved, but the test failed: ${reply ? reply.error : 'no reply'}`
      return
    }
    const d = reply.data
    status.textContent = `Connected as ${d.email}.\nAI drafts are ${d.aiDraftsEnabled ? 'on' : 'off (no API key on the server)'}.`
  })
})
