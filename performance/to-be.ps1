# Compares the microservices with the monolith: same test, same data, same computer and 2 CPUs in total for each one.
# It takes about 2h15, or 1 hour with -Runs 1. Close other programs first. See README.md.
# If only the microservices change, -MonolithReports uses the reports of a test of the same day.
#   powershell -ExecutionPolicy Bypass -File performance/to-be.ps1
[CmdletBinding()]
param(
    [int]$Runs = 3,                     # repetitions of each system
    [string]$Rates = '60,140,150,188',  # requests per second of each step
    [int]$StepTime = 180,               # seconds of each step
    [int]$Warmup = 300,                 # seconds of requests before each test, not reported
    [int]$Rest = 120,                   # seconds without requests before measuring the resources. 0 does not measure them
    [string]$MonolithReports = '',      # names of reports in results, with commas. The monolith does not run again
    [switch]$SkipMonolith               # measures only the microservices
)
$ErrorActionPreference = 'Stop'
# Numbers with a point, also when Windows uses a comma.
[Threading.Thread]::CurrentThread.CurrentCulture = [Globalization.CultureInfo]::InvariantCulture
Set-Location $PSScriptRoot
$results = Join-Path $PSScriptRoot 'results'
$summary = Join-Path $results 'to-be-summary.md'
$systems = [ordered]@{
    # The services to start. Without --no-deps, each start would repeat the preparation of the data.
    monolith      = @{ Services = @('--no-deps', 'mocks', 'monolith'); Url = 'http://localhost:18080'; Compose = @('compose', '-p', 'lms-performance-control', '-f', 'compose.yaml', '-f', 'microservices/monolith.yaml') }
    microservices = @{ Services = @(); Url = 'http://localhost:18081'; Compose = @('compose', '-f', 'microservices/compose.yaml') }
}
if ($SkipMonolith) { $systems.Remove('monolith') }
$old = @($MonolithReports.Split(',') | Where-Object { $_ } | ForEach-Object { $_.Trim() })
foreach ($name in $old) { if (-not (Test-Path (Join-Path $results $name))) { throw "The report $name does not exist" } }
# The systems that run now.
$running = @($systems.Keys | Where-Object { $_ -ne 'monolith' -or $old.Count -eq 0 })

function Assert-Success([string]$What) {
    if ($LASTEXITCODE -ne 0) { throw "$What failed (exit code $LASTEXITCODE)" }
}
function Add-Summary([string]$Text) { Add-Content -Path $summary -Value $Text -Encoding ascii }
function Invoke-Compose([string]$System, [string[]]$Arguments) {
    $all = $systems[$System].Compose + $Arguments
    & docker @all
    Assert-Success "docker compose $($Arguments[0]) ($System)"
}
# The CPU limit and the CPU time of all the containers of the system together.
function Invoke-Cpu([string]$Limit) {
    $arguments = @('run', '--rm', '--privileged', '--cgroupns=host', '-v', "$PSScriptRoot/microservices:/setup:ro",
        '--entrypoint', 'sh', 'nginx:1.27-alpine', '/setup/cpu.sh')
    if ($Limit) { $arguments += $Limit }
    $answer = & docker @arguments
    Assert-Success 'CPU limit or measurement'
    $answer
}
# Starts a system with the original data. Without the limit the start is faster, so the limit comes after it.
function Start-System([string]$System) {
    Invoke-Cpu 'none' | Out-Host
    try { Invoke-Compose $System (@('up', '-d', '--no-build', '--force-recreate', '--wait', '--wait-timeout', '600') + $systems[$System].Services) | Out-Host }
    catch {
        $all = $systems[$System].Compose + @('logs', '--no-color', '--tail', '40')
        & docker @all | Out-Host
        throw
    }
    Invoke-Cpu '2' | Out-Host
}
function Get-Memory([string]$System) {
    $all = $systems[$System].Compose + @('ps', '-q')
    $ids = @(& docker @all)
    $total = 0.0
    foreach ($line in @(docker stats --no-stream --format '{{.Name}} {{.MemUsage}}' @ids)) {
        if ($line -match 'mocks') { continue }   # not part of the system
        if ($line -match ' ([\d.]+)([KMG])iB /') { $total += [double]$Matches[1] * @{ K = 1 / 1024; M = 1; G = 1024 }[$Matches[2]] }
    }
    [math]::Round($total)
}
function Get-Reports { @(Get-ChildItem $results -Filter 'all-*.md' | ForEach-Object { $_.Name }) }

# Runs the test and returns the name of the report, the average CPU used and the memory at the end.
function Test-System([string]$System) {
    $url = $systems[$System].Url
    k6 run --no-summary -e "BASE_URL=$url" -e RATES=60 -e "STEP_TIME=$Warmup" k6/tests.js | Out-Host
    Assert-Success 'Warm-up'
    Start-Sleep -Seconds 20
    $before = Get-Reports
    $cpu = [double](Invoke-Cpu)
    $clock = [Diagnostics.Stopwatch]::StartNew()
    k6 run -e "BASE_URL=$url" -e "RATES=$Rates" -e "STEP_TIME=$StepTime" -e SHOW_ALL=1 k6/tests.js | Out-Host
    Assert-Success 'Performance test'
    $seconds = $clock.Elapsed.TotalSeconds
    $cpu = ([double](Invoke-Cpu) - $cpu) / $seconds
    $new = @(Get-Reports | Where-Object { $before -notcontains $_ })
    if ($new.Count -ne 1) { throw "Expected one new k6 report, found $($new.Count)" }
    $all = $systems[$System].Compose + @('ps', '-a', '--format', '{{.Service}} {{.State}}')
    $stopped = @(& docker @all | Where-Object { $_ -notmatch ' running$' -and $_ -notmatch '^prepare ' })
    if ($stopped.Count -gt 0) { throw "These containers stopped during the test, maybe without memory: $($stopped -join ', ')" }
    @{ Report = $new[0]; Cpu = [math]::Round($cpu, 2); Memory = "$(Get-Memory $System) MiB" }
}
# Reads a k6 report: one line for each rate and one for each operation.
function Read-Report([string]$Name) {
    $data = @{ Rates = @{}; Operations = @{} }
    $rate = 0
    foreach ($line in Get-Content (Join-Path $results $Name)) {
        if ($line -match '^\| \d+ \| (\d+) \| ([\d.]+) \| (\d+) \| \d+ \| \d+ \| ([\d.]+)% \| (yes|no) \|') {
            $data.Rates[[int]$Matches[1]] = @{ Throughput = [double]$Matches[2]; P95 = [int]$Matches[3]; Bad = [double]$Matches[4]; Good = $Matches[5] -eq 'yes' }
        } elseif ($line -match '^## Operations at (\d+) req/s') {
            $rate = [int]$Matches[1]
            $data.Operations[$rate] = @{}
        } elseif ($line -match '^\| ([a-z]+\.\w+) \| \d+ \| (\d+) \| (\d+) \| ([\d.]+)% \|') {
            $data.Operations[$rate][$Matches[1]] = @{ Median = [int]$Matches[2]; P95 = [int]$Matches[3] }
        }
    }
    $data
}
function Get-Median([double[]]$Values) {
    $sorted = @($Values | Sort-Object)
    if ($sorted.Count -eq 0) { return $null }
    $middle = [int][math]::Floor($sorted.Count / 2)
    if ($sorted.Count % 2) { $sorted[$middle] } else { ($sorted[$middle - 1] + $sorted[$middle]) / 2 }
}

# ---------- Checks ----------
foreach ($tool in 'docker', 'k6') {
    if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) { throw "$tool is not installed. For k6: winget install k6 --source winget" }
}
$memory = [double](docker info --format '{{.MemTotal}}') / 1GB
Assert-Success 'Docker (is Docker Desktop open?)'
if ($memory -lt 8) { throw ("Docker has only {0:N1} GB of memory, and the 12 processes need about 8. See 'Compare with the microservices' in README.md." -f $memory) }
if ($running -contains 'monolith') {
    if (-not (docker images -q lms-monolith:as-is)) { throw 'The image lms-monolith:as-is does not exist. Run as-is.ps1 first, or use -SkipMonolith.' }
    docker tag lms-monolith:as-is lms-monolith:performance
    Assert-Success 'docker tag'
}
$others = @(docker ps --format '{{.Names}}' | Where-Object { $_ -notlike 'lms-performance-control-*' -and $_ -notlike 'lms-performance-microservices-*' })
if ($others.Count -gt 0) {
    Write-Warning "Other containers are running and can change the results: $($others -join ', ')"
    if ((Read-Host 'Continue anyway? (y/n)') -ne 'y') { return }
}
# Keeps Windows awake while this script runs.
try {
    $power = Add-Type -Name Power -Namespace ToBe -PassThru -MemberDefinition '[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint flags);'
    $power::SetThreadExecutionState([uint32]2147483649) | Out-Null
} catch { Write-Warning 'Could not keep the computer awake. Do not let it sleep.' }

$tests = @{}
foreach ($system in $systems.Keys) { $tests[$system] = @() }
$finished = $false
try {
    # ---------- 1. Build, and create the test data of both systems today ----------
    Invoke-Compose 'microservices' @('build', 'prepare', 'books-c')
    foreach ($system in $running) {
        Invoke-Compose $system @('--profile', 'prepare', 'down', '-v', '--remove-orphans')
        Invoke-Compose $system @('run', '--rm', '-T', 'prepare')
    }
    $commit = git rev-parse --short HEAD
    $changed = @(git status --porcelain -- ../src ../pom.xml ../Dockerfile ../microservices/nginx.conf)
    Set-Content -Path $summary -Encoding ascii -Value "# To-be evidence`n`nMicroservices built from commit $commit. Uncommitted code changes: $($changed.Count). Started $((Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm')) UTC.`n`nBoth systems ran on this computer, one at a time, with the same data and 2 CPUs in total. The microservices include the gateway and RabbitMQ in those 2 CPUs. Each test started from the original data, after a warm-up of $Warmup seconds. Each step has $StepTime seconds. The monolith is the image measured in [as-is-summary.md](as-is-summary.md)."

    # ---------- 2. Resources at rest ----------
    if ($Rest -gt 0) { Add-Summary "`n## Resources at rest`n`n| System | CPU used (of 2) | Memory |`n|---|---|---|" }
    foreach ($system in @($running | Where-Object { $Rest -gt 0 })) {
        Start-System $system
        Write-Host "Waiting $Rest seconds without requests..."
        Start-Sleep -Seconds $Rest
        $cpu = [double](Invoke-Cpu)
        Start-Sleep -Seconds 60
        $cpu = ([double](Invoke-Cpu) - $cpu) / 60
        Add-Summary ("| {0} | {1} | {2} MiB |" -f $system, [math]::Round($cpu, 2), (Get-Memory $system))
        Invoke-Compose $system @('stop')
    }

    # ---------- 3. Performance: one system and then the other, in each run ----------
    foreach ($run in 1..$Runs) {
        foreach ($system in $running) {
            Write-Host "Test $run of ${Runs}: $system"
            Start-System $system
            $tests[$system] += Test-System $system
            Invoke-Compose $system @('stop')
        }
    }
    $finished = $true
} finally {
    foreach ($system in $running) {
        $all = $systems[$system].Compose + @('stop')
        & docker @all
    }
    if (-not $finished) { Write-Warning 'The test did not finish. The message with the reason is above or below this line.' }
}

# ---------- 4. Comparison ----------
Add-Summary "`n## Runs`n`n| System | Run | Report | Average CPU used (of 2) | Memory at the end |`n|---|---|---|---|---|"
if ($old.Count -gt 0) { $tests['monolith'] = @($old | ForEach-Object { @{ Report = $_; Cpu = 'not recorded'; Memory = 'not recorded' } }) }
$data = @{}
foreach ($system in $systems.Keys) {
    $number = 0
    $data[$system] = @()
    foreach ($test in $tests[$system]) {
        $number++
        $data[$system] += Read-Report $test.Report
        Add-Summary ("| {0} | {1} | [{2}]({2}) | {3} | {4} |" -f $system, $number, $test.Report, $test.Cpu, $test.Memory)
    }
}
$allRates = @($Rates.Split(',') | ForEach-Object { [int]$_ })
Add-Summary "`n## Each rate`n`nMedian of the runs. A run is good when at most 5% of the requests take over 2 seconds, fail or are not sent.`n`n| Requests per second | System | Answered per second | 95th percentile (ms) | Bad requests | Good runs |`n|---|---|---|---|---|---|"
foreach ($rate in $allRates) {
    foreach ($system in $systems.Keys) {
        $rows = @($data[$system] | ForEach-Object { $_.Rates[$rate] })
        $good = @($rows | Where-Object { $_.Good }).Count
        Add-Summary ("| {0} | {1} | {2} | {3} | {4}% | {5} of {6} |" -f $rate, $system, (Get-Median $rows.Throughput), (Get-Median $rows.P95), (Get-Median $rows.Bad), $good, $rows.Count)
    }
}
if ($systems.Contains('monolith')) {
    foreach ($rate in $allRates) {
        $names = @($data.Values | ForEach-Object { $_ } | ForEach-Object { $_.Operations[$rate].Keys } | Sort-Object -Unique)
        Add-Summary "`n## Each operation at $rate requests per second`n`nMilliseconds, median of the runs.`n`n| Operation | Monolith, median | Microservices, median | Monolith, 95th percentile | Microservices, 95th percentile |`n|---|---|---|---|---|"
        foreach ($name in $names) {
            $cells = foreach ($metric in 'Median', 'P95') {
                foreach ($system in 'monolith', 'microservices') {
                    Get-Median @($data[$system] | Where-Object { $_.Operations[$rate] -and $_.Operations[$rate][$name] } | ForEach-Object { $_.Operations[$rate][$name].$metric })
                }
            }
            Add-Summary "| $name | $($cells -join ' | ') |"
        }
    }
}
Write-Host "`nFinished. The comparison is in performance/results/to-be-summary.md"
