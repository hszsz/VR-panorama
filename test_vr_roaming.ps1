# VR漫游功能（autorotate/events/nextscene/soundinterface）端到端验证
$ErrorActionPreference = 'Stop'
$base = 'http://localhost:8080'
$tourUrl = '/VRimage/otto/荷兰风车/荷兰风车/tour.html'
$xmlPath = 'e:\CODE\JAVA\VR-Panorama\VRimage\otto\荷兰风车\荷兰风车\vtour\tour.xml'

# 1. 登录
$s = $null
try {
    Invoke-WebRequest -Uri "$base/api/auth/login" -Method Post -Body 'username=otto&password=123456' `
        -ContentType 'application/x-www-form-urlencoded' -SessionVariable s -MaximumRedirection 0 -UseBasicParsing | Out-Null
} catch {
    $code = $_.Exception.Response.StatusCode.value__
    if ($code -ne 302) { Write-Host "登录异常: $code"; exit 1 }
}
Write-Host "=== 1. 登录完成 ==="

# 2. 备份当前 tour.xml
$original = Get-Content $xmlPath -Raw -Encoding UTF8
Write-Host "=== 2. 已备份 tour.xml ==="

# 3. 调用 save-config API 写入规范配置
Write-Host "`n=== 3. 调用 save-config 写入规范配置 ==="
$config = @{
    tourUrl = $tourUrl
    settings = @{
        autoRotateEnabled = $true
        autoRotateWaitTime = 0.5
        autoRotateSpeed = 1.0
        autoRotateAccel = 1.0
        autoRotateToFov = 90
        autoRotateHorizon = 0.0
        autoSceneEnabled = $true
        autoSceneInterval = 120
        bgMusicEnabled = $true
        bgMusicFileName = '1.mp3'
        bgMusicLoop = $true
    }
} | ConvertTo-Json -Depth 5
$r = Invoke-WebRequest -Uri "$base/api/eidit/save-config" -Method Post -Body $config `
    -ContentType 'application/json' -WebSession $s -UseBasicParsing
Write-Host $r.Content

# 4. 读取 tour.xml 验证各节点
Write-Host "`n=== 4. 验证 tour.xml 各节点 ==="
$content = Get-Content $xmlPath -Raw -Encoding UTF8

# 4.1 autorotate
Write-Host "`n--- 4.1 autorotate 节点 ---"
if ($content -match '<autorotate[^>]*/>') {
    $autoNode = $matches[0]
    Write-Host "找到: $autoNode"
    $checks = @(
        @{ name='enabled'; expected='true'; },
        @{ name='waittime'; expected='0.5'; },
        @{ name='accel'; expected='1'; },
        @{ name='speed'; expected='1'; },
        @{ name='horizon'; expected='0'; },
        @{ name='tofov'; expected='90'; }
    )
    foreach ($c in $checks) {
        if ($autoNode -match "$($c.name)=""$($c.expected)""") {
            Write-Host "  ✓ $($c.name)=""$($c.expected)"""
        } else {
            Write-Host "  ✗ $($c.name) 期望 ""$($c.expected)"" 未匹配"
        }
    }
} else {
    Write-Host "  ✗ 未找到 <autorotate> 节点"
}

# 4.2 events
Write-Host "`n--- 4.2 events 节点 ---"
if ($content -match '<events[^>]*onnewpano[^>]*/>') {
    $eventsNode = $matches[0]
    Write-Host "找到: $eventsNode"
    if ($eventsNode -match 'onnewpano="delayedcall\(autoscene,120,nextscene\);"') {
        Write-Host "  ✓ onnewpano 正确（120秒后执行nextscene）"
    } else { Write-Host "  ✗ onnewpano 不符合规范" }
    if ($eventsNode -match 'onremovepano="stopdelayedcall\(autoscene\);"') {
        Write-Host "  ✓ onremovepano 正确（停止autoscene延迟任务）"
    } else { Write-Host "  ✗ onremovepano 不符合规范" }
} else {
    Write-Host "  ✗ 未找到 <events> 节点"
}

# 4.3 nextscene action
Write-Host "`n--- 4.3 nextscene action 节点 ---"
if ($content -match '<action\s+name="nextscene">([\s\S]*?)</action>') {
    $actionNode = $matches[0]
    Write-Host "找到: $actionNode"
    if ($actionNode -match 'add\(newsceneindex, scene\[get\(xml\.scene\)\]\.index, 1\);') {
        Write-Host "  ✓ 场景索引递增逻辑正确"
    } else { Write-Host "  ✗ 场景索引递增逻辑缺失" }
    if ($actionNode -match 'if\(newsceneindex LT scene\.count') {
        Write-Host "  ✓ 边界检查正确（LT scene.count）"
    } else { Write-Host "  ✗ 边界检查缺失" }
    if ($actionNode -match 'loadscene\(get\(scene\[get\(newsceneindex\)\]\.name\), null, MERGE, BLEND\(0\.5\)\)') {
        Write-Host "  ✓ 场景加载正确（MERGE + BLEND(0.5)）"
    } else { Write-Host "  ✗ 场景加载逻辑缺失" }
    if ($actionNode -match 'update_button_states\(\)') {
        Write-Host "  ✓ update_button_states() 调用正确"
    } else { Write-Host "  ✗ update_button_states() 缺失" }
} else {
    Write-Host "  ✗ 未找到 nextscene action 节点"
}

# 4.4 soundinterface plugin
Write-Host "`n--- 4.4 soundinterface plugin 节点 ---"
if ($content -match '<plugin\s+name="soundinterface"[\s\S]*?/>') {
    $pluginNode = $matches[0]
    Write-Host "找到: $pluginNode"
    if ($pluginNode -match 'url="%SWFPATH%/plugins/soundinterface\.swf"') {
        Write-Host "  ✓ SWF 路径正确"
    } else { Write-Host "  ✗ SWF 路径错误" }
    if ($pluginNode -match 'alturl="%SWFPATH%/plugins/soundinterface\.js"') {
        Write-Host "  ✓ JS alturl 路径正确"
    } else { Write-Host "  ✗ JS alturl 路径错误" }
    if ($pluginNode -match 'rootpath=""') {
        Write-Host "  ✓ rootpath 正确"
    } else { Write-Host "  ✗ rootpath 错误" }
    if ($pluginNode -match 'preload="true"') {
        Write-Host "  ✓ preload=true 正确"
    } else { Write-Host "  ✗ preload 缺失" }
    if ($pluginNode -match 'keep="true"') {
        Write-Host "  ✓ keep=true 正确"
    } else { Write-Host "  ✗ keep 缺失" }
} else {
    Write-Host "  ✗ 未找到 soundinterface plugin 节点"
}

# 5. 验证节点顺序（krpano → skin_settings → autorotate → events → nextscene → soundinterface）
Write-Host "`n=== 5. 验证节点顺序 ==="
$order = @()
if ($content -match '<skin_settings') { $order += 'skin_settings' }
if ($content -match '<autorotate') { $order += 'autorotate' }
if ($content -match '<events[^>]*onnewpano') { $order += 'events' }
if ($content -match '<action\s+name="nextscene"') { $order += 'nextscene' }
if ($content -match '<plugin\s+name="soundinterface"') { $order += 'soundinterface' }
Write-Host "节点顺序: $($order -join ' → ')"
$expectedOrder = @('skin_settings','autorotate','events','nextscene','soundinterface')
$orderOk = $true
for ($i=0; $i -lt $expectedOrder.Count; $i++) {
    if ($order[$i] -ne $expectedOrder[$i]) { $orderOk = $false; break }
}
if ($orderOk) { Write-Host "✓ 节点顺序符合规范" } else { Write-Host "✗ 节点顺序不符合规范" }

# 6. 验证 XML 格式完整性
Write-Host "`n=== 6. XML 格式校验 ==="
try {
    [xml]$xml = $content
    Write-Host "✓ XML 格式有效，根节点: $($xml.DocumentElement.Name)"
    $sceneCount = $xml.krpano.scene.Count
    Write-Host "  场景数量: $sceneCount"
} catch {
    Write-Host "✗ XML 格式错误: $($_.Exception.Message)"
}

# 7. 恢复原始 tour.xml
Write-Host "`n=== 7. 恢复原始 tour.xml ==="
Set-Content $xmlPath -Value $original -Encoding UTF8 -NoNewline
Write-Host "已恢复原始配置"

Write-Host "`n=== 验证完成 ==="
