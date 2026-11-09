<#
  一键发布：构建 -> 归档 APK -> 记版本 -> 提交 git -> 打标签
  用法：
    pwsh -File "H:\PHONE-KB AND MOUSE\release.ps1" -Target app   -Version 1.1.0 -Note "加粘贴板"
    pwsh -File "H:\PHONE-KB AND MOUSE\release.ps1" -Target probe -Version 0.1.2 -Note "探针再测"
    加 -NoBuild 可跳过编译，只做归档与提交
#>
param(
    [Parameter(Mandatory = $true)][string]$Version,
    [string]$Note = "",
    [ValidateSet("app", "probe")][string]$Target = "app",
    [switch]$NoBuild
)

$ErrorActionPreference = "Stop"
$Repo = "H:\PHONE-KB AND MOUSE"
$Git  = "H:\android-dev\git\cmd\git.exe"

if ($Version -notmatch '^\d+\.\d+\.\d+$') { throw "版本号必须形如 1.2.0，收到: $Version" }
if (-not (Test-Path -LiteralPath $Git)) { throw "找不到 git: $Git" }

$cfg = @{
    app   = @{ Dir = "app";   Build = "app\build.ps1";   Apk = "hidkbmouse.apk"; Root = "蓝牙键鼠-v$Version.apk"; Arch = "app-v$Version" }
    probe = @{ Dir = "probe"; Build = "probe\build.ps1"; Apk = "hid-probe.apk";    Root = "HID探针-v$Version.apk"; Arch = "hid-probe-v$Version" }
}[$Target]

$tag = "v$Version"
$exists = & $Git -C $Repo rev-parse -q --verify "refs/tags/$tag" 2>$null
if ($LASTEXITCODE -eq 0) { throw "标签 $tag 已存在，请升版本号（已发布的版本不覆盖）" }

if (-not $NoBuild) {
    $buildScript = Join-Path $Repo $cfg.Build
    if (-not (Test-Path -LiteralPath $buildScript)) { throw "找不到构建脚本: $buildScript" }
    $env:PROJECT_VERSION = $Version
    & $buildScript
}

$apk = Join-Path $Repo (Join-Path $cfg.Dir "build") $cfg.Apk
if (-not (Test-Path -LiteralPath $apk)) { throw "没有构建产物: $apk" }

$stamp = Get-Date -Format "yyyyMMdd-HHmm"
$archDir = Join-Path $Repo "archive"
New-Item -ItemType Directory -Force -Path $archDir | Out-Null
$archName = "$($cfg.Arch)-$stamp.apk"
$archPath = Join-Path $archDir $archName

Copy-Item -LiteralPath $apk -Destination $archPath -Force
Copy-Item -LiteralPath $apk -Destination (Join-Path $Repo $cfg.Root) -Force

$sha = (Get-FileHash -LiteralPath $archPath -Algorithm SHA256).Hash.ToLower()
$size = [math]::Round((Get-Item -LiteralPath $archPath).Length / 1KB, 1)
$date = Get-Date -Format "yyyy-MM-dd HH:mm"

$rec = Join-Path $archDir "版本记录.md"
if (-not (Test-Path -LiteralPath $rec)) {
    Set-Content -LiteralPath $rec -Encoding utf8 -Value "# APK 版本记录`n`n| 版本 | 时间 | 体积 | APK 文件 | SHA256 | 说明 |`n|---|---|---|---|---|---|"
}
$tag2 = if ($Target -eq "app") { "蓝牙键鼠" } else { "探针" }
Add-Content -LiteralPath $rec -Encoding utf8 -Value "| v$Version | $date | ${size}KB | $archName | $sha | 【$tag2】$Note |"

& $Git -C $Repo add -A
& $Git -C $Repo commit -m "v${Version}【$tag2】$Note" | Out-Null
if ($LASTEXITCODE -ne 0) { throw "git commit 失败（可能没有改动）" }
& $Git -C $Repo tag -a $tag -m "$tag2 $Note" | Out-Null
if ($LASTEXITCODE -ne 0) { throw "git tag 失败" }

Write-Host ""
Write-Host "=== 发布完成 v$Version（$tag2）==="
Write-Host "APK     : $($cfg.Root)"
Write-Host "归档    : archive\$archName"
Write-Host "SHA256  : $sha"
Write-Host "提交    : $(& $Git -C $Repo rev-parse --short HEAD)"
Write-Host ""
Write-Host "回退: git -C `"$Repo`" reset --hard HEAD~1   /   取回旧包: archive\$archName"
