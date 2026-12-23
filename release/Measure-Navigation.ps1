# With the emulator at Markets, alternate Watchlist and Markets ten times.
# Captures per-frame timing, not input-to-photon latency. Run twice per build.
param(
    [Parameter(Mandatory)][string]$Adb,
    [Parameter(Mandatory)][string]$Serial,
    [int]$Port=5037
)
$ErrorActionPreference='Stop'
if ($Serial -notmatch '^emulator-\d+$') { throw 'Choose a test emulator.' }
$target=@('-P',"$Port",'-s',$Serial,'shell')
$size=& $Adb @target 'wm size'
if(($size -join ' ') -notmatch '720x1600'){throw 'This script uses a 720 by 1600 portrait test emulator.'}
$activity=& $Adb @target 'dumpsys activity activities' | Select-String 'mFocusedApp='
if(($activity -join ' ') -notmatch 'app\.stocktracker\.india/'){throw 'Open TickerNest at Markets before running this script.'}
$probe='dumpsys gfxinfo app.stocktracker.india'
$commands="$probe reset >/dev/null; sleep 0.15; "
foreach($x in @(220,80)*5) {
    $commands+="echo TAP; input tap $x 1450; sleep 0.85; $probe framestats; $probe reset >/dev/null; "
}
$log=& $Adb @target $commands
if($LASTEXITCODE -ne 0){throw 'Frame capture failed'}
$samples=($log -join "`n") -split '(?m)^TAP\s*$' | Select-Object -Skip 1
$n=0
foreach($sample in $samples) {
    $n++
    $frames=foreach($line in $sample.Split("`n")) {
        if($line -notmatch '^\d+,'){continue}
        $fields=$line.Split(',')
        $vsync=[long]$fields[2]
        $complete=[long]$fields[16]
        if($complete -gt $vsync -and $complete -lt 1e17){($complete-$vsync)/1e6}
    }
    if(!$frames){throw "No frame measurements for switch $n"}
    [pscustomobject]@{
        Switch=$n
        Tab=if($n%2){'Watchlist'}else{'Markets'}
        Frames=@($frames).Count
        SlowestFrameMs=[math]::Round(($frames | Measure-Object -Maximum).Maximum,1)
    }
}
