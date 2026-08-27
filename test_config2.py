import urllib.request
import urllib.parse
import http.cookiejar
import json

BASE = "http://localhost:8080"

cj = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))

# 登录
login_data = urllib.parse.urlencode({"username": "otto", "password": "123456"}).encode("utf-8")
login_req = urllib.request.Request(
    f"{BASE}/api/auth/login",
    data=login_data,
    headers={"Content-Type": "application/x-www-form-urlencoded"},
    method="POST",
)
with opener.open(login_req) as resp:
    print("Login OK:", resp.status)

# 重置 tour.xml 到干净状态（手动写入）
tour_path = r"VRimage\otto\多米尼加共和国加勒比海的天堂\多米尼加共和国加勒比海的天堂\vtour\tour.xml"

clean_xml = '''<krpano version="1.20.9" title="Virtual Tour">
<skin_settings />
<include url="skin/vtourskin.xml" />
<!-- <include url="skin/vtourskin_design_flat_light.xml" /> -->
<!-- <include url="skin/vtourskin_design_glass.xml" /> -->
<!-- <include url="skin/vtourskin_design_ultra_light.xml" /> -->
<!-- <include url="skin/vtourskin_design_117.xml" /> -->
<!-- <include url="skin/vtourskin_design_117round.xml" /> -->
<!-- <include url="skin/vtourskin_design_black.xml" /> -->
<action name="startup" autorun="onstart">
    if(startscene === null OR !scene[get(startscene)], copy(startscene,scene[0].name); );
    loadscene(get(startscene), null, MERGE);
    if(startactions !== null, startactions() );
</action>
<scene name="scene_image_1" title="image_1" onstart="" thumburl="panos/image_1.tiles/thumb.jpg" lat="" lng="" heading="">
    <view hlookat="0.0" vlookat="0.0" fovtype="MFOV" fov="120" maxpixelzoom="2.0" fovmin="70" fovmax="140" />
    <preview url="panos/image_1.tiles/preview.jpg" />
    <image>
        <cube url="panos/image_1.tiles/%s/l%l/%v/l%l_%s_%v_%h.jpg" multires="512,768,1536,3136" />
    </image>
</scene>
</krpano>'''

with open(tour_path, "w", encoding="utf-8") as f:
    f.write(clean_xml)
print("=== 重置完成 ===")

# 使用完整 payload 测试
payload = {
    "tourUrl": "/VRimage/otto/多米尼加共和国加勒比海的天堂/多米尼加共和国加勒比海的天堂/tour.html",
    "settings": {
        "littlePlanet": True,
        "skin": "flat_light",
        "autoRotateEnabled": True,
        "autoRotateWaitTime": 0.5,
        "autoRotateSpeed": 1.0,
        "autoRotateAccel": 1.0,
        "autoRotateToFov": 90,
        "autoRotateHorizon": 0,
        "autoSceneInterval": 120,
        "bgMusicEnabled": False,
        "bgMusicFileName": "1.mp3",
        "bgMusicLoop": True,
    },
}
body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
req = urllib.request.Request(
    f"{BASE}/api/eidit/save-config",
    data=body,
    headers={"Content-Type": "application/json; charset=utf-8"},
    method="POST",
)
with opener.open(req) as resp:
    print("\nsave-config status:", resp.status)
    result = json.loads(resp.read().decode("utf-8"))
    print("Response:", json.dumps(result, ensure_ascii=False, indent=2))

# 检查结果
with open(tour_path, "r", encoding="utf-8") as f:
    final = f.read()
print("\n=== 最终 tour.xml ===")
print(final)
print("\n=== 检查 ===")
print("littleplanetintro present:", "littleplanetintro" in final)
print("flat_light present:", "flat_light" in final)
print("autorotate present:", "autorotate" in final)
print("nextscene present:", "nextscene" in final)
