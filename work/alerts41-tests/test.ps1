$ErrorActionPreference='Stop'
$jdk=(Get-Item "$PSScriptRoot/../jdk21/*/bin/java.exe").Directory.FullName
$cp="$PSScriptRoot/../four-tests/json.jar;$PSScriptRoot/../android-51/classes;$PSScriptRoot/../android-sdk/platforms/android-36/android.jar"
& "$jdk/javac.exe" --release 8 -Xlint:-options -encoding UTF-8 -classpath $cp -d "$PSScriptRoot/classes" "$PSScriptRoot/AlertTest.java"
if ($LASTEXITCODE) { throw "Alert test compilation failed" }
& "$jdk/java.exe" -classpath "$PSScriptRoot/classes;$cp" AlertTest
if ($LASTEXITCODE) { throw "Alert test failed" }
