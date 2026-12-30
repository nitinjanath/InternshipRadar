// One place for calling the backend. The session cookie is sent automatically by the browser.

export class ApiError extends Error {
  status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

/** Fetch JSON from the API. Throws ApiError with the server's message on any non-2xx answer. */
export async function api<T>(path: string, init: RequestInit = {}, fetchFn: typeof fetch = fetch): Promise<T> {
  const response = await fetchFn(path, {
    ...init,
    // A file upload (FormData) needs the browser to set its own multipart Content-Type.
    headers: init.body instanceof FormData ? init.headers : { 'Content-Type': 'application/json', ...(init.headers ?? {}) },
  })
  if (!response.ok) {
    throw new ApiError(response.status, await errorMessage(response))
  }
  return response.status === 204 ? (undefined as T) : ((await response.json()) as T)
}

async function errorMessage(response: Response): Promise<string> {
  try {
    const body = (await response.json()) as { error?: string; fields?: string[] }
    if (body.fields?.length) return `${body.error}: ${body.fields.join('; ')}`
    if (body.error) return body.error
  } catch {
    // not JSON
  }
  return `Request failed with HTTP ${response.status}`
}
