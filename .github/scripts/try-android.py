"""Opens the installed app in the emulator as a new player would: connect to the game, begin a career, use the back button."""
import re, subprocess, sys, time

APP = 'com.swamil.footballdirector'


def adb(*a, raw=False):
    out = subprocess.run(['adb', *a], capture_output=True, timeout=90).stdout
    return out if raw else out.decode('utf-8', 'replace')


def shot(name):
    open(f'shots/{name}.png', 'wb').write(adb('exec-out', 'screencap', '-p', raw=True))


def nodes():
    # A failed dump must not leave the screen before it to be read again.
    adb('shell', 'rm', '-f', '/sdcard/ui.xml')
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml')
    found = []
    for n in re.findall(r'<node [^>]*>', adb('shell', 'cat', '/sdcard/ui.xml')):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', n))
        x1, y1, x2, y2 = map(int, re.findall(r'-?\d+', a['bounds']))
        # What lies below the screen is listed too, squashed against its edge.
        if y2 - y1 < 20 or x2 - x1 < 20:
            continue
        found.append((a.get('text') or a.get('content-desc') or '', a['class'], (x1 + x2) // 2, (y1 + y2) // 2))
    return found


def wait(what, seconds=60, kind=None):
    end = time.time() + seconds
    while time.time() < end:
        for text, cls, x, y in nodes():
            if re.search(what, text) and (kind is None or kind in cls):
                return x, y
        time.sleep(2)
    shot('failed')
    print('\n'.join(l for l in adb('logcat', '-d').splitlines() if re.search('chromium|Capacitor|AndroidRuntime|' + APP, l))[-6000:])
    sys.exit(f'Not on the screen: {what}. There: {[n[0] for n in nodes() if n[0]]}')


def tap(what, seconds=60, kind=None):
    x, y = wait(what, seconds, kind)
    # While the keyboard slides away everything still moves.
    while (now := wait(what, seconds, kind)) != (x, y):
        x, y = now
    adb('shell', 'input', 'tap', str(x), str(y))
    time.sleep(1.5)


def write(kind_index, text):
    fields = [n for n in nodes() if 'EditText' in n[1]]
    adb('shell', 'input', 'tap', str(fields[kind_index][2]), str(fields[kind_index][3]))
    time.sleep(1.5)
    adb('shell', 'input', 'text', text)
    adb('shell', 'input', 'keyevent', '111')  # closes the keyboard
    time.sleep(1.5)


adb('shell', 'settings', 'put', 'global', 'hide_error_dialogs', '1')  # the emulator's own home screen is slow and complains on top of the game
adb('shell', 'settings', 'put', 'secure', 'immersive_mode_confirmations', 'confirmed')  # Android's own hint about full screen
adb('shell', 'am', 'start', '-n', f'{APP}/.MainActivity')
wait('Connect this phone', 120)
shot('1-connect')
size = re.search(rb'IHDR(....)(....)', open('shots/1-connect.png', 'rb').read(), re.S)
width, height = (int.from_bytes(size[i], 'big') for i in (1, 2))
if width <= height:
    sys.exit(f'The app must open sideways, but the screen is {width} x {height}')
write(0, '10.0.2.2')
tap('^Connect$')
tap('New career')
tap('Arsenal')
shot('2-club')
tap('^Continue')
write(0, 'Tester')
write(1, 'Austria')
for _ in range(6):
    if any('Manage Arsenal' in n[0] for n in nodes()):
        break
    adb('shell', 'input', 'swipe', str(width // 2), str(height * 3 // 4), str(width // 2), str(height // 4), '300')
    time.sleep(1)
tap('Manage Arsenal')
wait('Set the team', 120)
shot('3-home')
tap('^Tactics$')
wait('Pick best team')
shot('4-tactics')
adb('shell', 'input', 'keyevent', '4')
wait('Set the team')
adb('shell', 'am', 'force-stop', APP)
adb('shell', 'am', 'start', '-n', f'{APP}/.MainActivity')
wait('New career', 90)
wait('Tester')  # the phone remembers the game and its career
shot('5-again')
tap('Tester')
wait('Set the team')
shot('6-continued')
print('The app works on', width, 'x', height)
