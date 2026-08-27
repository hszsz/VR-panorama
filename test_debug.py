import urllib.request, urllib.parse, http.cookiejar, json

BASE = 'http://localhost:8080'
cj = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))

# Login
login_data = urllib.parse.urlencode({'username': 'otto', 'password': '123456'}).encode('utf-8')
with opener.open(urllib.request.Request(f'{BASE}/api/auth/login', data=login_data, headers={'Content-Type': 'application/x-www-form-urlencoded'}, method='POST')) as resp:
    print('Login:', resp.status)
    print('Cookies after login:', list(cj))

# Check status
with opener.open(urllib.request.Request(f'{BASE}/api/auth/status')) as resp:
    print('Status:', resp.read().decode('utf-8'))

# Try API call  
payload = {
    'tourUrl': '/VRimage/otto/多米尼加共和国加勒比海的天堂/多米尼加共和国加勒比海的天堂/tour.html',
    'settings': {
        'littlePlanet': True,
        'skin': 'flat_light',
        'autoRotateEnabled': True,
        'autoSceneInterval': 120,
        'bgMusicEnabled': False
    }
}
body = json.dumps(payload, ensure_ascii=False).encode('utf-8')
req = urllib.request.Request(f'{BASE}/api/eidit/save-config', data=body, headers={'Content-Type': 'application/json; charset=utf-8'}, method='POST')
try:
    resp = opener.open(req)
    raw = resp.read()
    print(f'API Status: {resp.status}, Body length: {len(raw)}')
    print(f'Raw body: {raw[:500]}')
except urllib.error.HTTPError as e:
    print(f'HTTP Error: {e.code}')
    print(f'Headers: {dict(e.headers)}')
    print(f'Body: {e.read().decode("utf-8")}')
except Exception as e:
    print(f'Error: {type(e).__name__}: {e}')
