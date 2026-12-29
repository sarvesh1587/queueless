import '@/styles/index.css'

import { QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { createBrowserRouter } from 'react-router'
import { RouterProvider } from 'react-router/dom'
import { Toaster } from 'sonner'

import { createQueryClient } from '@/app/queryClient'
import { routes } from '@/app/routes'

const root = document.getElementById('root')
if (!root) throw new Error('index.html has no #root element')

createRoot(root).render(
  <StrictMode>
    <QueryClientProvider client={createQueryClient()}>
      <RouterProvider router={createBrowserRouter(routes)} />
      {/* At the top, away from the token menus and the phone navigation. */}
      <Toaster position="top-center" style={{ fontFamily: 'inherit' }} />
    </QueryClientProvider>
  </StrictMode>,
)
