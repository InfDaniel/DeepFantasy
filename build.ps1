[CmdletBinding()]
param(
    [switch]$DesktopOnly,
    [switch]$Offline,
    [string]$LocalTestModel
)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    $projectJdk = Get-ChildItem -Path '.tools/jdk-21*' -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($projectJdk) { $env:JAVA_HOME = $projectJdk.FullName }
    if (!$env:JAVA_HOME -or !(Test-Path (Join-Path $env:JAVA_HOME 'bin/jpackage.exe'))) {
        throw 'Set JAVA_HOME to JDK 21.'
    }
    if (!$env:ANDROID_HOME -and (Test-Path -LiteralPath '.tools/android-sdk/platforms/android-35/android.jar')) {
        $env:ANDROID_HOME = (Resolve-Path -LiteralPath '.tools/android-sdk').Path
    }
    if (Test-Path -LiteralPath '.tools/gradle-home') { $env:GRADLE_USER_HOME = (Resolve-Path '.tools/gradle-home').Path }
    $env:DEEPFANTASY_TEST_MODEL = $LocalTestModel
    $tasks = @(':host:test', ':desktopApp:createDistributable', ':desktopApp:packageMsi')
    if (!$DesktopOnly) { $tasks += @('-Pandroid=true', ':androidApp:assembleDebug', ':androidApp:assembleRelease') }
    if ($Offline) { $tasks += '--offline' }
    $gradle = if (Test-Path -LiteralPath '.tools/gradle-8.13/bin/gradle.bat') { '.\.tools\gradle-8.13\bin\gradle.bat' } else { '.\gradlew.bat' }
    & $gradle --console=plain @tasks
    if ($LASTEXITCODE) { throw "Gradle exited with code $LASTEXITCODE" }
    $out = New-Item -ItemType Directory -Force 'dist'
    $version = '0.0.1'
    $artifacts = @("desktopApp/build/compose/binaries/main/msi/DeepFantasy-$version.msi")
    if (!$DesktopOnly) {
        $artifacts += 'androidApp/build/outputs/apk/debug/androidApp-debug.apk'
        # Keep unsigned release builds in Gradle's output directory. Only installers go in dist.
        if ($env:DEEPFANTASY_KEYSTORE) { $artifacts += 'androidApp/build/outputs/apk/release/androidApp-release.apk' }
    }
    $sums = foreach ($source in $artifacts) {
        $name = [IO.Path]::GetFileName($source).Replace('androidApp-', "DeepFantasy-$version-")
        $destination = Join-Path $out.FullName $name
        Copy-Item -LiteralPath $source -Destination $destination -Force
        if ((Get-FileHash -LiteralPath $source).Hash -ne (Get-FileHash -LiteralPath $destination).Hash) { throw "Copy verification failed: $name" }
        '{0}  {1}' -f (Get-FileHash -LiteralPath $destination).Hash.ToLowerInvariant(), $name
    }
    if ($DesktopOnly) {
        $androidSums = Get-ChildItem -LiteralPath $out.FullName -Filter "DeepFantasy-$version-*.apk" -File |
            Where-Object { $_.Name -in @("DeepFantasy-$version-debug.apk", "DeepFantasy-$version-release.apk") } |
            Sort-Object Name | ForEach-Object {
                '{0}  {1}' -f (Get-FileHash -LiteralPath $_.FullName).Hash.ToLowerInvariant(), $_.Name
            }
        $sums = @($sums) + @($androidSums)
    }
    $sums | Set-Content -LiteralPath (Join-Path $out.FullName 'SHA256SUMS.txt') -Encoding ascii
    $sums
} finally { Pop-Location }
