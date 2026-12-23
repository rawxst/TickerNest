# Run after build.ps1 so the DEX, linked resources, manifest and assets are from the same release.
[CmdletBinding()]
param([switch]$ValidateOnly, [string]$BuildRoot, [switch]$Production, [switch]$Staging, [string]$ConfigPath)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/build-profile.ps1"
$buildProfile = Get-TickerNestBuildProfile -Production:$Production -Staging:$Staging -ConfigPath $ConfigPath
$workspace = $buildProfile.Workspace
if (-not $BuildRoot) { $BuildRoot = $buildProfile.Build }
$build = (Resolve-Path -LiteralPath $BuildRoot).Path
$tools = Join-Path $workspace 'work/android-sdk/build-tools/36.0.0'
$androidJar = Join-Path $workspace 'work/android-sdk/platforms/android-36/android.jar'
$javaBin = (Get-Item (Join-Path $workspace 'work/jdk21/*/bin/java.exe')).Directory.FullName
$bundletool = Join-Path $workspace 'work/bundletool.jar'
$keystore = $buildProfile.KeyStore
$secretFile = $buildProfile.PasswordFile
$dest = $buildProfile.Bundle
$manifest = Join-Path $PSScriptRoot 'AndroidManifest.xml'
$resources = Join-Path $build 'resources.zip'
$assets = Join-Path $build 'assets'
$dex = Join-Path $build 'dex/classes.dex'

function Invoke-ReleaseTool([string]$program, [string[]]$parameters) {
    & $program @parameters
    if ($LASTEXITCODE -ne 0) { throw "Bundle build failed at $program" }
}

foreach ($path in @($androidJar,$bundletool,$keystore,$secretFile,$manifest,$resources,$assets,$dex)) {
    if (-not (Test-Path -LiteralPath $path)) { throw "Missing build input $path" }
}
$stamp = Join-Path $build 'build-stamp.json'
if (!(Test-Path -LiteralPath $stamp) -or [IO.File]::ReadAllText($stamp) -cne (Get-TickerNestBuildStamp $buildProfile $build)) {
    throw 'Rebuild the APK in the same mode with the same configuration before making the bundle.'
}

# Link a protobuf base module, keeping all credentials outside of the module staging directory.
$stage = Join-Path $build ("bundle-" + [Guid]::NewGuid().ToString('N'))
$module = Join-Path $stage 'module'
New-Item -ItemType Directory -Path $module -Force | Out-Null
$proto = Join-Path $stage 'linked.zip'
Invoke-ReleaseTool "$tools/aapt2.exe" @('link','--proto-format','-o',$proto,'-I',$androidJar,
    '--manifest',$manifest,'-A',$assets,$resources)
[IO.Compression.ZipFile]::ExtractToDirectory($proto,$module)
New-Item -ItemType Directory -Path "$module/manifest","$module/dex" | Out-Null
Move-Item -LiteralPath "$module/AndroidManifest.xml" -Destination "$module/manifest/AndroidManifest.xml"
Copy-Item -LiteralPath $dex -Destination "$module/dex/classes.dex"
$base = Join-Path $stage 'base.zip'
$unsigned = Join-Path $stage 'unsigned.aab'
$signed = Join-Path $stage 'signed.aab'
Invoke-ReleaseTool "$javaBin/jar.exe" @('cfM',$base,'-C',$module,'.')
Invoke-ReleaseTool "$javaBin/java.exe" @('-jar',$bundletool,'build-bundle',"--modules=$base","--output=$unsigned")
Assert-TickerNestArchive $buildProfile $unsigned -Bundle
Invoke-ReleaseTool "$javaBin/jarsigner.exe" @('-keystore',$keystore,'-storetype','PKCS12',
    '-storepass:file',$secretFile,'-keypass:file',$secretFile,'-signedjar',$signed,$unsigned,$buildProfile.KeyAlias)
Invoke-ReleaseTool "$javaBin/jarsigner.exe" @('-verify',$signed)
Invoke-ReleaseTool "$javaBin/java.exe" @('-jar',$bundletool,'validate',"--bundle=$signed")
if (-not $ValidateOnly) {
    # A failed or interrupted APK build may leave an earlier signed file in outputs.
    # Verify both deliverables before replacing the published bundle.
    function Get-EntryDigest($entry) {
        $stream = $entry.Open()
        try { (Get-FileHash -Algorithm SHA256 -InputStream $stream).Hash }
        finally { $stream.Dispose() }
    }
    $apk = [IO.Compression.ZipFile]::OpenRead($buildProfile.Apk)
    $bundle = [IO.Compression.ZipFile]::OpenRead($signed)
    try {
        $names = @('classes.dex') + @(Get-ChildItem -LiteralPath $assets -File | ForEach-Object { 'assets/' + $_.Name })
        foreach ($name in $names) {
            $path = if ($name -eq 'classes.dex') { 'base/dex/classes.dex' } else { 'base/' + $name }
            $left = $apk.GetEntry($name)
            $right = $bundle.GetEntry($path)
            if (!$left -or !$right -or (Get-EntryDigest $left) -ne (Get-EntryDigest $right)) {
                throw "APK and bundle differ at $name. Rebuild the APK before packaging."
            }
        }
        "Matched DEX and $($names.Count - 1) assets in the APK and bundle."
    } finally {
        $apk.Dispose()
        $bundle.Dispose()
    }
    Copy-Item -LiteralPath $signed -Destination $dest -Force
    Get-Item -LiteralPath $dest | Select-Object Name,Length
}
