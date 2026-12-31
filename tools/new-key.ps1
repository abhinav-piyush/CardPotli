# Creates the key that signs releases. Started by "Create signing key.cmd". What the key is for: docs/RELEASING.md
# Java's own keytool asks for the password, so this script never sees it. -Folder and -KeyToolArguments are for tests.
param([string]$Folder, [string[]]$KeyToolArguments = @())

$ErrorActionPreference = 'Stop'
$root = (Split-Path $PSScriptRoot).TrimEnd('\')

function Stop-WithHelp([string[]]$lines) {
    Write-Host ''
    $lines | ForEach-Object { Write-Host $_ -ForegroundColor Yellow }
    exit 1
}

trap { Stop-WithHelp 'Something unexpected went wrong. No key was created:', "$_" }

$java = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { [Environment]::GetEnvironmentVariable('JAVA_HOME', 'User') }
$keytool = "$java\bin\keytool.exe"
if (-not $java -or -not (Test-Path $keytool)) { Stop-WithHelp 'Java was not found.', 'Set the user variable JAVA_HOME (JDK 21), then try again.' }

Write-Host @'

This creates the signing key of CardPotli. You need to do this only once.

The key is a small file. It proves to a phone that an update really comes from you.
  - Lost the file or its password? You can never update the app again, only start over with a new app.
  - Someone else has both? They can make a false update.

'@
$default = "$HOME\CardPotli key"
if (-not $Folder) {
    $Folder = Read-Host "Folder for the key. Press Enter for $default"
    if (-not $Folder) { $Folder = $default }
}
$Folder = [IO.Path]::GetFullPath($Folder.Trim('"', ' ')).TrimEnd('\')
if ("$Folder\".StartsWith("$root\", [StringComparison]::OrdinalIgnoreCase)) {
    Stop-WithHelp 'That folder is inside the project, which is public on GitHub.', 'Choose a folder outside it. No key was created.'
}
$key = "$Folder\cardpotli.jks"
if (Test-Path $key) { Stop-WithHelp "There is already a key: $key", 'It was not changed. Use that one.' }
New-Item -ItemType Directory -Force $Folder | Out-Null

Write-Host "`nChoose a long password that you use nowhere else. You will not see it while you type.`n"
& $keytool -genkeypair -keystore $key -alias cardpotli -keyalg RSA -keysize 4096 -validity 10000 -dname 'CN=CardPotli' @KeyToolArguments
if ($LASTEXITCODE -ne 0 -or -not (Test-Path $key)) { Stop-WithHelp 'No key was created. Read the line above, then try again.' }

Write-Host "`nDone. Your key: $key" -ForegroundColor Green
Write-Host @"

Now, before you forget:
  1. Write the password on paper.
  2. Copy the file to two other places, such as a USB stick and a second computer.
  3. Never send the file or the password to anyone, also not in a chat.

To make a release, see docs\RELEASING.md. The command is:
  powershell -ExecutionPolicy Bypass -File tools\release.ps1 -Key "$key"
"@
