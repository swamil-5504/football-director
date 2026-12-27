# Android and iOS

There is one interface. `frontend` is what the desktop shows in the browser, and [Capacitor](https://capacitorjs.com) puts the same screens inside a native Android and a native iOS app. A change to the game reaches all three versions; only screens narrower than 768 pixels, and touch screens held sideways that are lower than 500, get the phone's navigation and layouts. The apps always run sideways.

The apps contain the screens, not the game. Careers, matches and the football world stay in the Java server and its database, so a phone needs a server it can reach. For now that is the computer at home; later it is a hosted one.

```
desktop browser ─┐
Android app ─────┼── REST ──> game server (Java) ──> PostgreSQL
iOS app ─────────┘
```

## Play on a phone

1. On the computer run `friends.ps1`. It prints the address for phones.
2. Phone and computer must use the same Wi-Fi. Never do this on a public one.
3. Open the app, type the address (`192.168.1.20` is enough) and press Connect.

Careers begun on a phone belong to that phone. They can also be opened on the computer that runs the game, but a career begun on the computer does not show up on a phone. Friends' careers are joined with a code, as in the browser. Deleting the app or its data deletes the phone's key and with it the way to its careers.

## Get the apps

**Android.** `powershell -ExecutionPolicy Bypass -File .\phone-apps.ps1` builds `builds\FootballDirector.apk`. Send the file to the phone, open it and allow installing from that source.

**iOS.** Apple only lets apps be built on a Mac and only runs signed ones. GitHub builds `FootballDirector.ipa` after every push to main: *Actions*, *Phone apps*, the newest run, *Artifacts*. To install it from Windows:

1. Install [Sideloadly](https://sideloadly.io), and iTunes and iCloud from Apple's website rather than the Microsoft Store.
2. Connect the iPhone by cable, drag the `.ipa` into Sideloadly, sign in with an Apple ID and press Start.
3. On the iPhone, turn on *Settings, Privacy & Security, Developer Mode*, and trust the Apple ID under *General, VPN & Device Management*.

With a free Apple ID the app stops after seven days and has to be installed again the same way. A paid developer account (99 dollars a year) allows TestFlight, which has no such limit.

**iPhone with Expo Go.** The quickest way to try the game: install *Expo Go* from the App Store, run `powershell -ExecutionPolicy Bypass -File .\expo-go.ps1` on the computer and scan the code with the iPhone's camera. It starts the game too. `expo-go` only holds a window onto the game's own phone screens, so it always shows the newest ones. When Expo Go moves to a newer SDK, run `npx expo install expo@latest --fix` in that folder.

**iPhone without installing.** Open the address from `friends.ps1` in Safari, then *Share*, *Add to Home Screen*. It is the same phone interface.

## The signing key

Android accepts an update only if it is signed with the same key. The key is in `frontend/android/release.keystore`, its password in `keystore.properties` beside it. Git ignores both. **Keep a copy of them somewhere safe**; without them nobody can update an installed app.

GitHub signs its Android builds too once the repository has the secrets `ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD`. Until then it builds a test version that cannot replace a signed one.

## How it works

| Part | Where |
|---|---|
| Server address and the phone's key | `frontend/src/lib/server.ts` |
| First screen, asks for the address | `frontend/src/features/Connect.tsx` |
| Phone navigation | `frontend/src/layouts/PhoneFrame.tsx` |
| The tabs that long pages turn into | `frontend/src/lib/sections.tsx` |
| Android's back gesture | `frontend/src/lib/app.ts` |
| Who may ask for what | `WebConfig.Doorkeeper`, tested in `PhoneIntegrationTest` |

Each phone makes up a random 256-bit key and sends it as `X-Device-Key`. The server stores only a hash of it, a different one for every career.

## What GitHub checks

*Server tests* runs every test of the server, spread over several machines. *Phone apps* tests the screens, builds both apps, and opens the Android app in an emulator against the real game: connect, begin a career, look at the tactics, go back, restart. Its screenshots are under *Artifacts*. The iOS app is only built, not opened.

## Before the public release

- A hosted server on https. Put its address into the build as `VITE_SERVER`; then nobody types one. Afterwards remove `cleartext` and `allowMixedContent` from `capacitor.config.ts` and `NSAllowsArbitraryLoads` from `Info.plist`.
- Real accounts. A key that lives on one phone is lost with the phone.
- Limits per player. Each career takes up tens of megabytes or more, and a simulated season keeps a processor busy for minutes.
- The rights to club names, badges and players' names and photographs. App stores ask for them.
