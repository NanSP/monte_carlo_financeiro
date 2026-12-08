$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '../../../scripts/resolve-maven.ps1')
$root = Join-Path ([IO.Path]::GetTempPath()) ("monte-carlo-maven-" + [guid]::NewGuid())
try {
    $wrapper = Join-Path $root 'apache-maven/test/bin'
    New-Item -ItemType Directory -Path $wrapper -Force | Out-Null
    $name = if ([Environment]::OSVersion.Platform -eq 'Win32NT') { 'mvn.cmd' } else { 'mvn' }
    $fake = Join-Path $wrapper $name
    if ([Environment]::OSVersion.Platform -eq 'Win32NT') {
        Set-Content -LiteralPath $fake -Value '@echo off' -Encoding ascii
    } else {
        Set-Content -LiteralPath $fake -Value '#!/bin/sh' -Encoding ascii
        chmod +x $fake
    }

    if ((Resolve-MavenCommand -Requested $fake) -ne $fake) {
        throw 'Falha ao respeitar o caminho explícito do Maven.'
    }

    $oldPath = $env:PATH
    try {
        $env:PATH = $root
        if ((Resolve-MavenCommand -Requested mvn -WrapperRoot $root) -ne $fake) {
            throw 'Falha ao localizar Maven no diretório do wrapper.'
        }
    } finally {
        $env:PATH = $oldPath
    }

    try {
        Resolve-MavenCommand -Requested (Join-Path $root 'missing.cmd') | Out-Null
        throw 'Caminho explícito inexistente foi aceito.'
    } catch {
        if ($_.Exception.Message -notlike 'Maven não encontrado*') { throw }
    }
    Write-Host 'Desktop launcher unit checks passed.'
} finally {
    $resolved = [IO.Path]::GetFullPath($root)
    $temp = [IO.Path]::GetFullPath([IO.Path]::GetTempPath())
    if (-not $resolved.StartsWith($temp, [StringComparison]::OrdinalIgnoreCase)) {
        throw 'Diretório temporário fora da área esperada.'
    }
    Remove-Item -LiteralPath $resolved -Recurse -Force -ErrorAction SilentlyContinue
}
