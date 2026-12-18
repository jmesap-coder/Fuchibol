# Arranca el backend (puerto 8000) y el frontend (puerto 5173) en esta misma ventana.
# Uso: doble clic en app\iniciar.bat, o en PowerShell: .\app\scripts\iniciar.ps1 [-SinNavegador]
# Ctrl+C detiene los dos.
param([switch]$SinNavegador)
. (Join-Path $PSScriptRoot 'comun.ps1')

if (-not (Test-Path $PythonVenv) -or -not (Test-Path (Join-Path $Frontend 'node_modules'))) {
    throw 'Falta instalar las dependencias. Ejecuta antes app\instalar.bat'
}
Asegurar-Node

foreach ($puerto in 8000, 5173) {
    if (Get-NetTCPConnection -LocalPort $puerto -State Listen -ErrorAction SilentlyContinue) {
        throw "El puerto $puerto ya está en uso. ¿Hay otra copia de FUCHIBOL abierta?"
    }
}

Escribir-Paso 'Arrancando el backend en http://127.0.0.1:8000 (documentación en /docs)'
$backend = Start-Process -FilePath $PythonVenv -WorkingDirectory $Backend -NoNewWindow -PassThru `
    -ArgumentList '-m', 'uvicorn', 'fuchibol_api.main:app', '--host', '127.0.0.1', '--port', '8000'

try {
    # Esperar a que los modelos terminen de cargar
    $listo = $false
    for ($i = 0; $i -lt 60 -and -not $backend.HasExited; $i++) {
        try {
            $r = Invoke-RestMethod -Uri 'http://127.0.0.1:8000/salud' -TimeoutSec 2
            if ($r.estado -eq 'ok') { $listo = $true; break }
        } catch { }
        Start-Sleep -Seconds 1
    }
    if (-not $listo) { throw 'El backend no arrancó. Revisa los mensajes de arriba.' }
    Escribir-Ok 'Backend listo'

    Escribir-Paso 'Arrancando el frontend en http://localhost:5173'
    if (-not $SinNavegador) {
        Start-Job -ScriptBlock { Start-Sleep -Seconds 3; Start-Process 'http://localhost:5173' } | Out-Null
    }
    Push-Location $Frontend
    try { npm run dev -- --port 5173 --strictPort } finally { Pop-Location }
} finally {
    if (-not $backend.HasExited) {
        Write-Host "`nDeteniendo el backend..." -ForegroundColor Yellow
        Stop-Process -Id $backend.Id -Force -ErrorAction SilentlyContinue
    }
}
