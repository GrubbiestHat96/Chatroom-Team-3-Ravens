param([string]$Maven = "mvn")

$ErrorActionPreference = "Stop"
& $Maven -f (Join-Path $PSScriptRoot "pom.xml") package dependency:copy-dependencies "-DincludeScope=runtime"
if ($LASTEXITCODE -ne 0) { throw "Maven build failed." }
