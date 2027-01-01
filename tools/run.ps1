# Builds the debug app, installs it over the old one and opens it. Started by "CardPotli on laptop.cmd"
# and "CardPotli on phone.cmd". Works with Windows PowerShell 5.1. How to use it: docs/TESTING.md
# With -Version 0.1 it opens that version from the folder "versions" instead of building the newest one.
param([Parameter(Mandatory)][ValidateSet('laptop', 'phone')][string]$Target, [string]$Version)

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$apk = if ($Version) { "$root\versions\$Version\CardPotli-$Version.apk" } else { "$root\app\build\outputs\apk\debug\app-debug.apk" }
$laptop = 'emulator-5580' # Automated tests use 5554.

$connectHelp = @'

No phone is connected. Do this once on the phone:

  1. Turn on Developer options: tap "Build number" 7 times. It is in
       OPPO:    Settings > About device > Version
       Samsung: Settings > About phone > Software information
  2. Open Developer options:
       OPPO:    Settings > Additional settings (or System & updates) > Developer options
       Samsung: at the bottom of Settings
     If you cannot find it, search for "developer" in Settings.
  3. Samsung: if USB debugging is grey, turn off
     Settings > Security and privacy > Auto Blocker. Turn it on again when you are done.

Then connect it in one of two ways:

  USB cable: turn on "USB debugging", plug the phone in and tap Allow on the phone.
     If nothing happens, choose "File transfer" in the phone's USB notification.
  Wi-Fi: use the same Wi-Fi as this laptop, turn on "Wireless debugging", then type W here.

'@

function Say([string]$text) { Write-Host $text }

function Stop-WithHelp([string[]]$lines) {
    Write-Host ''
    $lines | ForEach-Object { Write-Host $_ -ForegroundColor Yellow }
    exit 1
}

trap { Stop-WithHelp 'Something unexpected went wrong:', "$_" }

# Returns what adb prints, errors included. $LASTEXITCODE tells whether it worked.
function Invoke-Adb {
    $ErrorActionPreference = 'Continue'
    $null | & $adb @args 2>&1 | ForEach-Object { if ($_ -is [string]) { $_ } else { $_.Exception.Message } }
}

function Set-Tools {
    # A window opened from an older Explorer does not know these yet.
    foreach ($name in 'JAVA_HOME', 'ANDROID_HOME', 'ANDROID_USER_HOME', 'ANDROID_AVD_HOME', 'GRADLE_USER_HOME') {
        $value = [Environment]::GetEnvironmentVariable($name, 'User')
        if ($value) { Set-Item "env:$name" $value }
    }
    $script:adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
    if (-not $env:JAVA_HOME -or -not (Test-Path $adb)) {
        Stop-WithHelp 'The Android tools were not found.',
        'Set the user variables JAVA_HOME (JDK 21) and ANDROID_HOME (Android SDK), then try again.'
    }
    Invoke-Adb start-server | Out-Null
}

function Start-LaptopPhone {
    if ((Invoke-Adb devices) -match "^$laptop\s") { return Say 'The laptop phone is already open.' }

    $avds = if ($env:ANDROID_AVD_HOME) { $env:ANDROID_AVD_HOME } else { "$HOME\.android\avd" }
    if (Test-Path "$avds\cardpotli.ini") {
        Say 'Starting the laptop phone.'
    } else {
        $image = 'system-images\android-37.2\default\x86_64\'
        if (-not (Test-Path "$env:ANDROID_HOME\$image")) {
            Stop-WithHelp "Android 17 for the laptop phone is missing: $env:ANDROID_HOME\$image",
            'Install the SDK package system-images/android-37.2/default/x86_64, then try again.'
        }
        # Android 17 gets 4 GB of memory, whatever is written here.
        Say 'Creating your own laptop phone. The first start takes about a minute, later ones a few seconds.'
        New-Item -ItemType Directory -Force "$avds\cardpotli.avd" | Out-Null
        [IO.File]::WriteAllLines("$avds\cardpotli.avd\config.ini", [string[]](
                'avd.ini.encoding=UTF-8', 'avd.ini.displayname=CardPotli', 'target=android-37.2', 'tag.id=default',
                "image.sysdir.1=$image", 'abi.type=x86_64', 'hw.cpu.arch=x86_64', 'hw.cpu.ncore=4', 'hw.ramSize=4096',
                'disk.dataPartition.size=4G', 'hw.lcd.width=720', 'hw.lcd.height=1560', 'hw.lcd.density=320',
                'hw.keyboard=yes', 'hw.mainKeys=no', 'hw.gpu.enabled=yes', 'hw.gpu.mode=auto', 'hw.audioInput=no',
                'showDeviceFrame=no', 'fastboot.forceFastBoot=yes'))
        [IO.File]::WriteAllLines("$avds\cardpotli.ini", [string[]](
                'avd.ini.encoding=UTF-8', "path=$avds\cardpotli.avd", 'target=android-37.2'))
    }
    # Without this, the emulator opens its window partly below the screen.
    [IO.File]::WriteAllLines("$avds\cardpotli.avd\emulator-user.ini", [string[]]('window.x = 40', 'window.y = 10'))
    # A hidden console of its own, so that closing this window does not close the phone.
    $script:emulator = Start-Process "$env:ANDROID_HOME\emulator\emulator.exe" -WindowStyle Hidden -PassThru `
        -ArgumentList '-avd cardpotli -port 5580 -no-boot-anim -no-metrics'
}

function Wait-LaptopPhone {
    $end = (Get-Date).AddMinutes(4)
    while ("$(Invoke-Adb -s $laptop shell getprop sys.boot_completed)" -ne '1') {
        if ((Get-Date) -gt $end -or ($emulator -and $emulator.HasExited)) {
            Stop-WithHelp 'The laptop phone did not start.',
            'Close its window if it is open, close programs that use much memory, and try again.',
            'If it keeps failing, restart the laptop.'
        }
        Start-Sleep 1
    }
}

function Get-Phones {
    Invoke-Adb devices -l | ForEach-Object {
        if ($_ -match '^(?!emulator-)(.+?)\s+(device|unauthorized|offline)\b(?:.*model:(\S+))?') {
            $id, $state, $model = $Matches[1], $Matches[2], $Matches[3]
            $link = if ($id -match ':|_adb-tls') { 'Wi-Fi' } else { 'USB' }
            [pscustomobject]@{ Id = $id; State = $state; Name = "$model ($link)" }
        }
    }
}

# A phone that was paired earlier connects by itself after a moment.
function Wait-Phones([int]$seconds) {
    $end = (Get-Date).AddSeconds($seconds)
    while (-not ($phones = @(Get-Phones)) -and (Get-Date) -lt $end) { Start-Sleep 1 }
    $phones
}

function Find-Phone {
    while ($true) {
        $phones = @(Wait-Phones 5)
        $ready = @($phones | Where-Object State -eq 'device')
        if ($ready.Count -eq 1) {
            Say "Using $($ready[0].Name)."
            return $ready[0].Id
        }
        if ($ready.Count -gt 1) {
            Say 'More than one phone is connected:'
            for ($i = 0; $i -lt $ready.Count; $i++) { Say "  $($i + 1). $($ready[$i].Name)" }
            $answer = Read-Host 'Type its number and press Enter (Q to stop)'
            if ($answer -match '^\d$' -and $ready[[int]$answer - 1]) { return $ready[[int]$answer - 1].Id }
        } elseif ($phones) {
            Say ''
            Say 'The phone is connected but does not trust this laptop yet.'
            Say 'Unlock it and tap Allow on the question about USB debugging. No question? Unplug it and plug it in again.'
            $answer = Read-Host 'Then press Enter here (Q to stop)'
        } else {
            Say $(if ($explained) { "`nStill no phone. Check the steps above." } else { $connectHelp })
            $explained = $true
            $answer = Read-Host 'Press Enter to look again, W for Wi-Fi, Q to stop'
        }
        if ($answer -eq 'q') { exit 1 }
        if ($answer -eq 'w') { Connect-WiFi }
    }
}

function Connect-WiFi {
    Say ''
    Say 'On the phone: Developer options > Wireless debugging > Pair device with pairing code.'
    Say 'Keep that screen open. It shows a code and an address such as 192.168.1.20:37123.'
    $answer = Read-Host 'Type the address'
    $code = Read-Host 'Type the 6-digit code'
    $result = Invoke-Adb pair $answer.Trim() $code.Trim()
    if ("$result" -notmatch 'Successfully paired') {
        Say "Pairing failed: $result"
        return Say 'The code changes each time. Open the pairing screen again and use the new code and address.'
    }
    Say 'Paired. You do not need to do this again on this phone.'
    if (Wait-Phones 10) { return }
    Say 'Go back one screen on the phone. "IP address & Port" shows another address.'
    $answer = Read-Host 'Type that address'
    Say "$(Invoke-Adb connect $answer.Trim())"
}

# Every version has an app ID of its own, and the file knows it.
function Read-AppId {
    $tools = Get-ChildItem "$env:ANDROID_HOME\build-tools" | Sort-Object { [version]($_.Name -replace '[^\d.].*') } | Select-Object -Last 1
    $script:app = "$(& "$($tools.FullName)\aapt2.exe" dump packagename $apk)".Trim()
    if ($LASTEXITCODE -ne 0 -or -not $app) { Stop-WithHelp "This file is damaged: $apk" }
}

# Gradle usually builds in a second process and talks to it over a connection. Once that connection stayed silent and the
# build failed, and the process keeps up to 2 GB for hours. With exactly these options and Gradle's agent file, it builds
# in one process. Should they ever not fit, for example after an update of Gradle, it goes back to two by itself.
function Invoke-Gradle([string]$task) {
    $options = '-Xms64m -Xmx2g -Dfile.encoding=UTF-8'
    $gradle = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { "$HOME\.gradle" }
    $name = (Get-Content gradle\wrapper\gradle-wrapper.properties) -match '^distributionUrl=' -replace '.*/|\.zip$'
    $agent = Get-ChildItem "$gradle\wrapper\dists\$name\*\*\lib\agents\*.jar" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($agent) { $env:GRADLE_OPTS = "$options `"-javaagent:$($agent.FullName)`"" }
    cmd /c ".\gradlew.bat --no-daemon `"-Dorg.gradle.jvmargs=$options`" -w $task 2>build\errors.txt <nul"
}

function Build-App {
    if ($Version) { return Say "Opening version $Version." }
    Say 'Building the app. The first time takes a few minutes, later times less than a minute.'
    Push-Location $root
    New-Item -ItemType Directory -Force build | Out-Null
    Invoke-Gradle ':app:assembleDebug'
    $ok = $LASTEXITCODE -eq 0
    Pop-Location
    if ($ok) { return }
    $errors = Get-Content "$root\build\errors.txt"
    $lines = @($errors -match '^e: ')
    if (-not $lines) { # Not a mistake in the code, so show Gradle's own explanation.
        $lines = @(("$($errors -join "`n")" -replace '(?s).*?\* What went wrong:\n', '' -replace '(?s)\n\* Try:.*', '') -split "`n")
    }
    Stop-WithHelp (@('The app could not be built, so nothing was installed. The phone still has the version it had before.', '') +
        ($lines -replace '^e: (file:///)?' | Select-Object -First 8) + @('', "Copy these lines to whoever helps you. Everything is in $root\build\errors.txt"))
}

function Install-App([string]$device) {
    Say 'Installing it. If this version is there already, its PIN and cards stay.'
    # Versions such as 0.3 and 0.3.1 share one app. Going back to the older one needs -d.
    [string[]]$options = if ($Version) { '-r', '-d' } else { '-r' }
    $result = Invoke-Adb -s $device install @options $apk
    if ($LASTEXITCODE -eq 0) { return }
    switch -Regex ("$result") {
        'INSTALL_FAILED_UPDATE_INCOMPATIBLE' {
            Stop-WithHelp 'Android refused the update: the installed app has a different signature.',
            'A signature shows who built an app. This PC signs with its own key, so the installed app was built on another PC,',
            "or the key file on this PC was replaced ($env:ANDROID_USER_HOME\debug.keystore).",
            'Nothing was changed and your cards are safe. To keep them, update from the PC that built the installed app.',
            'Uninstalling would allow the new version, but it deletes the PIN and all cards. This script never does that.'
        }
        'INSTALL_FAILED_VERSION_DOWNGRADE' {
            Stop-WithHelp 'The installed app is newer than this one, so Android refused it. Nothing was changed.'
        }
        'INSTALL_FAILED_(USER_RESTRICTED|ABORTED|VERIFICATION_FAILURE)|User restriction' {
            Stop-WithHelp 'The phone refused the install. Nothing was changed.',
            'Unlock the phone, run this again and accept the question that the phone shows.',
            'OPPO: if there is no question, look for "Install via USB" in Developer options and turn it on.',
            'Samsung: turn off Settings > Security and privacy > Auto Blocker.'
        }
        default { Stop-WithHelp (@('The app could not be installed. Nothing was changed. The reason:') + ($result | Select-Object -Last 4)) }
    }
}

function Add-SampleCards([string]$device) {
    if ((Invoke-Adb -s $device shell run-as $app ls no_backup) -contains 'vault') { return }
    $answer = Read-Host 'The app is empty. Fill it with sample cards? Y/N'
    if ("$answer" -notmatch '^\s*y') { return }
    Invoke-Adb -s $device shell am force-stop $app | Out-Null
    $result = "$(Invoke-Adb -s $device shell am broadcast --include-stopped-packages -n "$app/cardpotli.app.SampleCards")"
    if ($result -match 'result=\d, data="(.*)"') { Write-Host $Matches[1] -ForegroundColor Green }
    else { Say "The sample cards could not be added: $result" }
}

function Open-App([string]$device) {
    $result = "$(Invoke-Adb -s $device shell am start -n "$app/cardpotli.app.MainActivity")"
    if ($result -match 'Error') { Stop-WithHelp 'The app is installed but did not open. Open it on the phone.', $result }
}

if ($Version -and -not (Test-Path $apk)) {
    $have = @(Get-ChildItem "$root\versions" -Filter '*.apk' -Recurse | ForEach-Object { $_.Directory.Name }) -join ', '
    Stop-WithHelp "Version $Version is not in the folder $root\versions.", "These are: $have"
}
Set-Tools
if ($Target -eq 'laptop') {
    Start-LaptopPhone
    Build-App
    Read-AppId
    Wait-LaptopPhone
    Install-App $laptop
    Add-SampleCards $laptop
    # Going back by a swipe from the edge, as on phones today, instead of three buttons.
    Invoke-Adb -s $laptop shell 'cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural' | Out-Null
    # Its screen may have been off when the window was closed last time.
    Invoke-Adb -s $laptop shell 'input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard' | Out-Null
    Open-App $laptop
    Say 'Done. The app is open in the phone window. Close that window when you are finished: everything is saved.'
} else {
    $phone = Find-Phone
    Build-App
    Read-AppId
    Install-App $phone
    Open-App $phone
    Say 'Done. The app is open on the phone.'
}
