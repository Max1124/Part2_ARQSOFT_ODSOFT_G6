$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$composeArgs = @('compose', '-f', 'compose.yaml', '-f', 'compose.demo.yaml')
function Invoke-Compose {
    param([string[]]$Arguments)
    & docker @composeArgs @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Docker verification failed ($LASTEXITCODE)" }
}
function Invoke-Scenario {
    param([string]$Mode)
    Invoke-Compose -Arguments @('run', '--rm', '--no-deps', '-e', "VERIFY_MODE=$Mode", 'verify')
}
Invoke-Compose -Arguments @('build')
Invoke-Compose -Arguments @('up', '-d', '--no-build', '--remove-orphans', '--wait', '--wait-timeout', '420')
# Verify that each domain mounts a different persistent data volume.
$volumes = @()
foreach ($service in @('books', 'authors', 'genres', 'readers', 'lending', 'users')) {
    $containerId = (& docker @composeArgs ps -q $service).Trim()
    if ($LASTEXITCODE -ne 0 -or !$containerId) { throw "Missing container for $service" }
    $details = (& docker inspect $containerId | ConvertFrom-Json)[0]
    $dataMount = @($details.Mounts | Where-Object Destination -eq '/data')
    if ($dataMount.Count -ne 1 -or $dataMount[0].Type -ne 'volume') { throw "Expected a database volume for $service" }
    $volumes += $dataMount[0].Name
}
if (@($volumes | Select-Object -Unique).Count -ne 6) { throw 'Domain databases must use six distinct volumes' }
Write-Host 'PASS Six independent database volumes'
Invoke-Scenario 'full'
try {
    Invoke-Compose -Arguments @('stop', 'books')
    Invoke-Scenario 'consumer-offline'
} finally {
    Invoke-Compose -Arguments @('up', '-d', '--no-build', '--wait', '--wait-timeout', '240', 'books')
}
Invoke-Scenario 'consumer-recovered'
try {
    Invoke-Compose -Arguments @('stop', 'rabbitmq')
    Invoke-Scenario 'broker-offline'
} finally {
    Invoke-Compose -Arguments @('up', '-d', '--no-build', '--wait', '--wait-timeout', '240', 'rabbitmq')
}
Invoke-Scenario 'broker-recovered'
Invoke-Scenario 'replay'
Invoke-Scenario 'contracts'
Invoke-Scenario 'race'
Invoke-Compose -Arguments @('up', '-d', '--no-build', '--force-recreate', '--wait', '--wait-timeout', '420', 'books', 'authors', 'genres', 'readers', 'lending', 'users')
Invoke-Scenario 'persistence'
Write-Host 'ALL DOMAIN CHECKS PASSED, including ownership, ISBN, account creation, loan, renewal, return, recovery, replay and persistence.'
