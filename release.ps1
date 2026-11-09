<#
  一键发布：构建 -> 归档 APK -> 提交 git -> 打标签
  用法：
    pwsh -File "H:\PHONE-KB AND MOUSE\release.ps1" -Version 0.2.0 -Note "加软键盘与触控板"
    pwsh -File "H:\PHONE-KB AND MOUSE\release.ps1" -Version 0.2.1 -Note "修鼠标报数" -NoBuild
#>
param(
    [Parameter(Mandatory = $true)][string]$Version,
    [string]$Note = "",
    [switch]$NoBuild
)

$ErrorActionPreference = "Stop"
$Repo = "H:\PHONE-KB AND MOUSE"
$Git  = "H:\android-dev\git\cmd\git.exe"
$BuildScript = Join-Path $Repo "probe\build.ps1"

if ($Version -notmatch '^\d+\.\d+\.\d+$') { throw "版本号必须形如 0.2.0，收到: $Version" }
if (-not (Test-Path -LiteralPath $Git)) { throw "找不到 git: $Git" }

$tag = "v$Version"
$exists = & $Git -C $Repo rev-parse -q --verify "refs/tags/$tag" 2>$null
if ($LASTEXITCODE -eq 0) { throw "标签 $tag 已存在，换一个版本号（已发布的版本不要覆盖）" }

$env:PROJECT_VERSION = $Version
if (-not $NoBuild) { & $BuildScript }

$apk = Join-Path $Repo "probe\build\hid-probe.apk"
if (-not (Test-Path -LiteralPath $apk)) { throw "没有构建产物: $apk" }

$stamp = Get-Date -Format "yyyyMMdd-HHmm"
$archDir = Join-Path $Repo "archive"
New-Item -ItemType Directory -Force -Path $archDir | Out-Null
$archName = "hid-probe-v$Version-$stamp.apk"
$archPath = Join-Path $archDir $archName

Copy-Item -LiteralPath $apk -Destination $archPath -Force
Copy-Item -LiteralPath $apk -Destination (Join-Path $Repo "HID探针-v$Version.apk") -Force

$sha = (Get-FileHash -LiteralPath $archPath -Algorithm SHA256).Hash.ToLower()
$size = [math]::Round((Get-Item -LiteralPath $archPath).Length / 1KB, 1)
$date = Get-Date -Format "yyyy-MM-dd HH:mm"

# 写入版本记录（文本索引，二进制本身不进 git）
$rec = Join-Path $archDir "版本记录.md"
if (-not (Test-Path -LiteralPath $rec)) {
    Set-Content -LiteralPath $rec -Encoding utf8 -Value "# APK 版本记录`n`n| 版本 | 时间 | 体积 | APK 文件 | SHA256 | 说明 |`n|---|---|---|---|---|---|"
}
$commitShort = (& $Git -C $Repo rev-parse --short HEAD).Trim()
Add-Content -LiteralPath $rec -Encoding utf8 -Value "| v$Version | $date | ${size}KB | $archName | $sha | $Note |"

& $Git -C $Repo add -A
& $Git -C $Repo commit -m "v${Version} $Note" | Out-Null
if ($LASTEXITCODE -ne 0) { throw "git commit 失败" }
& $Git -C $Repo tag -a $tag -m "$Note" | Out-Null
if ($LASTEXITCODE -ne 0) { throw "git tag 失败" }

Write-Host ""
Write-Host "=== 发布完成 v$Version ==="
Write-Host "APK     : HID探针-v$Version.apk"
Write-Host "归档    : archive\$archName"
Write-Host "SHA256  : $sha"
Write-Host "提交    : $(& $Git -C $Repo rev-parse --short HEAD)"
Write-Host ""
Write-Host "回退本版:  git -C `"$Repo`" revert HEAD"
Write-Host "回到上一版: git -C `"$Repo`" checkout v$Version~  或  git reset --hard HEAD~1"
