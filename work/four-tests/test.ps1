$ErrorActionPreference='Stop'
$jdk=(Get-Item "$PSScriptRoot/../jdk21/*/bin/java.exe").Directory.FullName
$inputs=(Get-ChildItem "$PSScriptRoot/*.java").FullName
$orgJson=Join-Path $PSScriptRoot 'json.jar'
if(-not (Test-Path -LiteralPath $orgJson)) { throw 'Place org.json version 20250517 at work/four-tests/json.jar.' }
& "$jdk/javac.exe" --release 8 -encoding UTF-8 -classpath $orgJson -d $PSScriptRoot "$PSScriptRoot/../android-src/java/StockBook.java" @inputs
if($LASTEXITCODE -ne 0){throw 'Test compilation failed'}
& "$jdk/java.exe" -classpath "$PSScriptRoot;$orgJson" app.stocktracker.india.StockBookTest
if($LASTEXITCODE -ne 0){throw 'StockBook test failed'}
