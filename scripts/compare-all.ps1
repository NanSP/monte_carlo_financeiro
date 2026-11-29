param(
    [long]$Trajectories = 1000000,
    [int]$Workers = [Environment]::ProcessorCount,
    [int]$Ranks = 3,
    [int]$Repetitions = 5,
    [long]$Seed = 42,
    [ValidateSet('multicore', 'niodev')][string]$MpjDevice = 'multicore',
    [string]$OpenClDeviceLabel = 'default FP64 device',
    [string]$Output = 'results/comparison.csv'
)

$ErrorActionPreference = 'Stop'
if ($Trajectories -lt 2 -or $Workers -lt 1 -or $Ranks -lt 1 -or $Repetitions -lt 1) {
    throw 'Trajectories >= 2 and Workers, Ranks, Repetitions >= 1 are required.'
}
if (-not $env:MPJ_HOME) { throw 'Set MPJ_HOME to the extracted MPJ Express runtime.' }
$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot
try {
    & mvn --batch-mode --no-transfer-progress verify
    if ($LASTEXITCODE -ne 0) { throw 'Maven build failed.' }
    & mvn --batch-mode --no-transfer-progress dependency:build-classpath '-Dmdep.outputFile=target/test-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'Maven classpath generation failed.' }
    $dependencies = (Get-Content 'target/test-classpath.txt' -Raw).Trim()
    $classpath = "target/classes$([IO.Path]::PathSeparator)$dependencies"
    $localOutput = & java -cp $classpath br.uneb.montecarlo.BenchmarkMain $Trajectories $Workers $Repetitions $Seed
    if ($LASTEXITCODE -ne 0) { throw 'Local benchmark failed.' }
    $localRows = @($localOutput | ConvertFrom-Csv)
    if ($localRows.Count -ne 3) { throw 'Expected three local benchmark rows.' }
    $reference = $localRows | Where-Object mode -eq 'SEQUENTIAL'
    $referenceMs = [double]::Parse($reference.median_ms, [Globalization.CultureInfo]::InvariantCulture)
    if ($referenceMs -le 0) { throw 'Invalid sequential time.' }

    $launcher = Join-Path $env:MPJ_HOME 'bin/mpjrun.bat'
    if (-not (Test-Path $launcher)) { throw "MPJ launcher missing: $launcher" }
    $mpjDurations = @()
    $mpjResult = $null
    for ($i = 0; $i -lt $Repetitions; $i++) {
        $lines = & $launcher -np $Ranks -dev $MpjDevice -cp (Join-Path $repoRoot 'target/classes') br.uneb.montecarlo.simulation.mpj.MpjPricingMain 100 100 0.05 0.2 1 $Trajectories $Seed --verify
        if ($LASTEXITCODE -ne 0 -or -not ($lines -match '^MPJ_CHECK=PASS$')) {
            throw "MPJ verification failed on repetition $($i + 1): $lines"
        }
        $resultLines = @($lines | Where-Object { $_ -match '^MPJ_RESULT,' })
        if ($resultLines.Count -ne 1) { throw 'Expected one MPJ_RESULT line.' }
        $parts = $resultLines[0].Split(',')
        if ($parts.Length -ne 7 -or [long]$parts[2] -ne $Trajectories -or [int]$parts[1] -ne $Ranks) {
            throw 'MPJ result metadata differs from request.'
        }
        $mpjDurations += [double]::Parse($parts[6], [Globalization.CultureInfo]::InvariantCulture)
        $mpjResult = $parts
    }
    $sorted = @($mpjDurations | Sort-Object)
    $middle = [int][Math]::Floor($sorted.Count / 2)
    $mpjMs = if ($sorted.Count % 2 -eq 1) { $sorted[$middle] } else {
        ($sorted[$middle - 1] + $sorted[$middle]) / 2
    }

    $openclLines = & java -cp $classpath br.uneb.montecarlo.OpenClBenchmarkMain $Trajectories $Repetitions $Seed
    if ($LASTEXITCODE -ne 0) { throw 'OpenCL benchmark failed.' }
    $openclResult = @($openclLines | Where-Object { $_ -match '^OPENCL_RESULT,' })
    if ($openclResult.Count -ne 1) { throw 'Expected one OPENCL_RESULT line.' }
    $opencl = $openclResult[0].Split(',')
    if ($opencl.Length -ne 8 -or [long]$opencl[1] -ne $Trajectories -or [long]$opencl[2] -ne $Seed -or [int]$opencl[3] -ne $Repetitions) {
        throw 'OpenCL result metadata differs from request.'
    }
    $openclMs = [double]::Parse($opencl[4], [Globalization.CultureInfo]::InvariantCulture)
    $culture = [Globalization.CultureInfo]::InvariantCulture
    $machine = [Environment]::MachineName
    $rows = @()
    foreach ($local in $localRows) {
        $rows += [pscustomobject]@{
            machine=$machine; mode=$local.mode; device='JVM CPU'; trajectories=$Trajectories; seed=$Seed
            workers=$local.active_workers; repetitions=$Repetitions; median_ms=$local.median_ms
            speedup=$local.speedup; efficiency=$local.efficiency; price=$local.price
            lower95=$local.lower95; upper95=$local.upper95; verification='exact'
        }
    }
    $mpjSpeedup = $referenceMs / $mpjMs
    $rows += [pscustomobject]@{
        machine=$machine; mode="MPJ_$($MpjDevice.ToUpperInvariant())"; device='CPU ranks'
        trajectories=$Trajectories; seed=$Seed; workers=$Ranks; repetitions=$Repetitions
        median_ms=$mpjMs.ToString('F3',$culture); speedup=$mpjSpeedup.ToString('F4',$culture)
        efficiency=($mpjSpeedup / $Ranks).ToString('F4',$culture)
        price=$mpjResult[3]; lower95=$mpjResult[4]; upper95=$mpjResult[5]; verification='exact'
    }
    $openclSpeedup = $referenceMs / $openclMs
    $rows += [pscustomobject]@{
        machine=$machine; mode='OPENCL'; device=$OpenClDeviceLabel
        trajectories=$Trajectories; seed=$Seed; workers='N/A'; repetitions=$Repetitions
        median_ms=$openclMs.ToString('F3',$culture); speedup=$openclSpeedup.ToString('F4',$culture)
        efficiency='N/A'; price=$opencl[5]; lower95=$opencl[6]; upper95=$opencl[7]
        verification='tolerance 0.0001'
    }
    $outputPath = if ([IO.Path]::IsPathRooted($Output)) { $Output } else { Join-Path $repoRoot $Output }
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $outputPath) | Out-Null
    $rows | Export-Csv -LiteralPath $outputPath -NoTypeInformation -Encoding UTF8
    $rows | Format-Table mode,device,median_ms,speedup,efficiency,verification -AutoSize
    Write-Host "CSV: $outputPath"
} finally {
    Pop-Location
}