# 蓝牙键鼠 App 构建脚本（无 Gradle 手工流水线）
# 用法: powershell -ExecutionPolicy Bypass -File build.ps1
$ErrorActionPreference = "Stop"

$Root = "H:\PHONE-KB AND MOUSE\app"
$Dev  = "H:\android-dev"
$JDK  = "$Dev\jdk-17.0.2"
$SDK  = "$Dev\sdk"
$Out  = "$Root\build"
$KS   = "$Dev\debug.keystore"

# 调试口令存本地未跟踪文件（$Dev\ks.pass），不写进脚本；缺失时随机生成并落盘
$KSPassFile = "$Dev\ks.pass"
if (Test-Path -LiteralPath $KSPassFile) {
    $KSPass = (Get-Content -LiteralPath $KSPassFile -Raw).Trim()
} else {
    $KSPass = -join ((48..57) + (65..90) + (97..122) | Get-Random -Count 16 | ForEach-Object { [char]$_ })
    Set-Content -LiteralPath $KSPassFile -Value $KSPass -NoNewline
}

$env:JAVA_HOME = $JDK

# 自动选最新的 platform 与 build-tools
$platDir = Get-ChildItem -LiteralPath "$SDK\platforms" -Directory |
    Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName "android.jar") } |
    Sort-Object { [int](($_.Name -split '-')[1] -split '\.')[0] } -Descending |
    Select-Object -First 1
if (-not $platDir) { throw "找不到任何 android platform" }
$Api  = [int](($platDir.Name -split '-')[1] -split '\.')[0]
$PLAT = Join-Path $platDir.FullName "android.jar"

$btDir = Get-ChildItem -LiteralPath "$SDK\build-tools" -Directory |
    Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
if (-not $btDir) { throw "找不到 build-tools" }
$BT = $btDir.FullName

$env:Path = "$JDK\bin;$BT;$SDK\platform-tools;$env:Path"

foreach ($p in @($JDK, $BT, $PLAT)) {
    if (-not (Test-Path -LiteralPath $p)) { throw "缺少工具: $p" }
}

if (Test-Path -LiteralPath $Out) { Remove-Item -LiteralPath $Out -Recurse -Force }
New-Item -ItemType Directory -Path "$Out\classes" -Force | Out-Null
New-Item -ItemType Directory -Path "$Out\dex" -Force | Out-Null

Write-Host "[1/6] javac"
$srcs = Get-ChildItem -LiteralPath "$Root\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& "$JDK\bin\javac.exe" --release 8 -encoding UTF-8 -classpath $PLAT -d "$Out\classes" $srcs
if ($LASTEXITCODE -ne 0) { throw "javac 失败" }

Write-Host "[2/6] d8"
$cls = Get-ChildItem -LiteralPath "$Out\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& "$BT\d8.bat" --lib $PLAT --min-api 28 --output "$Out\dex" $cls
if ($LASTEXITCODE -ne 0) { throw "d8 失败" }
if (-not (Test-Path -LiteralPath "$Out\dex\classes.dex")) { throw "没有产出 classes.dex" }

Write-Host "[3/6] aapt2 link"
$ver = if ($env:PROJECT_VERSION) { $env:PROJECT_VERSION } else { "1.1.0" }
$parts = $ver.Split('.')
$vcode = ([int]$parts[0]) * 10000 + ([int]$parts[1]) * 100 + ([int]$parts[2])
Write-Host "      版本 $ver / versionCode $vcode / 目标 API $Api / build-tools $($btDir.Name)"

$linkArgs = @(
    "link",
    "-o", "$Out\base.apk",
    "-I", $PLAT,
    "--manifest", "$Root\AndroidManifest.xml",
    "--min-sdk-version", "28",
    "--target-sdk-version", "$Api",
    "--version-code", "$vcode",
    "--version-name", "$ver",
    "--auto-add-overlay"
)

if (Test-Path -LiteralPath "$Root\res") {
    Write-Host "      aapt2 compile res"
    & "$BT\aapt2.exe" compile --dir "$Root\res" -o "$Out\res.zip"
    if ($LASTEXITCODE -ne 0) { throw "aapt2 compile 失败" }
    $linkArgs += @("-R", "$Out\res.zip")
}

# assets（LICENSE 等随包分发的文本）
if (Test-Path -LiteralPath "$Root\assets") {
    $linkArgs += @("-A", "$Root\assets")
}

& "$BT\aapt2.exe" @linkArgs
if ($LASTEXITCODE -ne 0) { throw "aapt2 link 失败" }

Write-Host "[4/6] 注入 classes.dex"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open((Join-Path $Out "base.apk"), "Update")
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip, (Join-Path $Out "dex\classes.dex"), "classes.dex",
        [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
} finally { $zip.Dispose() }

Write-Host "[5/6] zipalign"
& "$BT\zipalign.exe" -f -p 4 "$Out\base.apk" "$Out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign 失败" }

Write-Host "[6/6] 签名"
if (-not (Test-Path -LiteralPath $KS)) {
    & "$JDK\bin\keytool.exe" -genkeypair -keystore $KS -alias androiddebugkey `
        -storepass $KSPass -keypass $KSPass -keyalg RSA -keysize 2048 -validity 10950 `
        -dname "CN=Android Debug,O=Android,C=US"
    if ($LASTEXITCODE -ne 0) { throw "生成调试密钥失败" }
}
& "$BT\apksigner.bat" sign --ks $KS --ks-key-alias androiddebugkey `
    --ks-pass pass:$KSPass --key-pass pass:$KSPass `
    --out "$Out\hidkbmouse.apk" "$Out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner sign 失败" }

Write-Host ""
Write-Host "产物: $Out\hidkbmouse.apk"
Write-Host ("大小: " + [math]::Round((Get-Item -LiteralPath "$Out\hidkbmouse.apk").Length / 1KB, 1) + " KB")
