import { communicationRoutes, apiUrl } from '@shared/communication/config'
import type { MatchSseClient } from '@domain/simulator'
import { AuthenticationRefreshError } from '@infrastructure/api/AuthenticatedFetch'
import { parseMatch } from './MqttEventParser'

const RECONNECT_DELAY_MS = 1_000

function wait(milliseconds: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    if (signal.aborted) {
      resolve()
      return
    }
    const timer = setTimeout(() => {
      signal.removeEventListener('abort', onAbort)
      resolve()
    }, milliseconds)
    function onAbort() {
      clearTimeout(timer)
      signal.removeEventListener('abort', onAbort)
      resolve()
    }
    signal.addEventListener('abort', onAbort, { once: true })
  })
}

function dispatchData(data: string[], onMatch: (match: ReturnType<typeof parseMatch>) => void) {
  if (data.length === 0) return
  try {
    onMatch(parseMatch(data.join('\n')))
  } catch (error) {
    console.warn('Discarding malformed match SSE payload', error)
  }
}

async function consumeStream(
  body: ReadableStream<Uint8Array>,
  signal: AbortSignal,
  onMatch: (match: ReturnType<typeof parseMatch>) => void,
): Promise<void> {
  const reader = body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let data: string[] = []

  function processLine(line: string) {
    if (line === '') {
      dispatchData(data, onMatch)
      data = []
    } else if (line.startsWith('data:')) {
      data.push(line.slice(5).replace(/^ /, ''))
    } else if (line === 'data') {
      data.push('')
    }
  }

  function processBufferedLines(finalChunk = false) {
    let lineEnding = buffer.search(/[\r\n]/)
    while (lineEnding >= 0) {
      if (!finalChunk && buffer[lineEnding] === '\r' && lineEnding === buffer.length - 1) {
        return
      }
      const line = buffer.slice(0, lineEnding)
      const separatorLength = buffer[lineEnding] === '\r' && buffer[lineEnding + 1] === '\n'
        ? 2
        : 1
      processLine(line)
      buffer = buffer.slice(lineEnding + separatorLength)
      lineEnding = buffer.search(/[\r\n]/)
    }
  }

  try {
    while (!signal.aborted) {
      const { done, value } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })
      processBufferedLines()
    }
    buffer += decoder.decode()
    processBufferedLines(true)
    if (buffer.length > 0) processLine(buffer)
    dispatchData(data, onMatch)
  } finally {
    reader.releaseLock()
  }
}

export function createMatchSseClient(
  baseUrl: string,
  fetcher: typeof fetch = fetch,
): MatchSseClient {
  return {
    subscribe(tableId, onMatch, onStatus) {
      const url = apiUrl(
        baseUrl,
        `${communicationRoutes.match}${communicationRoutes.matchLive(tableId)}`,
      )
      const controller = new AbortController()
      let disposed = false

      async function connect() {
        let isFirstAttempt = true
        while (!disposed) {
          onStatus(isFirstAttempt ? 'connecting' : 'retrying')
          isFirstAttempt = false
          try {
            const response = await fetcher(url, {
              headers: { Accept: 'text/event-stream' },
              signal: controller.signal,
            })
            if (!response.ok) {
              if (response.status >= 400 && response.status < 500) {
                onStatus('error')
                return
              }
              throw new Error(`Match SSE connection failed (HTTP ${response.status})`)
            }
            if (!response.body) {
              throw new Error('Match SSE response did not contain a stream')
            }

            onStatus('connected')
            await consumeStream(response.body, controller.signal, onMatch)
            if (!disposed) onStatus('retrying')
          } catch (error) {
            if (controller.signal.aborted) return
            if (error instanceof AuthenticationRefreshError) {
              onStatus('error')
              return
            }
            console.warn('Match SSE connection failed; reconnecting', error)
            onStatus('retrying')
          }
          await wait(RECONNECT_DELAY_MS, controller.signal)
        }
      }

      void connect()
      return () => {
        disposed = true
        controller.abort()
        onStatus('disconnected')
      }
    },
  }
}
