import Constants from 'expo-constants'
import { registerRootComponent } from 'expo'
import * as ScreenOrientation from 'expo-screen-orientation'
import { useEffect, useRef, useState } from 'react'
import { ActivityIndicator, Pressable, StatusBar, Text, View } from 'react-native'
import { WebView } from 'react-native-webview'

/** The game runs on the computer that showed the QR code, so nobody has to type an address. EXPO_PUBLIC_GAME names another place, such as a tunnel. */
const game = process.env.EXPO_PUBLIC_GAME || `http://${(Constants.expoConfig?.hostUri ?? 'localhost').split(':')[0]}:8080`
/** Whose careers these are. The page would make up its own key, but loses it whenever a tunnel changes the game's address. */
const key = /^[0-9a-f]{64}$/.test(process.env.EXPO_PUBLIC_KEY ?? '') ? process.env.EXPO_PUBLIC_KEY : null
const remember = key ? `localStorage.setItem('CapacitorStorage.device-key', '${key}'); true` : 'true'
const fill = { position: 'absolute', top: 0, right: 0, bottom: 0, left: 0, backgroundColor: '#0a111d', alignItems: 'center', justifyContent: 'center', padding: 24, gap: 16 }

/** Shows the phone version of the game inside Expo Go, for trying it on an iPhone without installing anything of ours. */
function Game() {
  const web = useRef(null), [failed, setFailed] = useState(false)
  useEffect(() => { void ScreenOrientation.lockAsync(ScreenOrientation.OrientationLock.LANDSCAPE).catch(() => {}) }, [])
  return (
    <View style={{ flex: 1, backgroundColor: '#0a111d' }}>
      <StatusBar barStyle="light-content" hidden />
      <WebView ref={web} source={{ uri: game }} injectedJavaScriptBeforeContentLoaded={remember} style={{ flex: 1, backgroundColor: '#0a111d' }} contentInsetAdjustmentBehavior="never" automaticallyAdjustContentInsets={false} allowsBackForwardNavigationGestures bounces={false} startInLoadingState
        renderLoading={() => <View style={fill}><ActivityIndicator color="#4fd1a5" size="large" /></View>} renderError={() => <View style={fill} />} onError={() => setFailed(true)} onContentProcessDidTerminate={() => web.current?.reload()} />
      {failed && <View style={fill}>
        <Text style={{ color: '#e6ebf3', fontSize: 17, textAlign: 'center' }}>The game is not answering at {game}. Wait until its window on the computer says "Started", and use the same Wi-Fi.</Text>
        <Pressable accessibilityRole="button" onPress={() => { setFailed(false); web.current?.reload() }} style={{ backgroundColor: '#4fd1a5', paddingHorizontal: 24, paddingVertical: 14 }}><Text style={{ color: '#06231a', fontWeight: '600', fontSize: 16 }}>Try again</Text></Pressable>
      </View>}
    </View>
  )
}

registerRootComponent(Game)
