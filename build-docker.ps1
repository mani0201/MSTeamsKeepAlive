# Builds the debug APK inside the cimg/android Docker image (no local JDK or Android SDK needed).
# Usage:  .\build-docker.ps1            -> app\build\outputs\apk\debug\app-debug.apk
#         .\build-docker.ps1 release    -> app\build\outputs\apk\release\app-release.apk
param([string]$Variant = "debug")

$task = if ($Variant -eq "release") { "assembleRelease" } else { "assembleDebug" }
$project = $PSScriptRoot

docker run --rm -u root `
    -e GRADLE_USER_HOME=/gcache `
    -v "${project}:/project" `
    -v teamskeepalive-gradle:/gcache `
    -w /project `
    cimg/android:2024.11 `
    gradle --no-daemon $task

if ($LASTEXITCODE -eq 0) {
    Get-ChildItem "$project\app\build\outputs\apk\$Variant\*.apk" | Select-Object FullName, Length
}
