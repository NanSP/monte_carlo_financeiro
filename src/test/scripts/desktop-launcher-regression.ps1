param([string]$Maven = 'mvn')
$ErrorActionPreference = 'Stop'
$repoRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../..'))
& (Join-Path $repoRoot 'scripts/run-desktop.ps1') -Role cliente -Maven $Maven -BuildOnly
$classpathFile = Join-Path $repoRoot 'target/runtime-classpath.txt'
if (-not (Test-Path -LiteralPath $classpathFile -PathType Leaf)) {
    throw 'O iniciador não gerou o classpath da interface.'
}
if (-not (Get-Content -LiteralPath $classpathFile -Raw).Trim()) {
    throw 'O classpath da interface está vazio.'
}
Write-Host 'Desktop launcher regression checks passed.'
