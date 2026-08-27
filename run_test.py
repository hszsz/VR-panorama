import urllib.request
import urllib.parse
import http.cookiejar
import json

BASE = "http://localhost:8080"

cj = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))

# 登录（使用 form data）
login_data = urllib.parse.urlencode({"username": "otto", "password": "123456"}).encode("utf-8")
login_req = urllib.request.Request(
    f"{BASE}/api/auth/login",
    data=login_data,
    headers={"Content-Type": "application/x-www-form-urlencoded"},
    method="POST",
)
try:
    with opener.open(login_req) as resp:
        print("Login status:", resp.status)
        print("Login response URL:", resp.geturl())
        # 检查 session
        status_req = urllib.request.Request(f"{BASE}/api/auth/status")
        with opener.open(status_req) as sr:
            status_resp = sr.read().decode("utf-8")
            print("Status:", status_resp)
except Exception as e:
    print("Login failed:", e)
    raise

# save-config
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
try:
    with opener.open(req) as resp:
        print("\nsave-config status:", resp.status)
        content = resp.read().decode("utf-8")
        print("save-config response:", content[:2000])
except urllib.error.HTTPError as e:
    print(f"\nsave-config failed: HTTP {e.code}")
    print("Error body:", e.read().decode("utf-8")[:3000])
except Exception as e:
    print(f"\nsave-config failed: {e}")

# 读取 tour.xml
import os
tour_xml_path = r"VRimage\otto\多米尼加共和国加勒比海的天堂\多米尼加共和国加勒比海的天堂\vtour\tour.xml"
print(f"\n=== {tour_xml_path} ===")
with open(tour_xml_path, "r", encoding="utf-8") as f:
    print(f.read())
