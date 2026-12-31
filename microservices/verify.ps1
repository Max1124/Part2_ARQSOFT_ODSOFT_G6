# CmdletBinding refuses an unknown option, instead of ignoring it and running everything.
[CmdletBinding()]
param([switch]$OnlyNotifications, [switch]$OnlyConsolidation, [switch]$OnlyClosure)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$services = @('books', 'authors', 'genres', 'readers', 'lending', 'users')
$instances = @($services | ForEach-Object { "$_-c"; "$_-q" })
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
# Loans of 3 days are due on the notice day, so the check sends the email at once. The check runs every 10 seconds only here.
function Test-Notifications {
    $env:NOTIFICATION_CHECK_CRON = '*/10 * * * * *'
    $env:LENDING_STANDARD_LENDING_PERIOD_DAYS = '3'
    try {
        Invoke-Compose -Arguments @('up', '-d', '--no-build', '--wait', '--wait-timeout', '240', 'lending-c', 'mailpit')
        Invoke-Scenario 'notifications'
    } finally {
        Remove-Item Env:NOTIFICATION_CHECK_CRON, Env:LENDING_STANDARD_LENDING_PERIOD_DAYS
        Invoke-Compose -Arguments @('up', '-d', '--no-build', '--wait', '--wait-timeout', '240', 'lending-c')
    }
}
# P2-FR1: joins two genres, and then repeats it with ReadersC stopped and GenresC restarted in the middle.
function Test-Consolidation {
    Invoke-Scenario 'consolidation'
    Invoke-Scenario 'consolidation-prepare'
    try {
        Invoke-Compose -Arguments @('stop', 'readers-c')
        Invoke-Scenario 'consolidation-stopped'
        Invoke-Compose -Arguments @('restart', 'genres-c')
    } finally {
        Invoke-Compose -Arguments @('up', '-d', '--no-build', '--wait', '--wait-timeout', '240', 'genres-c', 'readers-c')
    }
    Invoke-Scenario 'consolidation-undone'
}
# P2-FR2: closes a membership, and then repeats it with UsersC stopped, so the block of Lending must be undone.
function Test-Closure {
    Invoke-Scenario 'closure'
    try {
        Invoke-Compose -Arguments @('stop', 'users-c')
        Invoke-Scenario 'closure-stopped'
    } finally {
        Invoke-Compose -Arguments @('up', '-d', '--no-build', '--wait', '--wait-timeout', '240', 'users-c')
    }
    Invoke-Scenario 'closure-undone'
}
Invoke-Compose -Arguments @('build')
Invoke-Compose -Arguments @('up', '-d', '--no-build', '--remove-orphans', '--wait', '--wait-timeout', '600')
if ($OnlyNotifications) {
    Test-Notifications
    Write-Host 'NOTIFICATION CHECKS PASSED'
    return
}
if ($OnlyConsolidation) {
    Test-Consolidation
    Write-Host 'CONSOLIDATION CHECKS PASSED'
    return
}
if ($OnlyClosure) {
    Test-Closure
    Write-Host 'CLOSURE CHECKS PASSED'
    return
}
# Verify that each process has a different persistent data volume, also C and Q of the same service.
$volumes = @()
foreach ($service in $instances) {
    $containerId = (& docker @composeArgs ps -q $service).Trim()
    if ($LASTEXITCODE -ne 0 -or !$containerId) { throw "Missing container for $service" }
    $details = (& docker inspect $containerId | ConvertFrom-Json)[0]
    $dataMount = @($details.Mounts | Where-Object Destination -eq '/data')
    if ($dataMount.Count -ne 1 -or $dataMount[0].Type -ne 'volume') { throw "Expected a database volume for $service" }
    $volumes += $dataMount[0].Name
}
if (@($volumes | Select-Object -Unique).Count -ne 12) { throw 'The six C and the six Q must use twelve distinct volumes' }
Write-Host 'PASS Twelve independent database volumes'
# Stops one container, checks what continues to work, and starts it again.
function Test-Stopped {
    param([string]$Container, [string]$Offline, [string]$Recovered)
    try {
        Invoke-Compose -Arguments @('stop', $Container)
        Invoke-Scenario $Offline
    } finally {
        Invoke-Compose -Arguments @('up', '-d', '--no-build', '--wait', '--wait-timeout', '240', $Container)
    }
    Invoke-Scenario $Recovered
}
Invoke-Scenario 'full'
Test-Stopped 'books-q' 'query-offline' 'query-recovered'
Test-Stopped 'books-c' 'command-offline' 'command-recovered'
# A Q without data, as when a new instance is added: only its copy is deleted, and it receives everything again from the C.
Invoke-Compose -Arguments @('rm', '--stop', '--force', 'books-q')
& docker volume rm part2-lms_books-query-demo-data
if ($LASTEXITCODE -ne 0) { throw 'The copy of BooksQ was not deleted' }
Invoke-Compose -Arguments @('up', '-d', '--no-build', '--wait', '--wait-timeout', '240', 'books-q')
Invoke-Scenario 'query-rebuilt'
Test-Stopped 'rabbitmq' 'broker-offline' 'broker-recovered'
Invoke-Scenario 'lost-copy'
Test-Consolidation
Test-Closure
Invoke-Scenario 'replay'
Invoke-Scenario 'contracts'
Invoke-Scenario 'race'
Invoke-Compose -Arguments (@('up', '-d', '--no-build', '--force-recreate', '--wait', '--wait-timeout', '600') + $instances)
Invoke-Scenario 'persistence'
Test-Notifications
Write-Host 'ALL DOMAIN CHECKS PASSED, including Command and Query, ownership, ISBN, account creation, loan, renewal, return, lost copy, genre consolidation, membership closure, recovery, replay, persistence and notifications.'
