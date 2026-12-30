# Collects the evidence of the as-is (the monolith): resources at rest, performance and restart.
# It takes about 1h30. Close other programs first. See README.md for the tests.
#   powershell -ExecutionPolicy Bypass -File performance/as-is.ps1
param(
    [int]$Runs = 3,        # repetitions of the performance test
    [int]$StepTime = 300,  # seconds of each step
    [int]$Warmup = 120,    # seconds of requests before each repetition, not reported
    [int]$Rest = 120       # seconds without requests before measuring the resources
)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$results = Join-Path $PSScriptRoot 'results'
$summary = Join-Path $results 'as-is-summary.md'

function Assert-Success([string]$What) {
    if ($LASTEXITCODE -ne 0) { throw "$What failed (exit code $LASTEXITCODE)" }
}
function Add-Summary([string]$Text) { Add-Content -Path $summary -Value $Text -Encoding ascii }
function Restart-Monolith {
    docker compose restart monolith
    Assert-Success 'Restart'
    docker compose up -d --no-build --wait
    Assert-Success 'Start'
}
function Add-Resources([string]$Title) {
    $ids = @(docker compose ps -q monolith)
    Assert-Success 'docker compose ps'
    Add-Summary "`n## $Title`n`n| Sample | CPU | Memory |`n|---|---|---|"
    foreach ($n in 1..5) {
        $sample = docker stats --no-stream --format '{{.CPUPerc}} | {{.MemUsage}}' $ids[0]
        Assert-Success 'docker stats'
        Add-Summary "| $n | $sample |"
        Start-Sleep -Seconds 2
    }
}
# Runs k6 and returns the name of the report that it saved.
function Get-NewReport([string[]]$Before) {
    $new = @(Get-ChildItem $results -Filter '*.md' | Where-Object { $_.Name -ne 'as-is-summary.md' -and $Before -notcontains $_.Name })
    if ($new.Count -ne 1) { throw "Expected one new k6 report, found $($new.Count)" }
    $new[0].Name
}
function Get-Reports { @(Get-ChildItem $results -Filter '*.md' | ForEach-Object { $_.Name }) }

# ---------- Checks ----------
foreach ($tool in 'docker', 'k6') {
    if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) { throw "$tool is not installed. For k6: winget install k6 --source winget" }
}
docker info --format '{{.ServerVersion}}' | Out-Null
Assert-Success 'Docker (is Docker Desktop open?)'
$others = @(docker ps --format '{{.Names}}' | Where-Object { $_ -notlike 'lms-performance-*' })
if ($others.Count -gt 0) {
    Write-Warning "Other containers are running and can change the results: $($others -join ', ')"
    if ((Read-Host 'Continue anyway? (y/n)') -ne 'y') { return }
}
# Keeps Windows awake while this script runs.
try {
    $power = Add-Type -Name Power -Namespace AsIs -PassThru -MemberDefinition '[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint flags);'
    $power::SetThreadExecutionState([uint32]2147483649) | Out-Null
} catch { Write-Warning 'Could not keep the computer awake. Do not let it sleep.' }

# ---------- 1. Build and keep a copy of the image ----------
# prepare and monolith use the same image. Building only one avoids the error "already exists".
docker compose build monolith
Assert-Success 'Build'
docker compose up -d --no-build --wait
Assert-Success 'Start'
docker tag lms-monolith:performance lms-monolith:as-is
Assert-Success 'docker tag'
$commit = git rev-parse --short HEAD
$changed = @(git status --porcelain -- ../src ../pom.xml ../Dockerfile)
Set-Content -Path $summary -Encoding ascii -Value "# As-is evidence`n`nMonolith built from commit $commit. Uncommitted code changes: $($changed.Count). Started $((Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm')) UTC."

# ---------- 2. Resources at rest ----------
Write-Host "Waiting $Rest seconds without requests..."
Start-Sleep -Seconds $Rest
Add-Resources 'Resources at rest'

# ---------- 3. Performance ----------
Add-Summary "`n## Performance`n`nReports, each one after a restart and a warm-up of $Warmup seconds:`n"
foreach ($run in 1..$Runs) {
    Write-Host "Performance test $run of $Runs"
    Restart-Monolith
    k6 run --no-summary -e RATES=60 -e "STEP_TIME=$Warmup" k6/tests.js
    Assert-Success 'Warm-up'
    $before = Get-Reports
    k6 run -e 'RATES=60,140,150,160' -e "STEP_TIME=$StepTime" k6/tests.js
    Assert-Success 'Performance test'
    $report = Get-NewReport $before
    Add-Summary "- [Run $run]($report)"
}
Add-Resources 'Resources after the load'

# ---------- 4. Restart during reads ----------
Write-Host 'Restart test'
Restart-Monolith
$before = Get-Reports
$test = Start-Process k6 -ArgumentList 'run', '-e', 'ONLY=books.get', '-e', 'RATES=10', '-e', 'STEP_TIME=180', 'k6/tests.js' -NoNewWindow -PassThru
$null = $test.Handle   # without this, Windows PowerShell does not keep the exit code
Start-Sleep -Seconds 75
$clock = [Diagnostics.Stopwatch]::StartNew()
Restart-Monolith
$clock.Stop()
$test.WaitForExit()
if ($test.ExitCode -ne 0) { throw "Restart test failed (exit code $($test.ExitCode))" }
$report = Get-NewReport $before
Add-Summary "`n## Restart during reads`n`n10 reads per second for 180 seconds, with one restart. Report: [$report]($report)`n"
Add-Summary "- Time from the restart until the monolith was ready: $([math]::Round($clock.Elapsed.TotalSeconds)) seconds"
$line = Select-String -Path (Join-Path $results $report) -Pattern '^\| books\.get \|' | Select-Object -First 1
if ($line) {
    $cells = $line.Line.Trim('|').Split('|')
    Add-Summary "- Failed reads: $($cells[4].Trim()) of $($cells[1].Trim())"
}
Write-Host "`nFinished. The evidence is in performance/results/as-is-summary.md"
