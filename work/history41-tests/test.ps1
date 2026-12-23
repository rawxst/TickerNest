param([string]$JsonJar = "$PSScriptRoot/../four-tests/json.jar")
$ErrorActionPreference = 'Stop'
$jdk = (Get-ChildItem "$PSScriptRoot/../jdk21" -Directory | Select-Object -First 1).FullName
$classes = "$PSScriptRoot/classes"
$inputs = (Get-ChildItem "$PSScriptRoot/*.java").FullName
& "$jdk/bin/javac.exe" --release 8 -Xlint:-options -encoding UTF-8 -classpath $JsonJar -d $classes "$PSScriptRoot/../android-src/java/HistoryCache.java" @inputs
if ($LASTEXITCODE) { throw "Test compilation failed" }
& "$jdk/bin/java.exe" -classpath "$classes;$JsonJar" app.stocktracker.india.HistoryCacheTest
if ($LASTEXITCODE) { throw "Test failed" }
