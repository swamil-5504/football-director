import './index.css'

import { QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router'

import { App } from '@/App'
import { Toaster } from '@/components/ui/sonner'
import { queryClient } from '@/lib/api'
import { followBackButton } from '@/lib/app'
import { native, prepare } from '@/lib/server'

if (native) followBackButton()
await prepare()
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <BrowserRouter><App /></BrowserRouter>
      <Toaster theme="dark" position={matchMedia('(max-width: 767px)').matches ? 'top-center' : 'bottom-right'} mobileOffset={{ top: 'calc(env(safe-area-inset-top) + 64px)' }} />
    </QueryClientProvider>
  </StrictMode>,
)
