import urllib.request, urllib.parse, http.cookiejar, json, sys

BASE = 'http://localhost:8080'
cj = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))

# Login
login_data = urllib.parse.urlencode({'username': 'otto', 'password': '123456'}).encode('utf-8')
resp = opener.open(urllib.request.Request(f'{BASE}/api/auth/login', data=login_data, headers={'Content-Type': 'application/x-www-form-urlencoded'}, method='POST'))
sys.stdout.write(f'Login: {resp.status}\n')
sys.stdout.flush()

payload = {
    'tourUrl': '/VRimage/otto/多米尼加共和国加勒比海的天堂/多米尼加共和国加勒比海的天堂/tour.html',
    'settings': {
        'littlePlanet': True,
        'skin': 'flat_light'
    }
}
body = json.dumps(payload, ensure_ascii=False).encode('utf-8')
req = urllib.request.Request(f'{BASE}/api/eidit/save-config', data=body, headers={'Content-Type': 'application/json; charset=utf-8'}, method='POST')
try:
    resp = opener.open(req)
    sys.stdout.write(f'Status: {resp.status}\n')
    sys.stdout.write(f'Content-Type: {resp.headers.get("Content-Type")}\n')
    raw = resp.read()
    text = raw.decode('utf-8')
    sys.stdout.write(f'Body: {text[:500]}\n')
except urllib.error.HTTPError as e:
    sys.stdout.write(f'HTTP Error: {e.code}\n')
    sys.stdout.write(f'Body: {e.read().decode("utf-8")[:500]}\n')
except Exception as e:
    sys.stdout.write(f'Error: {e}\n')
sys.stdout.flush()
