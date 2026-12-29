import '@testing-library/jest-dom/vitest'

import { cleanup } from '@testing-library/react'
import { afterEach, beforeEach, vi } from 'vitest'

beforeEach(() => {
  // Screens then work as they do without a live connection. live.test.tsx tests the connection itself.
  vi.stubGlobal('WebSocket', undefined)
  document.cookie = 'XSRF-TOKEN=test-csrf; path=/'
})

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})
