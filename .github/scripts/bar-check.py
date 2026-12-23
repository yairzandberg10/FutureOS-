# Temporary: screenshot the status bar over a few apps and print it into the log.
import base64, struct, subprocess, sys, time, zlib

def adb(*a):
    return subprocess.run(['adb', *a], capture_output=True, check=False).stdout

def shot():
    raw = adb('exec-out', 'screencap')
    w, h = struct.unpack_from('<II', raw, 0)
    off = len(raw) - w * h * 4
    return w, h, raw[off:]

def png(w, h, rgb):
    def chunk(t, d):
        return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    rows = b''.join(b'\0' + rgb[y * w * 3:(y + 1) * w * 3] for y in range(h))
    return b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(rows, 9)) + chunk(b'IEND', b'')

service = 'com.future.futureui/com.future.futureui.statusbar.service.StatusBarAccessibilityService'
adb('shell', 'appops', 'set', 'com.future.futureui', 'SYSTEM_ALERT_WINDOW', 'allow')
adb('shell', 'settings', 'put', 'secure', 'enabled_accessibility_services', service)
adb('shell', 'settings', 'put', 'secure', 'accessibility_enabled', '1')
time.sleep(10)
strips = []
apps = ['gallery', 'guide', 'music', 'recorder', 'remote', 'sfarim', 'tasks', 'terminal', 'tools', 'translate', 'notes', 'navigation', 'settings', 'messages', 'wallpapers', 'contact', 'files']
for app in apps:
    adb('shell', 'input', 'keyevent', 'KEYCODE_HOME')
    time.sleep(3)
    adb('shell', 'am', 'force-stop', f'com.future.{app}')
    adb('shell', 'am', 'start', '-n', f'com.future.{app}/com.future.{app}.MainActivity')
    time.sleep(10)
    w, h, px = shot()
    def at(x, y):
        return tuple(px[(y * w + x) * 4:(y * w + x) * 4 + 3])
    print(f'RESULT {app}: bar {at(w // 2, 6)} under-bar {at(4, 60)}', flush=True)
    for y in range(0, 100, 2):
        for x in range(0, w, 2):
            strips.append(bytes(at(x, y)))
    strips.extend([b'\xff\x00\x00'] * (w // 2 * 3))
print('PNG ' + base64.b64encode(png(320, len(strips) // 320, b''.join(strips))).decode())
