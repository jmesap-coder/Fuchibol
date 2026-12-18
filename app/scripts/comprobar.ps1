# Ejecuta todas las comprobaciones de calidad: lint, formato, tipos, tests y compilación.
# Uso: .\app\scripts\comprobar.ps1
. (Join-Path $PSScriptRoot 'comun.ps1')
Asegurar-Node
$fallos = @()

function Ejecutar([string]$nombre, [scriptblock]$accion) {
    Escribir-Paso $nombre
    & $accion
    if ($LASTEXITCODE) { $script:fallos += $nombre; Write-Host "    FALLÓ" -ForegroundColor Red } else { Escribir-Ok 'OK' }
}

Push-Location $Backend
try {
    Ejecutar 'Backend: ruff (lint)' { & $PythonVenv -m ruff check . }
    Ejecutar 'Backend: ruff (formato)' { & $PythonVenv -m ruff format --check . }
    Ejecutar 'Backend: pytest' { & $PythonVenv -m pytest -q }
} finally { Pop-Location }

Push-Location $Frontend
try {
    Ejecutar 'Frontend: ESLint' { npm run --silent lint }
    Ejecutar 'Frontend: Prettier' { npm run --silent format:check }
    Ejecutar 'Frontend: TypeScript' { npm run --silent typecheck }
    Ejecutar 'Frontend: Vitest' { npm run --silent test }
    Ejecutar 'Frontend: compilación' { npm run --silent build }
} finally { Pop-Location }

if ($fallos.Count) {
    Write-Host "`nFallaron: $($fallos -join ', ')" -ForegroundColor Red
    exit 1
}
Write-Host "`nTodo correcto." -ForegroundColor Green
