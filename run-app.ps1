# VR-Panorama 应用程序运行脚本
# 使用 Maven 依赖构建完整 classpath 并运行应用程序

$ErrorActionPreference = "Stop"

Write-Host "正在构建 classpath..." -ForegroundColor Cyan

# 生成 classpath 文件
mvn dependency:build-classpath "-Dmdep.outputFile=target/classpath.txt" -q

if ($LASTEXITCODE -ne 0) {
    Write-Host "生成 classpath 失败，请检查 Maven 配置" -ForegroundColor Red
    exit 1
}

# 读取 classpath
$dependencyClasspath = Get-Content "target/classpath.txt" -Raw
$fullClasspath = "target/classes;$dependencyClasspath"

Write-Host "启动 VRpanoApplication..." -ForegroundColor Green

# 运行应用程序
java -cp $fullClasspath com.vrpano.VRpanoApplication
