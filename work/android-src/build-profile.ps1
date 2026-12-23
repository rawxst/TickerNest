# Shared by both packaging steps. Keep release inputs outside the source tree.
function Test-PublisherHost([string]$HostName) {
    return ($HostName -match '^[a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,}$' -and
        $HostName -notmatch '(^|\.)(localhost|local|internal|invalid|test|example|example\.(com|net|org))$')
}

function Get-PrivateBuildFile([string]$Path, [string]$Label, [string]$Workspace) {
    if (!$Path -or !(Test-Path -LiteralPath $Path -PathType Leaf)) { throw "Missing $Label file." }
    $item = Get-Item -LiteralPath $Path -Force
    if (!$item.Length) { throw "Empty $Label file." }
    foreach ($folder in @($PSScriptRoot, (Join-Path $Workspace 'outputs'))) {
        if ($item.FullName.StartsWith($folder + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
            throw "Keep $Label outside android-src and outputs."
        }
    }
    return $item.FullName
}

function Get-TickerNestBuildProfile {
    param([switch]$Production, [switch]$Staging, [string]$ConfigPath)
    if ($Production -and $Staging) { throw 'Choose one build mode.' }
    if ($ConfigPath -and !$Production) { throw 'ConfigPath requires Production.' }
    $workspace = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
    $suffix = ''
    $settings = [ordered]@{market_server=''; privacy_url=''; publisher_name=''; support_email=''}
    $signing = Join-Path $workspace 'work/android-signing'
    $keyStore = Join-Path $signing 'tracker.p12'
    $passwordFile = Join-Path $signing 'keystore.pass'
    $keyAlias = 'stocktracker'
    if ($Staging) {
        $suffix = '-staging'
        $settings.market_server = 'https://feed.tickernest.invalid'
        $settings.privacy_url = 'https://tickernest.invalid/privacy'
        $settings.publisher_name = 'TickerNest staging'
        $settings.support_email = 'support@tickernest.invalid'
    }
    if ($Production) {
        $suffix = '-production'
        $configFile = Get-PrivateBuildFile $ConfigPath 'production configuration' $workspace
        try { $config = [IO.File]::ReadAllText($configFile) | ConvertFrom-Json -AsHashtable -ErrorAction Stop }
        catch { throw 'Invalid production JSON.' }
        if ($config -isnot [Collections.IDictionary]) { throw 'Production JSON must be an object.' }
        $fields = @($settings.Keys) + @('keyStore','passwordFile','keyAlias')
        $confirmations = @('dataRightsConfirmed','artworkRightsConfirmed','privacyPublished')
        foreach ($name in $config.Keys) {
            if ($name -cnotin ($fields + $confirmations)) { throw 'Unknown production field. Use production.example.json.' }
        }
        foreach ($name in $fields) {
            $value = $config[$name]
            if ($value -isnot [string] -or !$value.Trim() -or $value -match '[\x00-\x1f]') {
                throw "Missing or invalid production field $name."
            }
            if ($settings.Contains($name)) { $settings[$name] = $value.Trim() }
        }
        foreach ($name in $confirmations) {
            if ($config[$name] -isnot [bool] -or !$config[$name]) { throw "Missing publisher confirmation $name." }
        }
        foreach ($name in 'market_server','privacy_url') {
            $uri = $null
            $raw = $settings[$name]
            if (![Uri]::TryCreate($raw,[UriKind]::Absolute,[ref]$uri) -or $uri.Scheme -ne 'https' -or
                $raw -match '[\\\s@?#]' -or $uri.UserInfo -or $uri.Port -eq 0 -or !(Test-PublisherHost $uri.IdnHost)) {
                throw "$name must use a public HTTPS domain without credentials, query or fragment."
            }
            $settings[$name] = $uri.AbsoluteUri
        }
        $settings.market_server = $settings.market_server.TrimEnd('/')
        if ($settings.market_server -match '/v1$') { throw 'Use the service base URL without /v1.' }
        if ($settings.publisher_name -match '^(?:placeholder|your (publisher|company|name)|todo|tbd|\[|<)') {
            throw 'Supply the publisher name shown to users.'
        }
        $email = $settings.support_email
        if ($email -notmatch '^[a-z0-9_+.-]+@([^@]+)$' -or !(Test-PublisherHost $Matches[1])) {
            throw 'Supply a support email at a public domain.'
        }
        foreach ($name in 'keyStore','passwordFile') {
            if (![IO.Path]::IsPathFullyQualified($config[$name])) { throw "Use an absolute path for $name." }
        }
        $keyStore = Get-PrivateBuildFile $config.keyStore 'signing key' $workspace
        $passwordFile = Get-PrivateBuildFile $config.passwordFile 'password' $workspace
        $keyAlias = $config.keyAlias.Trim()
        if ($keyAlias.StartsWith('-')) { throw 'Invalid signing key alias.' }
    }
    $prefix = Join-Path $workspace ("outputs/TickerNest-5.0" + $suffix)
    [pscustomobject]@{
        Workspace = $workspace
        Build = Join-Path $workspace ("work/android-50" + $suffix)
        Apk = $prefix + '.apk'
        Bundle = $prefix + '.aab'
        Fixed = [bool]($Staging -or $Production)
        Settings = $settings
        KeyStore = $keyStore
        PasswordFile = $passwordFile
        KeyAlias = $keyAlias
    }
}

function New-TickerNestResources($buildProfile, [string]$Destination) {
    $source = Join-Path $PSScriptRoot 'res'
    if (!$buildProfile.Fixed) {
        [xml]$defaults = Get-Content -LiteralPath "$source/values/app.xml" -Raw
        if ($defaults.SelectSingleNode('/resources/string[@name="market_server"]').InnerText) {
            throw 'Keep market_server empty in source. Use Production or Staging to pin a server.'
        }
        return $source
    }
    # Start from a fresh resource tree, keeping brand assets owned by other companies out.
    New-Item -ItemType Directory -Path $Destination -ErrorAction Stop | Out-Null
    foreach ($file in Get-ChildItem -LiteralPath $source -Recurse -File) {
        if ($file.Name -like 'company_*') { continue }
        $target = Join-Path $Destination ([IO.Path]::GetRelativePath($source,$file.FullName))
        [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target)) | Out-Null
        Copy-Item -LiteralPath $file.FullName -Destination $target
    }
    $inputXml = Join-Path $Destination 'values/app.xml'
    [xml]$xml = Get-Content -LiteralPath $inputXml -Raw
    foreach ($name in $buildProfile.Settings.Keys) {
        $node = $xml.SelectSingleNode("/resources/string[@name='$name']")
        $node.SetAttribute('formatted','false')
        # XML handles markup. Quotes and slashes within the Android string have separate syntax.
        $node.InnerText = '"' + $buildProfile.Settings[$name].Replace('\','\\').Replace('"','\"') + '"'
    }
    $xml.Save($inputXml)
    return $Destination
}

function Assert-TickerNestArchive($buildProfile, [string]$Path, [switch]$Bundle) {
    $archive = [IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $root = if ($Bundle) { 'base/' } else { '' }
        $assets = @($archive.Entries | Where-Object { $_.FullName.StartsWith($root+'assets/') -and $_.Name })
        if ($buildProfile.Fixed) {
            if ($assets.Count -or ($archive.Entries.FullName -match '(^|/)res/[^/]+/company_')) {
                throw 'Fixed-server package contains development feed assets or company logos.'
            }
        } elseif ($assets.Count -ne 6) { throw 'Expected six development assets.' }
    } finally { $archive.Dispose() }
}

function Get-TickerNestBuildStamp($buildProfile, [string]$Build) {
    # Prevent combining an old APK with changed resources, metadata or upload key.
    [ordered]@{
        settings = $buildProfile.Settings
        manifest = (Get-FileHash -LiteralPath "$PSScriptRoot/AndroidManifest.xml").Hash
        resources = (Get-FileHash -LiteralPath "$Build/resources.zip").Hash
        apk = (Get-FileHash -LiteralPath $buildProfile.Apk).Hash
        signer = (Get-FileHash -LiteralPath $buildProfile.KeyStore).Hash
        alias = $buildProfile.KeyAlias
    } | ConvertTo-Json -Compress
}
