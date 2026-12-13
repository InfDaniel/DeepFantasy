[CmdletBinding()]
param([switch]$LaunchDesktop)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    $apk = $null
    foreach ($entry in Get-Content -LiteralPath 'dist/SHA256SUMS.txt') {
        if ($entry -notmatch '^([a-f0-9]{64})  ([A-Za-z0-9.\-]+)$') { throw 'Invalid checksum entry' }
        if ((Get-FileHash -LiteralPath (Join-Path 'dist' $Matches[2])).Hash -ne $Matches[1]) { throw "Checksum mismatch $entry" }
        Write-Output "Checksum verified $($Matches[2])"
        if ($Matches[2].EndsWith('-debug.apk')) { $apk = Join-Path 'dist' $Matches[2] }
    }
    if ($apk) {
        $androidSdk = if (Test-Path '.tools/android-sdk') { (Resolve-Path '.tools/android-sdk').Path } else { $env:ANDROID_HOME }
        $jdk = Get-ChildItem -Path '.tools/jdk-21*' -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($jdk) { $env:JAVA_HOME = $jdk.FullName }
        $androidTools = Join-Path $androidSdk 'build-tools/35.0.0'
        & (Join-Path $androidTools 'apksigner.bat') verify --verbose $apk
        if ($LASTEXITCODE) { throw 'APK signature verification failed' }
        & (Join-Path $androidTools 'zipalign.exe') -c -P 16 4 $apk
        if ($LASTEXITCODE) { throw 'APK alignment verification failed' }
        & (Join-Path $androidTools 'aapt2.exe') dump badging $apk | Select-String '^(package:|sdkVersion:|targetSdkVersion:|launchable-activity:|native-code:)'
        if ($LASTEXITCODE) { throw 'Invalid Android manifest' }
    }
    if ($LaunchDesktop) {
        $evidenceDir = New-Item -ItemType Directory -Force 'build/verification'
        $exe = (Resolve-Path 'desktopApp/build/compose/binaries/main/app/DeepFantasy/DeepFantasy.exe').Path
        foreach ($screen in @('library', 'settings', 'models', 'narrow', 'story', 'lobby', 'worlds', 'create', 'create-fr', 'create-de', 'create-narrow')) {
            $entryPoint = switch ($screen) {
                'create' { '--verify-create' }
                'create-fr' { '--verify-create-fr' }
                'create-de' { '--verify-create-de' }
                'create-narrow' { '--verify-create-narrow' }
                'settings' { '--verify-settings' }
                'models' { '--verify-models' }
                'narrow' { '--verify-narrow' }
                'story' { '--verify-story' }
                'lobby' { '--verify-lobby' }
                'worlds' { '--verify-worlds' }
                default { '--verify-launch' }
            }
            $capture = Join-Path $evidenceDir.FullName ('desktop-' + $screen + '-' + [guid]::NewGuid().ToString() + '.png')
            $app = Start-Process -FilePath $exe -ArgumentList @($entryPoint, ('"{0}"' -f $capture)) -WindowStyle Hidden -PassThru
            if (!$app.WaitForExit(45000)) { $app.Kill(); throw 'Desktop launch timed out' }
            if ($app.ExitCode -ne 0 -or !(Test-Path -LiteralPath $capture)) { throw 'Desktop launch verification failed' }
            Add-Type -AssemblyName System.Drawing
            $bitmap = [Drawing.Bitmap]::new($capture)
            try {
                if ($bitmap.Width -lt 300 -or $bitmap.Height -lt 300) { throw 'Incomplete capture' }
                $colors = [Collections.Generic.HashSet[int]]::new()
                for ($y = 8; $y -lt $bitmap.Height; $y += 13) {
                    for ($x = 8; $x -lt $bitmap.Width; $x += 13) {
                        [void]$colors.Add($bitmap.GetPixel($x, $y).ToArgb())
                    }
                }
                if ($colors.Count -lt 16) { throw 'Empty desktop capture' }
            } finally { $bitmap.Dispose() }
            Write-Output "Desktop $screen rendered to $capture"
        }
    }
} finally { Pop-Location }
