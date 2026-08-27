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

# 首先手动设置包含 littleplanetintro 的 tour.xml
# 读取当前 tour.xml
tour_path = r"VRimage\otto\多米尼加共和国加勒比海的天堂\多米尼加共和国加勒比海的天堂\vtour\tour.xml"
with open(tour_path, "r", encoding="utf-8") as f:
    content = f.read()

# 修改为包含 littleplanetintro
content_with_lp = content.replace("<skin_settings  />", "<skin_settings littleplanetintro=\"true\" />")
with open(tour_path, "w", encoding="utf-8") as f:
    f.write(content_with_lp)
print("=== 已手动设置 littleplanetintro=true ===")
print(content_with_lp[:300])

# 再次调用 API（只设置 skin，不修改 littlePlanet）
payload = {
    "tourUrl": "/VRimage/otto/多米尼加共和国加勒比海的天堂/多米尼加共和国加勒比海的天堂/tour.html",
    "settings": {
        "skin": "glass",
        "autoRotateEnabled": False,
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
    print("Response:", result)

# 检查结果
with open(tour_path, "r", encoding="utf-8") as f:
    final = f.read()
print("\n=== 最终 tour.xml ===")
print(final[:600])
print("\n... littleplanetintro present:", "littleplanetintro" in final)
