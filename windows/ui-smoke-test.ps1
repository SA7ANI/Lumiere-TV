param(
    [string]$Serial = "emulator-5554"
)

$ErrorActionPreference = "Stop"

function Key([int]$code, [int]$waitMs = 350) {
    adb -s $Serial shell input keyevent $code | Out-Null
    Start-Sleep -Milliseconds $waitMs
}

Write-Host "Running Lumiere TV UI smoke test on $Serial..."
adb -s $Serial wait-for-device | Out-Null
adb -s $Serial logcat -c
adb -s $Serial shell dumpsys gfxinfo com.lumiere.tv reset | Out-Null

# 1. Home navigation
adb -s $Serial shell am start -n com.lumiere.tv/.HomeActivity | Out-Null
Start-Sleep -Seconds 3
Key 22 400 # DPAD_RIGHT
Key 22 400 # DPAD_RIGHT
Key 21 400 # DPAD_LEFT
Key 20 500 # DPAD_DOWN
Key 20 500 # DPAD_DOWN
Key 19 500 # DPAD_UP

# 2. Settings navigation
adb -s $Serial shell am start -n com.lumiere.tv/.SettingsActivity | Out-Null
Start-Sleep -Seconds 2
Key 20 350 # DPAD_DOWN
Key 20 350 # DPAD_DOWN
Key 22 350 # DPAD_RIGHT
Key 20 350 # DPAD_DOWN
Key 4  500 # BACK

# 3. Return to Home and exercise Spotlight / shelves
Key 20 400 # DPAD_DOWN
Key 22 400 # DPAD_RIGHT
Key 23 500 # DPAD_CENTER
Key 4  500 # BACK

$crashes = adb -s $Serial logcat -d -s AndroidRuntime:E | Select-String -Pattern "FATAL EXCEPTION"
if ($crashes) {
    adb -s $Serial logcat -d -t 60 AndroidRuntime:E *:S
    throw "UI smoke test detected fatal crash!"
}

$gfx = adb -s $Serial shell dumpsys gfxinfo com.lumiere.tv
$gfx | Select-String -Pattern "Total frames rendered|Janky frames|Total attached Views" -Context 0,1
Write-Host "PASS: UI smoke test completed with 0 fatal crashes."
