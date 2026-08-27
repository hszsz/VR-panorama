import urllib.request, urllib.parse, http.cookiejar, json

BASE = 'http://localhost:8080'
cj = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))

login_data = urllib.parse.urlencode({'username': 'otto', 'password': '123456'}).encode('utf-8')
with opener.open(urllib.request.Request(f'{BASE}/api/auth/login', data=login_data, headers={'Content-Type': 'application/x-www-form-urlencoded'}, method='POST')) as resp:
    print('Login:', resp.status)

tour_path = r'VRimage\otto\多米尼加共和国加勒比海的天堂\多米尼加共和国加勒比海的天堂\vtour\tour.xml'
clean = '<krpano version="1.20.9" title="Virtual Tour">\n<skin_settings />\n<include url="skin/vtourskin.xml" />\n<!-- <include url="skin/vtourskin_design_flat_light.xml" /> -->\n<!-- <include url="skin/vtourskin_design_glass.xml" /> -->\n<action name="startup" autorun="onstart">\n    loadscene(get(startscene), null, MERGE);\n</action>\n<scene name="s1">\n    <preview url="panos/s1.tiles/preview.jpg" />\n</scene>\n</krpano>'
with open(tour_path, 'w', encoding='utf-8') as f:
    f.write(clean)
print('Wrote clean XML')

payload = {
    'tourUrl': '/VRimage/otto/多米尼加共和国加勒比海的天堂/多米尼加共和国加勒比海的天堂/tour.html',
    'settings': {
        'littlePlanet': True,
        'skin': 'flat_light',
        'autoRotateEnabled': True,
        'autoRotateWaitTime': 0.5,
        'autoRotateSpeed': 1.0,
        'autoRotateAccel': 1.0,
        'autoRotateToFov': 90,
        'autoRotateHorizon': 0,
        'autoSceneInterval': 120,
        'bgMusicEnabled': False,
        'bgMusicFileName': '1.mp3',
        'bgMusicLoop': True
    }
}
body = json.dumps(payload, ensure_ascii=False).encode('utf-8')
with opener.open(urllib.request.Request(f'{BASE}/api/eidit/save-config', data=body, headers={'Content-Type': 'application/json; charset=utf-8'}, method='POST')) as resp:
    result = json.loads(resp.read().decode('utf-8'))
    print('API:', resp.status, result.get('message'))

with open(tour_path, 'r', encoding='utf-8') as f:
    content = f.read()
print('---')
print(content)
print('---')
print('littleplanetintro:', 'littleplanetintro' in content)
print('flat_light:', 'flat_light' in content)
print('autorotate enabled="true":', 'autorotate enabled="true"' in content)
print('nextscene:', 'nextscene' in content)
print('update_button_states:', 'update_button_states' in content)
