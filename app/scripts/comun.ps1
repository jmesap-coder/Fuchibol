# Funciones compartidas por los scripts de Windows.
# 'Continue': los avisos de npm/pip en stderr no deben detener el script; los errores se
# comprueban con $LASTEXITCODE y throw.
$ErrorActionPreference = 'Continue'
$Script:App = Split-Path -Parent $PSScriptRoot
$Script:Backend = Join-Path $App 'backend'
$Script:Frontend = Join-Path $App 'frontend'
$Script:PythonVenv = Join-Path $Backend '.venv\Scripts\python.exe'

function Escribir-Paso([string]$texto) { Write-Host "`n==> $texto" -ForegroundColor Cyan }
function Escribir-Ok([string]$texto) { Write-Host "    $texto" -ForegroundColor Green }

# Node a veces se instala sin quedar en el PATH de la sesión abierta
function Asegurar-Node {
    if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
        $ruta = Join-Path $env:ProgramFiles 'nodejs'
        if (Test-Path (Join-Path $ruta 'node.exe')) { $env:Path = "$ruta;$env:Path" }
    }
    if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
        throw 'No se encontró Node.js. Instálalo desde https://nodejs.org (versión 20 o superior) y vuelve a abrir la terminal.'
    }
}

# Devuelve el comando de un Python 3.11+ (prefiere el lanzador «py»)
function Buscar-Python {
    $candidatos = @(@('py', '-3.12'), @('py', '-3.13'), @('py', '-3.11'), @('python'), @('python3'))
    foreach ($c in $candidatos) {
        if (-not (Get-Command $c[0] -ErrorAction SilentlyContinue)) { continue }
        $argumentos = @($c | Select-Object -Skip 1) + @('-c', 'import sys; print(sys.version_info >= (3, 11))')
        try { $ok = & $c[0] @argumentos 2>$null } catch { continue }
        if ($ok -eq 'True') { return , $c }
    }
    throw 'No se encontró Python 3.11 o superior. Instálalo desde https://www.python.org (marca «Add to PATH»).'
}
