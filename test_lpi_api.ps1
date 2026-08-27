# 小行星开场（littleplanetintro）API 端到端测试
$ErrorActionPreference = 'Stop'
$base = 'http://localhost:8080'
$tourUrl = '/VRimage/otto/荷兰风车/荷兰风车/tour.html'

# 1. 登录
$s = $null
try {
    Invoke-WebRequest -Uri "$base/api/auth/login" -Method Post -Body 'username=otto&password=123456' `
        -ContentType 'application/x-www-form-urlencoded' -SessionVariable s -MaximumRedirection 0 -UseBasicParsing | Out-Null
} catch {
    $code = $_.Exception.Response.StatusCode.value__
    if ($code -ne 302) { Write-Host "登录异常: $code" }
}
Write-Host "=== 1. 登录完成 ==="

$enc = [uri]::EscapeDataString($tourUrl)

# 2. GET 当前值
Write-Host "`n=== 2. GET littleplanet ==="
$r = Invoke-WebRequest -Uri "$base/api/eidit/littleplanet?tourUrl=$enc" -WebSession $s -UseBasicParsing
Write-Host $r.Content
$initial = ($r.Content | ConvertFrom-Json).data.value
Write-Host "初始值: $initial"

# 3. POST 切换值
$newVal = -not $initial
Write-Host "`n=== 3. POST 设置为 $newVal ==="
$body = @{ tourUrl = $tourUrl; value = $newVal } | ConvertTo-Json
$r = Invoke-WebRequest -Uri "$base/api/eidit/littleplanet" -Method Post -Body $body `
    -ContentType 'application/json' -WebSession $s -UseBasicParsing
Write-Host $r.Content
$opId = ($r.Content | ConvertFrom-Json).data.opId
Write-Host "opId: $opId"

# 4. GET 验证已写入
Write-Host "`n=== 4. GET 验证写入 ==="
$r = Invoke-WebRequest -Uri "$base/api/eidit/littleplanet?tourUrl=$enc" -WebSession $s -UseBasicParsing
$after = ($r.Content | ConvertFrom-Json).data.value
Write-Host "写入后值: $after (期望: $newVal)"
if ($after -eq $newVal) { Write-Host "✓ 写入成功" } else { Write-Host "✗ 写入失败" }

# 5. 撤销
Write-Host "`n=== 5. POST 撤销 ==="
$body = @{ tourUrl = $tourUrl; opId = $opId } | ConvertTo-Json
$r = Invoke-WebRequest -Uri "$base/api/eidit/littleplanet/undo" -Method Post -Body $body `
    -ContentType 'application/json' -WebSession $s -UseBasicParsing
Write-Host $r.Content

# 6. GET 验证撤销
Write-Host "`n=== 6. GET 验证撤销 ==="
$r = Invoke-WebRequest -Uri "$base/api/eidit/littleplanet?tourUrl=$enc" -WebSession $s -UseBasicParsing
$undone = ($r.Content | ConvertFrom-Json).data.value
Write-Host "撤销后值: $undone (期望: $initial)"
if ($undone -eq $initial) { Write-Host "✓ 撤销成功" } else { Write-Host "✗ 撤销失败" }

# 7. 操作日志
Write-Host "`n=== 7. GET 操作日志 ==="
$r = Invoke-WebRequest -Uri "$base/api/eidit/littleplanet/log?tourUrl=$enc&limit=10" -WebSession $s -UseBasicParsing
Write-Host $r.Content

# 8. 恢复初始值（确保测试不留副作用）
if ($undone -ne $initial) {
    Write-Host "`n=== 8. 恢复初始值 $initial ==="
    $body = @{ tourUrl = $tourUrl; value = $initial } | ConvertTo-Json
    Invoke-WebRequest -Uri "$base/api/eidit/littleplanet" -Method Post -Body $body `
        -ContentType 'application/json' -WebSession $s -UseBasicParsing | Out-Null
    Write-Host "已恢复"
}

Write-Host "`n=== 测试完成 ==="
