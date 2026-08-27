import urllib.request, urllib.parse, http.cookiejar, json

BASE = 'http://localhost:8080'
cj = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))

def login():
    login_data = urllib.parse.urlencode({'username': 'otto', 'password': '123456'}).encode('utf-8')
    opener.open(urllib.request.Request(f'{BASE}/api/auth/login', data=login_data, headers={'Content-Type': 'application/x-www-form-urlencoded'}, method='POST'))

def save_config(settings):
    payload = {
        'tourUrl': '/VRimage/otto/多米尼加共和国加勒比海的天堂/多米尼加共和国加勒比海的天堂/tour.html',
        'settings': settings
    }
    body = json.dumps(payload, ensure_ascii=False).encode('utf-8')
    req = urllib.request.Request(f'{BASE}/api/eidit/save-config', data=body, headers={'Content-Type': 'application/json; charset=utf-8'}, method='POST')
    return json.loads(opener.open(req).read().decode('utf-8'))

login()

# Test combined: all features
result = save_config({
    'littlePlanet': True,
    'skin': '117',
    'autoRotateEnabled': True,
    'autoRotateWaitTime': 1.0,
    'autoRotateSpeed': 2.0,
    'autoSceneInterval': 60
})
print(f"Combined test: {result}")
