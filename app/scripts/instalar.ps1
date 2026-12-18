# Instala todo lo necesario para ejecutar FUCHIBOL en Windows sin Docker.
# Uso: doble clic en app\instalar.bat, o en PowerShell: .\app\scripts\instalar.ps1
. (Join-Path $PSScriptRoot 'comun.ps1')

Escribir-Paso 'Backend: entorno virtual de Python'
if (-not (Test-Path $PythonVenv)) {
    $py = Buscar-Python
    $argumentos = @($py | Select-Object -Skip 1) + @('-m', 'venv', (Join-Path $Backend '.venv'))
    & $py[0] @argumentos
    if ($LASTEXITCODE) { throw 'No se pudo crear el entorno virtual.' }
    Escribir-Ok 'Entorno creado en app\backend\.venv'
} else {
    Escribir-Ok 'Ya existe app\backend\.venv'
}

Escribir-Paso 'Backend: dependencias (puede tardar unos minutos la primera vez)'
& $PythonVenv -m pip install --upgrade pip --quiet
& $PythonVenv -m pip install -r (Join-Path $Backend 'requirements-dev.txt') --quiet
if ($LASTEXITCODE) { throw 'Falló la instalación de las dependencias de Python.' }
Escribir-Ok 'Listo'

Escribir-Paso 'Frontend: dependencias de Node'
Asegurar-Node
# npm ci borra node_modules: en Windows falla si la app está abierta (archivos bloqueados)
if (Get-NetTCPConnection -LocalPort 5173 -State Listen -ErrorAction SilentlyContinue) {
    throw 'La app parece estar abierta (puerto 5173 en uso). Ciérrala (Ctrl+C en su ventana) y vuelve a instalar.'
}
Push-Location $Frontend
try {
    npm ci --no-audit --no-fund
    if ($LASTEXITCODE) { throw 'Falló npm ci.' }
} finally { Pop-Location }
Escribir-Ok 'Listo'

Write-Host "`nInstalación completa. Para arrancar la app: app\iniciar.bat" -ForegroundColor Green
