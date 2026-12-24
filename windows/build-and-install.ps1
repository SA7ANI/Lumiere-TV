<#
.SYNOPSIS
    Builds LumiereTV.apk on Windows, optionally runs checks/tests, and installs/launches on a connected TV or emulator.
#>
param(
    [switch]$Check,
    [switch]$Install
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
$LauncherDir = Join-Path $RepoRoot "launcher"

$ManifestVer = ([regex]::Match((Get-Content (Join-Path $LauncherDir "AndroidManifest.xml") -Raw), 'android:versionName="([^"]+)"')).Groups[1].Value
$WhatsNewVer = ([regex]::Match((Get-Content (Join-Path $LauncherDir "src\com\lumiere\tv\WhatsNew.java") -Raw), 'static final String RELEASE = "([^"]+)"')).Groups[1].Value
if ($ManifestVer -and $WhatsNewVer -and $ManifestVer -ne $WhatsNewVer) {
    throw "Version mismatch: AndroidManifest.xml ($ManifestVer) != WhatsNew.RELEASE ($WhatsNewVer). Update WhatsNew.java for every release!"
}

$Sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
if (!(Test-Path $Sdk)) { throw "Android SDK not found at $Sdk. Set ANDROID_HOME or install Android SDK." }

$BtDir = Get-ChildItem (Join-Path $Sdk "build-tools") | Sort-Object { [version]$_.Name } | Select-Object -Last 1
if (!$BtDir) { throw "No build-tools found under $Sdk\build-tools" }
$BT = $BtDir.FullName

$Jar = Join-Path $Sdk "platforms\android-30\android.jar"
if (!(Test-Path $Jar)) {
    $PlatDir = Get-ChildItem (Join-Path $Sdk "platforms") -Filter "android-3*" | Sort-Object Name | Select-Object -Last 1
    if (!$PlatDir) { throw "No android-3* platform found under $Sdk\platforms" }
    $Jar = Join-Path $PlatDir.FullName "android.jar"
}
$Lambda = Join-Path $BT "core-lambda-stubs.jar"

Write-Host "SDK: $Sdk | build-tools: $($BtDir.Name) | platform: $Jar"

Push-Location $LauncherDir
try {
    python strings_check.py

    [xml]$manifest = Get-Content "AndroidManifest.xml"
    $vn = $manifest.manifest.versionName
    $vc = $manifest.manifest.versionCode

    if (Test-Path build) { Remove-Item -Recurse -Force build }
    New-Item -ItemType Directory -Force -Path build\res, build\gen, build\classes, build\dex, build\test-classes, build\assets\licenses | Out-Null
    Copy-Item -Recurse -Force assets\* build\assets\
    Copy-Item -Force ..\LICENSE, ..\NOTICE build\assets\licenses\
    Copy-Item -Force ..\CHANGELOG.md build\assets\changelog.md

    & "$BT\aapt2.exe" compile --dir res -o build\res\res.zip
    $langs = (python strings_check.py --offered).Trim()
    $flats = @()
    foreach ($l in $langs.Split(" ")) {
        if ($l) {
            & "$BT\aapt2.exe" compile "translations\values-$l\strings.xml" -o build\res\
            $flats += "build\res\values-${l}_strings.arsc.flat"
        }
    }

    & "$BT\aapt2.exe" link -I $Jar -A build\assets --manifest AndroidManifest.xml -o build\base.apk build\res\res.zip @flats --java build\gen --min-sdk-version 25 --target-sdk-version 35 --version-code $vc --version-name $vn --replace-version --auto-add-overlay

    & "$BT\aapt2.exe" dump badging build\base.apk | Out-File -Encoding utf8 build\res\badging.txt
    & "$BT\aapt2.exe" dump resources build\base.apk | Out-File -Encoding utf8 build\res\resources.txt
    python strings_check.py --apk build\res\badging.txt build\res\resources.txt
    if ($LASTEXITCODE -ne 0) { throw "strings_check.py --apk failed" }

    $javaFiles = @(Get-ChildItem -Recurse -Filter *.java src, build\gen | ForEach-Object { $_.FullName })
    javac -nowarn "-Xlint:-options" -source 8 -target 8 -encoding UTF-8 -bootclasspath $Jar -classpath "$Jar;$Lambda" -d build\classes @javaFiles
    if ($LASTEXITCODE -ne 0) { throw "javac failed" }
    python strip_mp.py build\classes
    if ($LASTEXITCODE -ne 0) { throw "strip_mp.py failed" }

    jar cf build\classes.jar -C build\classes .
    java -cp "$BT\lib\d8.jar" com.android.tools.r8.D8 --release --min-api 25 --lib $Jar --output build\dex build\classes.jar
    if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

    Copy-Item -Force build\base.apk build\unsigned.apk
    python -c "import zipfile; z=zipfile.ZipFile('build/unsigned.apk','a'); z.write('build/dex/classes.dex','classes.dex'); z.close()"
    & "$BT\zipalign.exe" -f -p 4 build\unsigned.apk build\aligned.apk

    if (!(Test-Path local.keystore)) {
        keytool -genkeypair -keystore local.keystore -storepass horizon-local -keypass horizon-local -alias local -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Lumiere TV (local build)"
    }
    java -jar "$BT\lib\apksigner.jar" sign --ks local.keystore --ks-pass pass:horizon-local --key-pass pass:horizon-local --out build\LumiereTV.apk build\aligned.apk
    java -jar "$BT\lib\apksigner.jar" verify build\LumiereTV.apk
    Write-Host "Built: $LauncherDir\build\LumiereTV.apk"

    if ($Check) {
        javac -nowarn -encoding UTF-8 -cp "build\classes;$Jar" -d build\test-classes tests\RefreshRegression.java
        Pop-Location
        Push-Location $RepoRoot
        java "-Dfile.encoding=UTF-8" -cp "launcher\build\test-classes;launcher\build\classes;$Jar" com.lumiere.tv.RefreshRegression
        if ($LASTEXITCODE -ne 0) { throw "RefreshRegression failed" }
        python launcher\tests\settings_navigation_probe.py
        if ($LASTEXITCODE -ne 0) { throw "settings_navigation_probe.py failed" }
        python launcher\tests\sleep_timer_probe.py
        if ($LASTEXITCODE -ne 0) { throw "sleep_timer_probe.py failed" }
        python launcher\tests\title_ids_probe.py
        if ($LASTEXITCODE -ne 0) { throw "title_ids_probe.py failed" }
        python launcher\tests\settings_pages_probe.py
        if ($LASTEXITCODE -ne 0) { throw "settings_pages_probe.py failed" }
        python launcher\tests\shelf_stage_probe.py
        if ($LASTEXITCODE -ne 0) { throw "shelf_stage_probe.py failed" }
    }

    if ($Install) {
        $adb = Join-Path $Sdk "platform-tools\adb.exe"
        & $adb install -r (Join-Path $LauncherDir "build\LumiereTV.apk")
        & $adb shell am start -n com.lumiere.tv/.HomeActivity
    }
} finally {
    Pop-Location
}
