import React from 'react'
import ReactDOM from 'react-dom/client'
import App from './App'
import '@fontsource-variable/inter'
import './stil.css'

// Auf dem Mac sitzen die Fenster-Knöpfe links
if (navigator.userAgent.includes('Mac OS X')) {
  document.documentElement.classList.add('mac')
}

ReactDOM.createRoot(document.getElementById('root') as HTMLElement).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
)
