import { RouterProvider } from 'react-router-dom'
import { AuthProvider } from './auth/AuthContext'
import { ToastProvider } from './components/ui/Toast'
import { router } from './routes'
import { InstallPrompt, OfflineBanner } from './pwa/PwaStatus'

function App() {
  return (
    <ToastProvider>
      <AuthProvider>
        <OfflineBanner />
        <InstallPrompt />
        <RouterProvider router={router} />
      </AuthProvider>
    </ToastProvider>
  )
}

export default App
