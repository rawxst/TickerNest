$ErrorActionPreference='Stop'
$jdk=(Get-Item "$PSScriptRoot/../jdk21/*/bin/java.exe").Directory.FullName
$cp="$PSScriptRoot/../four-tests/json.jar;$PSScriptRoot/../android-51/classes;$PSScriptRoot/../android-sdk/platforms/android-36/android.jar"
& "$jdk/javac.exe" --release 8 -Xlint:-options -encoding UTF-8 -classpath $cp -d "$PSScriptRoot/classes" "$PSScriptRoot/PreviewTest.java" "$PSScriptRoot/DeviceQuoteTest.java" "$PSScriptRoot/HostedDataTest.java"
if ($LASTEXITCODE) { throw "Preview test compilation failed" }
& "$jdk/java.exe" -classpath "$PSScriptRoot/classes;$cp" PreviewTest
if ($LASTEXITCODE) { throw "Preview test failed" }
& "$jdk/java.exe" -classpath "$PSScriptRoot/classes;$cp" app.stocktracker.india.DeviceQuoteTest
if ($LASTEXITCODE) { throw "Background grouping failed" }
& "$jdk/java.exe" -classpath "$PSScriptRoot/classes;$cp" app.stocktracker.india.HostedDataTest
if ($LASTEXITCODE) { throw "Hosted data test failed" }
