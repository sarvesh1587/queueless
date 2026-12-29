import '@testing-library/jest-dom/vitest'

import { cleanup } from '@testing-library/react'
import { afterEach, beforeEach, vi } from 'vitest'

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=test-csrf; path=/'
})

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})
