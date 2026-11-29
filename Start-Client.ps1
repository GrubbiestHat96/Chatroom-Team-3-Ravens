param(
	[string]$ServerAddress,
	[ValidateRange(1, 65535)]
	[int]$Port = 5000
)

$ErrorActionPreference = "Stop"
$jar = Join-Path $PSScriptRoot "target\chatroom-1.0-SNAPSHOT.jar"
if (-not (Test-Path $jar)) { throw "Run Build-Chat.ps1 first." }
if ($ServerAddress) {
    & java -jar $jar $ServerAddress $Port
} else {
    & java -jar $jar
}
exit $LASTEXITCODE
