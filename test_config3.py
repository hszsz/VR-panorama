import urllib.request
import urllib.parse
import http.cookiejar
import json
import sys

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

# 重置 tour.xml
tour_path = r"VRimage\otto\多米尼加共和国加勒比海的天堂\多米尼加共和国加勒比海的天堂\vtour\tour.xml"

# 读取原始模板
import shutil
template_src = r"VRimage\otto\多米尼加共和国加勒比海的天堂\多米尼加共和国加勒比海的天堂\vtour\tour.xml"

# 写入一个干净的版本
clean = """<krpano version="1.20.9" title="Virtual Tour">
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
<scene name="s1" title="s1">
    <view hlookat="0.0" vlookat="0.0" fovtype="MFOV" fov="120" maxpixelzoom="2.0" fovmin="70" fovmax="140" />
    <preview url="panos/s1.tiles/preview.jpg" />
    <image>
        <cube url="panos/s1.tiles/%s/l%l/%v/l%l_%s_%v_%h.jpg" multires="512,768,1536,3136" />
    </image>
</scene>
</krpano>"""

with open(tour_path, "w", encoding="utf-8") as f:
    f.write(clean)

# 验证
with open(tour_path, "r", encoding="utf-8") as f:
    print("Before API call:")
    print(f.read()[:500])

# 调用 API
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
    print("\nAPI status:", resp.status)
    result = json.loads(resp.read().decode("utf-8"))
    print("Response:", result.get("message"))

# 检查结果
with open(tour_path, "r", encoding="utf-8") as f:
    final = f.read()
print("\n=== Final ===")
print(final)
print("\n=== Checks ===")
print("littleplanetintro:", "littleplanetintro" in final)
print("flat_light:", "flat_light" in final)
print("autorotate enabled:", 'autorotate enabled="true"' in final)
print("nextscene:", "nextscene" in final)
print("update_button_states:", "update_button_states" in final)
