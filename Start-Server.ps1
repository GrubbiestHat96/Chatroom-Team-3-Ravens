param(
    [ValidateRange(1, 65535)]
    [int]$Port = 5001,
    [string]$KafkaBroker = "localhost:9092"
)

$ErrorActionPreference = "Stop"
$target = Join-Path $PSScriptRoot "target"
$jar = Join-Path $target "chatroom-1.0-SNAPSHOT.jar"
$dependencies = Join-Path $target "dependency"
if (-not (Test-Path (Join-Path $dependencies "kafka-clients-4.1.2.jar"))) {
    throw "Run Build-Chat.ps1 before starting the Kafka chat server."
}

Write-Host "Starting chat server. Keep this window open."
& java -cp "$jar;$dependencies\*" server.Server $Port $KafkaBroker
exit $LASTEXITCODE
