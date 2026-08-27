@echo off
chcp 65001 >nul

REM 登录获取会话
echo === Login ===
curl -s -c cookies.txt -X POST "http://localhost:8080/api/auth/login" ^
  -H "Content-Type: application/json" ^
  -d "{\"username\":\"otto\",\"password\":\"12345678\"}"
echo.

echo.
echo === Save Config ===
curl -s -b cookies.txt -X POST "http://localhost:8080/api/eidit/save-config" ^
  -H "Content-Type: application/json; charset=utf-8" ^
  -d @test-api.json
echo.

echo.
echo === tour.xml content ===
type "VRimage\otto\多米尼加共和国加勒比海的天堂\多米尼加共和国加勒比海的天堂\vtour\tour.xml"
