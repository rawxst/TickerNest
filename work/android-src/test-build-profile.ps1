# Offline regression checks. This script never opens a real signing key.
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/build-profile.ps1"
function Assert-Rejected([scriptblock]$Action, [string]$Reason) {
    try { & $Action | Out-Null } catch { return }
    throw "Accepted invalid input for $Reason"
}
function Write-ProbeArchive([string]$Path, [string[]]$Entries) {
    $zip = [IO.Compression.ZipFile]::Open($Path,[IO.Compression.ZipArchiveMode]::Create)
    try { foreach ($name in $Entries) { [void]$zip.CreateEntry($name) } }
    finally { $zip.Dispose() }
}

$tempRoot = (Resolve-Path -LiteralPath ([IO.Path]::GetTempPath())).Path
$leaf = 'tickernest-profile-' + [Guid]::NewGuid().ToString('N')
$temp = Join-Path $tempRoot $leaf
New-Item -ItemType Directory -Path $temp | Out-Null
try {
    Assert-Rejected { Get-TickerNestBuildProfile -Production } 'missing configuration'
    Assert-Rejected { Get-TickerNestBuildProfile -Staging -Production } 'mixed modes'
    Assert-Rejected { Get-TickerNestBuildProfile -ConfigPath 'unused.json' } 'misplaced configuration'
    $test = Get-TickerNestBuildProfile
    $staging = Get-TickerNestBuildProfile -Staging
    if ($test.Fixed -or !$staging.Fixed -or $test.Build -eq $staging.Build -or $test.Apk -eq $staging.Apk) {
        throw 'Staging and development must be isolated.'
    }

    $file = Join-Path $temp 'probe.json'
    $valid = @{
        market_server='https://feed.publisher.dev/'; privacy_url='https://publisher.dev/privacy'
        publisher_name="T & J's test"; support_email='support@publisher.dev'
        keyStore="$temp/mock.file"; passwordFile="$temp/mock.password"; keyAlias='fake'
        dataRightsConfirmed=$true; artworkRightsConfirmed=$true; privacyPublished=$true
    }
    [IO.File]::WriteAllText($valid.keyStore,'Placeholder for path validation')
    [IO.File]::WriteAllText($valid.passwordFile,'Placeholder for path validation')
    $valid | ConvertTo-Json | Set-Content -LiteralPath $file
    $release = Get-TickerNestBuildProfile -Production -ConfigPath $file
    if (!$release.Fixed -or $release.Settings.market_server -ne 'https://feed.publisher.dev' -or
        $release.Apk -in @($staging.Apk,$test.Apk)) { throw 'Invalid production profile.' }
    $res = New-TickerNestResources $release "$temp/res"
    if (Get-ChildItem -LiteralPath $res -Recurse -Filter 'company_*') { throw 'Found a company logo.' }
    [xml]$xml = Get-Content -LiteralPath "$res/values/app.xml" -Raw
    foreach ($name in $release.Settings.Keys) {
        if ($xml.SelectSingleNode("/resources/string[@name='$name']").InnerText -cne ('"'+$release.Settings[$name]+'"')) {
            throw "Wrong generated resource $name."
        }
    }
    foreach ($pair in @(
        @('market_server','https://example.com'), @('market_server','https://localhost'),
        @('market_server','https://server.invalid'), @('market_server','http://feed.publisher.dev'),
        @('market_server','https://feed.publisher.dev/v1'), @('market_server','https://feed.publisher.dev?key=abc'),
        @('market_server','https://user:password@feed.publisher.dev'), @('privacy_url','https://192.168.1.1/'),
        @('publisher_name',''), @('keyStore',"$temp/missing"), @('passwordFile','relative'),
        @('keyAlias',''), @('privacyPublished','false'), @('artworkRightsConfirmed',$false),
        @('dataRightsConfirmed','true'), @('support_email','user@example.com'), @('support_email','abc'),
        @('support_email','name@localhost'), @('extra','unknown')
    )) {
        $config = $valid.Clone()
        $config[$pair[0]] = $pair[1]
        $config | ConvertTo-Json | Set-Content -LiteralPath $file
        Assert-Rejected { Get-TickerNestBuildProfile -Production -ConfigPath $file } $pair[0]
    }
    Write-ProbeArchive "$temp/fixed.zip" @('classes.dex')
    Write-ProbeArchive "$temp/scripts.zip" @('assets/engine.html')
    Write-ProbeArchive "$temp/logo.zip" @('base/res/drawable-nodpi-v4/company_xyz.webp')
    Assert-TickerNestArchive $release "$temp/fixed.zip"
    Assert-Rejected { Assert-TickerNestArchive $release "$temp/scripts.zip" } 'development scripts in APK'
    Assert-Rejected { Assert-TickerNestArchive $staging "$temp/logo.zip" -Bundle } 'company logo in bundle'
    'PASS build profiles, 22 rejected inputs, generated release resources and package exclusions'
} finally {
    $resolved = (Resolve-Path -LiteralPath $temp).Path
    if ($resolved -ne (Join-Path $tempRoot $leaf) -or (Get-Item -LiteralPath $resolved).LinkType) {
        throw 'Unexpected test folder. Cleanup skipped.'
    }
    Remove-Item -LiteralPath $resolved -Recurse -Force
}
