$ErrorActionPreference = "Continue"
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession

Write-Host "=== 登录 ==="
$loginBody = @{ username = "otto"; password = "12345678" }
try {
    $loginResp = Invoke-WebRequest -Uri "http://localhost:8080/api/auth/login" -Method POST -Body $loginBody -WebSession $session -UseBasicParsing
    Write-Host "登录状态: $($loginResp.StatusCode)"
} catch {
    Write-Host "登录失败: $_"
    exit 1
}

Write-Host "`n=== 测试 save-config API ==="
$testData = @{
    tourUrl = "/VRimage/otto/多米尼加共和国加勒比海的天堂/多米尼加共和国加勒比海的天堂/tour.html"
    settings = @{
        littlePlanet = $true
        skin = "flat_light"
        autoRotateEnabled = $true
        autoRotateWaitTime = 0.5
        autoRotateSpeed = 1.0
        autoRotateAccel = 1.0
        autoRotateToFov = 90
        autoRotateHorizon = 0
        autoSceneInterval = 120
        bgMusicEnabled = $false
        bgMusicFileName = "1.mp3"
        bgMusicLoop = $true
    }
}

$json = $testData | ConvertTo-Json -Depth 5
Write-Host "请求体:"
Write-Host $json

try {
    $resp = Invoke-WebRequest -Uri "http://localhost:8080/api/eidit/save-config" -Method POST -Body $json -ContentType "application/json; charset=utf-8" -WebSession $session -UseBasicParsing
    Write-Host "`n响应状态: $($resp.StatusCode)"
    Write-Host "响应内容:"
    Write-Host $resp.Content
    
    $respData = $resp.Content | ConvertFrom-Json
    if ($respData.success) {
        Write-Host "`n✅ save-config 成功"
    } else {
        Write-Host "`n❌ save-config 失败: $($respData.message)"
    }
} catch {
    Write-Host "`n请求失败: $_"
    if ($_.Exception.Response) {
        $reader = New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream())
        $reader.BaseStream.Position = 0
        $reader.DiscardBufferedData()
        Write-Host "响应: $($reader.ReadToEnd())"
    }
}
