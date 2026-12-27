import type { CapacitorConfig } from '@capacitor/cli'

const config: CapacitorConfig = {
  appId: 'com.swamil.footballdirector',
  appName: 'Football Director',
  webDir: 'dist',
  backgroundColor: '#0a111d',
  // The game runs on a computer at home, which speaks plain http. With a hosted server on https, take out cleartext and allowMixedContent.
  server: { androidScheme: 'https', cleartext: true },
  android: { allowMixedContent: true },
  ios: { contentInset: 'never' },
  // A game fills the screen; a swipe from the edge brings the bars back.
  plugins: { SystemBars: { style: 'DARK', hidden: true } },
}

export default config
