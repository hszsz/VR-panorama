$ErrorActionPreference = "Continue"
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession

Write-Host "=== 测试1: 用户登录 ==="
$loginBody = @{ username = "otto"; password = "12345678" }
try {
    $loginResp = Invoke-WebRequest -Uri "http://localhost:8080/api/auth/login" -Method POST -Body $loginBody -WebSession $session -UseBasicParsing
    $loginData = $loginResp.Content | ConvertFrom-Json
    Write-Host "状态码: $($loginResp.StatusCode)"
    Write-Host "success: $($loginData.success)"
    Write-Host "用户名: $($loginData.user.username)"
} catch {
    Write-Host "登录失败: $_"
}

Write-Host "`n=== 测试2: 获取用户信息 ==="
try {
    $userResp = Invoke-WebRequest -Uri "http://localhost:8080/api/auth/status" -WebSession $session -UseBasicParsing
    Write-Host "状态码: $($userResp.StatusCode)"
    Write-Host "响应: $($userResp.Content)"
} catch {
    Write-Host "失败: $_"
}

Write-Host "`n=== 测试3: 加载素材库 ==="
try {
    $matResp = Invoke-WebRequest -Uri "http://localhost:8080/api/upload/material-library?mediaType=image" -WebSession $session -UseBasicParsing
    $matData = $matResp.Content | ConvertFrom-Json
    Write-Host "状态码: $($matResp.StatusCode)"
    Write-Host "success: $($matData.success)"
    Write-Host "文件夹数量: $($matData.data.folders.Count)"
    if ($matData.data.folders) {
        $matData.data.folders | ForEach-Object {
            Write-Host "  文件夹: $($_.name), 图片数: $($_.imageCount)"
        }
    }
} catch {
    Write-Host "失败: $_"
}

Write-Host "`n=== 测试4: Mock VR图片接口 ==="
try {
    $mockResp = Invoke-WebRequest -Uri "http://localhost:8080/api/mock/vr-images" -UseBasicParsing
    $mockData = $mockResp.Content | ConvertFrom-Json
    Write-Host "状态码: $($mockResp.StatusCode)"
    Write-Host "success: $($mockData.success)"
    Write-Host "Mock图片数量: $($mockData.data.Count)"
} catch {
    Write-Host "失败: $_"
}

Write-Host "`n=== 测试5: 快速Mock进度测试 ==="
try {
    $createResp = Invoke-WebRequest -Uri "http://localhost:8080/api/mock/create-panorama-fast" -Method POST -UseBasicParsing
    $createData = $createResp.Content | ConvertFrom-Json
    Write-Host "状态码: $($createResp.StatusCode)"
    Write-Host "taskId: $($createData.taskId)"
    $taskId = $createData.taskId
    Start-Sleep -Seconds 2
    $progResp = Invoke-WebRequest -Uri "http://localhost:8080/api/progress/$taskId" -UseBasicParsing
    $progData = $progResp.Content | ConvertFrom-Json
    Write-Host "进度: $($progData.progress)%"
    Write-Host "状态: $($progData.status)"
    Write-Host "消息: $($progData.message)"
    Write-Host "预计剩余: $($progData.estimatedTimeRemaining)ms"
} catch {
    Write-Host "失败: $_"
}

Write-Host "`n=== 测试6: 未登录访问受保护资源 ==="
try {
    $noAuthResp = Invoke-WebRequest -Uri "http://localhost:8080/api/upload/material-library" -UseBasicParsing -ErrorAction Stop
    Write-Host "状态码: $($noAuthResp.StatusCode) - 警告: 未拦截!"
} catch {
    $code = $_.Exception.Response.StatusCode.value__
    Write-Host "状态码: $code - 未登录访问被正确拦截"
}

Write-Host "`n=== 测试7: 错误密码登录 ==="
$badSession = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$badBody = @{ username = "otto"; password = "wrongpassword" }
try {
    $badResp = Invoke-WebRequest -Uri "http://localhost:8080/api/auth/login" -Method POST -Body $badBody -WebSession $badSession -UseBasicParsing -ErrorAction Stop
    Write-Host "响应: $($badResp.Content)"
} catch {
    $code = $_.Exception.Response.StatusCode.value__
    Write-Host "状态码: $code - 错误密码被正确拒绝"
}

Write-Host "`n=== 测试8: 完整Mock进度流程 ==="
try {
    $createResp2 = Invoke-WebRequest -Uri "http://localhost:8080/api/mock/create-panorama" -Method POST -UseBasicParsing
    $createData2 = $createResp2.Content | ConvertFrom-Json
    $taskId2 = $createData2.taskId
    Write-Host "taskId: $taskId2"
    for ($i = 0; $i -lt 5; $i++) {
        Start-Sleep -Seconds 2
        $p = Invoke-WebRequest -Uri "http://localhost:8080/api/progress/$taskId2" -UseBasicParsing
        $pd = $p.Content | ConvertFrom-Json
        Write-Host "  [$($i+1)] 进度: $($pd.progress)%, 状态: $($pd.status), 消息: $($pd.message), 剩余: $($pd.estimatedTimeRemaining)ms"
        if ($pd.status -eq "completed" -or $pd.status -eq "failed") { break }
    }
} catch {
    Write-Host "失败: $_"
}

Write-Host "`n=== 测试9: 目录结构验证 ==="
$vrDir = "E:\CODE\JAVA\VR-Panorama\VRimage\otto"
Write-Host "用户目录存在: $(Test-Path $vrDir)"
if (Test-Path $vrDir) {
    Get-ChildItem $vrDir -Directory | ForEach-Object {
        $subDir = $_.FullName
        $vrOutput = Join-Path $subDir "VR图片里"
        Write-Host "  文件夹: $($_.Name)"
        Write-Host "    VR图片里目录存在: $(Test-Path $vrOutput)"
        if (Test-Path $vrOutput) {
            $files = Get-ChildItem $vrOutput -File
            Write-Host "    文件数量: $($files.Count)"
            $files | Select-Object -First 5 | ForEach-Object { Write-Host "      - $($_.Name)" }
        }
    }
}

Write-Host "`n========== API测试完成 =========="
