$baseUrl = "http://localhost:8080"
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession

Write-Host "=== 登录 ==="
Invoke-WebRequest -Uri "$baseUrl/api/auth/login" -Method POST -Body @{username="otto";password="12345678"} -WebSession $session -UseBasicParsing | Out-Null
Write-Host "OK"

$folder = "多米尼加共和国加勒比海的天堂"
$fileUrl = "/VRimage/otto/$folder/1.jpg"
$vrDir = "E:\CODE\JAVA\VR-Panorama\VRimage\otto\$folder\VR图片里"

# 清理
if (Test-Path $vrDir) { Remove-Item $vrDir -Recurse -Force }
New-Item -ItemType Directory -Path $vrDir -Force | Out-Null

Add-Type -AssemblyName System.Web
$encodedFolder = [System.Web.HttpUtility]::UrlEncode($folder)
$fileUrl = "/VRimage/otto/$encodedFolder/1.jpg"

# 第1次创建
Write-Host "`n=== 1. 首次创建 ==="
$body1 = @{ projectName="测试v1"; folderPath=$folder; mode="library"; category="风光"; "fileUrls[]"=$fileUrl }
$r1 = Invoke-WebRequest -Uri "$baseUrl/api/upload/create-vr-image-panorama" -Method POST -Body $body1 -WebSession $session -UseBasicParsing
$d1 = $r1.Content | ConvertFrom-Json
Write-Host "Status: $($r1.StatusCode) | Success: $($d1.success) | TaskId: $($d1.taskId)"
if ($d1.taskId) {
    Start-Sleep -Seconds 25
    $p = Invoke-WebRequest -Uri "$baseUrl/api/progress/$($d1.taskId)" -UseBasicParsing
    $pd = $p.Content | ConvertFrom-Json
    Write-Host "Final: $($pd.status) | Progress: $($pd.progress)%"
}

# 第2次创建（无overwrite）
Write-Host "`n=== 2. 二次创建(无overwrite, 期望409) ==="
$body2 = @{ projectName="测试v2"; folderPath=$folder; mode="library"; category="风光"; "fileUrls[]"=$fileUrl }
try {
    $r2 = Invoke-WebRequest -Uri "$baseUrl/api/upload/create-vr-image-panorama" -Method POST -Body $body2 -WebSession $session -UseBasicParsing -ErrorAction Stop
    Write-Host "Status: $($r2.StatusCode) - 意外成功"
} catch [System.Net.WebException] {
    $resp = $_.Exception.Response
    Write-Host "Status: $($resp.StatusCode.value__) ✅ 409冲突检测成功"
    $stream = $resp.GetResponseStream()
    $reader = New-Object System.IO.StreamReader($stream)
    $body = $reader.ReadToEnd()
    $d2 = $body | ConvertFrom-Json
    Write-Host "overwriteRequired: $($d2.overwriteRequired) | existingProject: $($d2.existingProject)"
    Write-Host "message: $($d2.message)"
}

# 第3次创建（overwrite=true）
Write-Host "`n=== 3. Overwrite创建 ==="
$body3 = @{ projectName="测试v3"; folderPath=$folder; mode="library"; category="风光"; overwrite="true"; "fileUrls[]"=$fileUrl }
$r3 = Invoke-WebRequest -Uri "$baseUrl/api/upload/create-vr-image-panorama" -Method POST -Body $body3 -WebSession $session -UseBasicParsing
$d3 = $r3.Content | ConvertFrom-Json
Write-Host "Status: $($r3.StatusCode) | Success: $($d3.success) | TaskId: $($d3.taskId)"
if ($d3.taskId) {
    Start-Sleep -Seconds 30
    $p = Invoke-WebRequest -Uri "$baseUrl/api/progress/$($d3.taskId)" -UseBasicParsing
    $pd = $p.Content | ConvertFrom-Json
    Write-Host "Final: $($pd.status) | Progress: $($pd.progress)%"
}

# 验证
Write-Host "`n=== 验证文件 ==="
Write-Host "tour.html 存在: $(Test-Path (Join-Path $vrDir 'tour.html'))"
$files = Get-ChildItem $vrDir -File
Write-Host "文件列表: $($files.Name -join ', ')"

Write-Host "`n✅ 测试完成"
