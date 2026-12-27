import { App } from '@capacitor/app'

/** Android's back gesture first closes what is open, then goes back, and leaves the app from the start screen. */
export function followBackButton() {
  void App.addListener('backButton', ({ canGoBack }) => {
    const open = document.querySelector('[role="dialog"], [role="menu"], [role="listbox"]')
    if (open) (document.activeElement && open.contains(document.activeElement) ? document.activeElement : open).dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', bubbles: true, cancelable: true }))
    else if (location.pathname === '/' || !canGoBack) void App.exitApp()
    else window.history.back()
  })
}
