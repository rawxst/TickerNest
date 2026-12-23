[CmdletBinding()]
param([switch]$Production, [switch]$Staging, [string]$ConfigPath)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/build-profile.ps1"
$buildProfile = Get-TickerNestBuildProfile -Production:$Production -Staging:$Staging -ConfigPath $ConfigPath
$workspace = $buildProfile.Workspace
$androidBuild = $buildProfile.Build
$androidTools = Join-Path $workspace 'work/android-sdk/build-tools/36.0.0'
$androidJar = Join-Path $workspace 'work/android-sdk/platforms/android-36/android.jar'
$javaBin = (Get-Item (Join-Path $workspace 'work/jdk21/*/bin/java.exe')).Directory.FullName
$nodeBin = Join-Path $workspace 'outputs/stock-tracker/runtime/node.exe'
$output = $buildProfile.Apk
$keystore = $buildProfile.KeyStore
$secretFile = $buildProfile.PasswordFile
function Invoke-BuildTool([string]$command, [string[]]$parameters) {
    & $command @parameters
    if ($LASTEXITCODE -ne 0) {throw "Build failed at $command"}
}

New-Item -ItemType Directory -Force -Path $androidBuild,(Split-Path $output -Parent) | Out-Null
if (!$buildProfile.Fixed) { Invoke-BuildTool $nodeBin @((Join-Path $PSScriptRoot 'bundle.cjs')) }
Push-Location $androidBuild
try {
    $compiler = if ($buildProfile.Fixed) { Join-Path $androidBuild ('compile-' + [Guid]::NewGuid().ToString('N')) } else { $androidBuild }
    $classes = Join-Path $compiler 'classes'
    New-Item -ItemType Directory -Force -Path generated,$classes,dex,assets | Out-Null
    $res = New-TickerNestResources $buildProfile (Join-Path $compiler 'res')
    Invoke-BuildTool "$androidTools/aapt2.exe" @('compile','--dir',$res,'-o','resources.zip')
    Invoke-BuildTool "$androidTools/aapt2.exe" @('link','-o','base.apk','-I',$androidJar,'--manifest',"$PSScriptRoot/AndroidManifest.xml",'-A','assets','--java','generated','resources.zip')
    $sourceFiles = (Get-ChildItem "$PSScriptRoot/java",'generated' -File -Recurse -Filter '*.java').FullName
    Invoke-BuildTool "$javaBin/javac.exe" (@('-encoding','UTF-8','--release','8','-Xlint:-options','-classpath',$androidJar,'-d',$classes) + $sourceFiles)
    Invoke-BuildTool "$javaBin/jar.exe" @('cf','classes.jar','-C',$classes,'.')
    Invoke-BuildTool "$javaBin/java.exe" @('-cp',"$androidTools/lib/d8.jar",'com.android.tools.r8.D8','--min-api','26','--release','--lib',$androidJar,'--output','dex','classes.jar')
    $archive = [System.IO.Compression.ZipFile]::Open((Join-Path $androidBuild 'base.apk'),[System.IO.Compression.ZipArchiveMode]::Update)
    try {
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,(Join-Path $androidBuild 'dex/classes.dex'),'classes.dex',[System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    } finally { $archive.Dispose() }
    Invoke-BuildTool "$androidTools/zipalign.exe" @('-f','4','base.apk','aligned.apk')
    Assert-TickerNestArchive $buildProfile (Join-Path $androidBuild 'aligned.apk')
    if (-not (Test-Path -LiteralPath $keystore)) {
        if ($Production) { throw 'An existing upload key is required for production.' }
        if (Test-Path -LiteralPath $secretFile) { throw 'Restore the missing test key before rebuilding.' }
        New-Item -ItemType Directory -Path (Split-Path $keystore -Parent) -Force | Out-Null
        $secret = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(36))
        [IO.File]::WriteAllText($secretFile, $secret)
        Invoke-BuildTool "$javaBin/keytool.exe" @('-genkeypair','-keystore',$keystore,'-alias','stocktracker','-keyalg','RSA','-keysize','3072','-validity','10000','-dname','CN=Stock Tracker','-storetype','PKCS12','-storepass:file',$secretFile,'-keypass:file',$secretFile)
    }
    $signer = "$androidTools/lib/apksigner.jar"
    Invoke-BuildTool "$javaBin/java.exe" @('-jar',$signer,'sign','--ks',$keystore,'--ks-key-alias',$buildProfile.KeyAlias,'--ks-pass',"file:$secretFile",'--v4-signing-enabled','false','--out','Stock-Tracker.apk','aligned.apk')
    Invoke-BuildTool "$javaBin/java.exe" @('-jar',$signer,'verify','--verbose','--print-certs','Stock-Tracker.apk')
    Invoke-BuildTool "$androidTools/zipalign.exe" @('-c','4','Stock-Tracker.apk')
    Copy-Item -LiteralPath 'Stock-Tracker.apk' -Destination $output -Force
    [IO.File]::WriteAllText((Join-Path $androidBuild 'build-stamp.json'),(Get-TickerNestBuildStamp $buildProfile $androidBuild))
    Get-Item -LiteralPath $output | Select-Object Name,Length
} finally {
    Pop-Location
}
