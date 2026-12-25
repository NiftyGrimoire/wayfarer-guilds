$ErrorActionPreference = "Stop"
Push-Location (Split-Path $PSScriptRoot -Parent)
$out = Join-Path ([System.IO.Path]::GetTempPath()) ("wayfarer-test-" + [guid]::NewGuid())
try {
    New-Item -ItemType Directory -Path $out | Out-Null
    $files = @(Get-ChildItem app/src/main/java/com/wayfarer/guilds/core,app/src/main/java/com/wayfarer/guilds/net -Recurse -Filter *.java | ForEach-Object FullName)
    & javac --release 17 -d $out @files tests/SmokeTest.java tests/RulesTest.java tests/DominionTest.java tests/ExpansionTest.java
    if ($LASTEXITCODE -ne 0) { throw "Compilation failed" }
    & java -cp $out RulesTest
    if ($LASTEXITCODE -ne 0) { throw "Rules tests failed" }
    & java -cp $out DominionTest
    if ($LASTEXITCODE -ne 0) { throw "Dominion card tests failed" }
    & java -cp $out ExpansionTest
    if ($LASTEXITCODE -ne 0) { throw "Expansion card tests failed" }
    & java -cp $out SmokeTest
    if ($LASTEXITCODE -ne 0) { throw "Tests failed" }
} finally {
    Remove-Item -Path $out -Force -Recurse -ErrorAction SilentlyContinue
    Pop-Location
}
