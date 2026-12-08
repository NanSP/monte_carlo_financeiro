param(
    [ValidateSet('cliente', 'servidor')][string]$Role = 'cliente',
    [string]$Maven = 'mvn',
    [string]$RmiHostname = '',
    [switch]$BuildOnly
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'resolve-maven.ps1')
$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot
try {
    $mavenCommand = Resolve-MavenCommand -Requested $Maven
    & $mavenCommand --batch-mode --no-transfer-progress verify
    if ($LASTEXITCODE -ne 0) { throw 'A compilação falhou.' }
    & $mavenCommand --batch-mode --no-transfer-progress dependency:build-classpath '-Dmdep.outputFile=target/runtime-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'Não foi possível montar o classpath.' }
    $dependencies = (Get-Content target/runtime-classpath.txt -Raw).Trim()
    $classpath = "target/classes$([IO.Path]::PathSeparator)$dependencies"
    if ($BuildOnly) { return }

    $mainClass = if ($Role -eq 'servidor') {
        'br.uneb.montecarlo.ui.ServerWindow'
    } else {
        'br.uneb.montecarlo.ui.ClientWindow'
    }
    $javaOptions = @()
    if ($Role -eq 'servidor' -and $RmiHostname.Trim()) {
        $javaOptions += "-Djava.rmi.server.hostname=$RmiHostname"
    }
    & java @javaOptions -cp $classpath $mainClass
    if ($LASTEXITCODE -ne 0) { throw "A interface $Role terminou com erro." }
} finally {
    Pop-Location
}
