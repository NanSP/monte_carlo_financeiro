function Resolve-MavenCommand {
    param(
        [string]$Requested = 'mvn',
        [string]$WrapperRoot = (Join-Path ([Environment]::GetFolderPath('UserProfile')) '.m2/wrapper/dists')
    )

    $command = Get-Command -Name $Requested -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }

    if ($Requested -ne 'mvn') {
        throw "Maven não encontrado em '$Requested'. Informe -Maven com o caminho do executável."
    }

    if (Test-Path -LiteralPath $WrapperRoot -PathType Container) {
        $executable = if ([Environment]::OSVersion.Platform -eq 'Win32NT') { 'mvn.cmd' } else { 'mvn' }
        $candidate = Get-ChildItem -LiteralPath $WrapperRoot -File -Recurse -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -eq $executable } |
            Sort-Object LastWriteTime -Descending |
            Select-Object -First 1
        if ($candidate) { return $candidate.FullName }
    }

    throw 'Maven não encontrado. Instale o Maven ou informe -Maven com o caminho do executável.'
}
