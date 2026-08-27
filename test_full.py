import urllib.request, urllib.parse, http.cookiejar, json, sys

BASE = 'http://localhost:8080'
cj = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))

def login():
    login_data = urllib.parse.urlencode({'username': 'otto', 'password': '123456'}).encode('utf-8')
    resp = opener.open(urllib.request.Request(f'{BASE}/api/auth/login', data=login_data, headers={'Content-Type': 'application/x-www-form-urlencoded'}, method='POST'))
    return resp.status == 200

def save_config(settings):
    payload = {
        'tourUrl': '/VRimage/otto/多米尼加共和国加勒比海的天堂/多米尼加共和国加勒比海的天堂/tour.html',
        'settings': settings
    }
    body = json.dumps(payload, ensure_ascii=False).encode('utf-8')
    req = urllib.request.Request(f'{BASE}/api/eidit/save-config', data=body, headers={'Content-Type': 'application/json; charset=utf-8'}, method='POST')
    resp = opener.open(req)
    return json.loads(resp.read().decode('utf-8'))

# Login
login()
sys.stdout.write("1. Login OK\n")
sys.stdout.flush()

# Test 1: littlePlanet=true, skin=flat_light
result = save_config({'littlePlanet': True, 'skin': 'flat_light'})
sys.stdout.write(f"2. littlePlanet=true + flat_light: {result}\n")
sys.stdout.flush()

# Test 2: littlePlanet=false
result = save_config({'littlePlanet': False})
sys.stdout.write(f"3. littlePlanet=false: {result}\n")
sys.stdout.flush()

# Test 3: autoRotate enabled
result = save_config({'autoRotateEnabled': True, 'autoRotateWaitTime': 0.5, 'autoRotateSpeed': 1.0})
sys.stdout.write(f"4. autoRotate enabled: {result}\n")
sys.stdout.flush()

# Test 4: autoRotate disabled
result = save_config({'autoRotateEnabled': False})
sys.stdout.write(f"5. autoRotate disabled: {result}\n")
sys.stdout.flush()

# Test 5: black skin
result = save_config({'skin': 'black'})
sys.stdout.write(f"6. black skin: {result}\n")
sys.stdout.flush()

# Test 6: all features combined
result = save_config({
    'littlePlanet': True,
    'skin': '117',
    'autoRotateEnabled': True,
    'autoRotateWaitTime': 1.0,
    'autoRotateSpeed': 2.0,
    'autoSceneInterval': 60
})
sys.stdout.write(f"7. All features: {result}\n")
sys.stdout.flush()

# Test 7: default skin
result = save_config({'skin': 'default'})
sys.stdout.write(f"8. default skin: {result}\n")
sys.stdout.flush()

sys.stdout.write("All tests completed\n")
sys.stdout.flush()
