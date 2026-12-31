# Builds, signs and checks a release APK for GitHub. How to use it: docs/RELEASING.md
# The signing key stays outside this folder, and only apksigner sees its password.
param([Parameter(Mandatory)][string]$Key, [string]$Alias = 'cardpotli')

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$maxSize = 4e6 # bytes

function Stop-Release([string]$problem) {
    Write-Host "`nNo release was made. $problem" -ForegroundColor Yellow
    exit 1
}

# Runs a program and returns what it prints. Stops the release if it fails.
function Invoke-Tool([string]$problem, [string]$program, [string[]]$arguments) {
    $ErrorActionPreference = 'Continue'
    $output = & $program @arguments 2>&1 | ForEach-Object { "$_" }
    if ($LASTEXITCODE -ne 0) { Stop-Release "$problem`n$($output -join "`n")" }
    $output
}

foreach ($name in 'JAVA_HOME', 'ANDROID_HOME', 'ANDROID_USER_HOME', 'GRADLE_USER_HOME') {
    $value = [Environment]::GetEnvironmentVariable($name, 'User')
    if ($value) { Set-Item "env:$name" $value }
}
$tools = "$env:ANDROID_HOME\build-tools\37.0.0"
if (-not (Test-Path "$tools\apksigner.bat")) { Stop-Release "The Android build tools were not found: $tools" }

if (-not (Test-Path $Key -PathType Leaf)) { Stop-Release "There is no key file at $Key" }
$Key = (Resolve-Path $Key).Path
if ($Key.StartsWith("$root\", 'OrdinalIgnoreCase')) { Stop-Release 'The key is inside the project folder. Move it out, so that it can never reach GitHub.' }

Set-Location $root
if (Invoke-Tool 'Git did not work.' git @('status', '--porcelain')) { Stop-Release 'Some changes are not committed. A release must match a commit.' }

function Get-Version([string]$gradleFile) {
    if ($gradleFile -notmatch 'versionCode = (\d+)') { Stop-Release 'The version was not found in app\build.gradle.kts.' }
    $code = [int]$Matches[1]
    $null = $gradleFile -match 'versionName = "([^"]+)"'
    [pscustomobject]@{ Code = $code; Name = $Matches[1] }
}
$version = Get-Version (Get-Content app\build.gradle.kts -Raw)
foreach ($tag in Invoke-Tool 'Git did not work.' git @('tag', '--list', 'v*')) {
    $old = Get-Version ((Invoke-Tool 'Git did not work.' git @('show', "${tag}:app/build.gradle.kts")) -join "`n")
    if ($old.Code -ge $version.Code) {
        Stop-Release "$tag already has versionCode $($old.Code). Raise versionCode and versionName in app\build.gradle.kts."
    }
}

Write-Host "CardPotli $($version.Name) ($($version.Code)): testing and building. This takes a few minutes."
$null = Invoke-Tool 'The checks or the build failed.' "$root\gradlew.bat" @(
    '--console=plain', '-q', 'ktlintCheck', ':core:test', ':app:lintRelease', ':app:assembleRelease')

New-Item -ItemType Directory -Force release | Out-Null
$apk = "release\CardPotli-$($version.Name).apk"
Write-Host 'Signing. Type the password of the key when asked.'
& "$tools\apksigner.bat" sign --ks $Key --ks-key-alias $Alias --v4-signing-enabled false --out $apk app\build\outputs\apk\release\app-release-unsigned.apk
if ($LASTEXITCODE -ne 0) { Stop-Release 'The APK could not be signed.' }

# Checks the finished file, not the build settings.
$certificate = (Invoke-Tool 'The signature is not valid.' "$tools\apksigner.bat" @('verify', '--print-certs', $apk)) -join "`n"
$about = (Invoke-Tool 'The APK cannot be read.' "$tools\aapt2.exe" @('dump', 'badging', $apk)) -join "`n"
$null = Invoke-Tool 'The APK is not aligned.' "$tools\zipalign.exe" @('-c', '-P', '16', '4', $apk)
$size = (Get-Item $apk).Length
$problem = if ($certificate -match 'Android Debug') { 'It is signed with the debug key.' }
elseif ($about -match 'application-debuggable') { 'It is a debug build.' }
elseif ($about -match 'android\.permission\.INTERNET') { 'It asks for internet access.' }
elseif ($about -notmatch "package: name='io\.github\.abhinav_piyush\.cardpotli' versionCode='$($version.Code)'") { 'It has another app ID or version.' }
elseif ($size -gt $maxSize) { "It has $([math]::Round($size / 1e6, 1)) MB. The limit is $($maxSize / 1e6) MB." }
if ($problem) {
    Remove-Item $apk
    Stop-Release $problem
}

$null = $certificate -match 'SHA-256 digest: ([0-9a-f]{64})'
Write-Host "`nReady: $root\$apk" -ForegroundColor Green
Write-Host "`nFor the release notes:"
Write-Host "  Size:                    $([math]::Round($size / 1e6, 1)) MB"
Write-Host "  SHA-256 of the APK:      $((Get-FileHash $apk -Algorithm SHA256).Hash.ToLower())"
Write-Host "  SHA-256 of the certificate: $($Matches[1])"
Write-Host "`nNext: install it on a real phone, then follow docs\RELEASING.md."
