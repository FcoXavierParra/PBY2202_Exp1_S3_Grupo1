# =====================================================================
#  Script de EVIDENCIAS de seguridad - MiniMarket Plus (S3)
#  Para CADA caso muestra en pantalla, de forma autoexplicativa:
#     - Proposito / resultado esperado
#     - El COMANDO curl exacto que se ejecuta (paso a paso)
#     - La peticion (verbo + ruta + cuerpo JSON + rol/token)
#     - La RESPUESTA con su codigo HTTP
#
#  Nota: CSRF no aparece como caso en runtime porque es una DECISION DE
#  DISENO (API stateless con JWT en header => CSRF no aplica); se explica
#  en el informe y en docs/PRUEBAS_SEGURIDAD.md, no se prueba con curl.
#
#  REQUISITOS:
#   1) App CORRIENDO en otra terminal:
#         cd minimarket-S3-sumativa
#         .\mvnw.cmd spring-boot:run          (http://localhost:8080)
#   2) Ejecutar este script en una segunda terminal:
#         powershell -ExecutionPolicy Bypass -File docs\evidencias.ps1
# =====================================================================

$BASE = 'http://localhost:8080'

function NuevoBody($json) {
    $f = Join-Path $env:TEMP ("mm_body_{0}.json" -f ([guid]::NewGuid().ToString('N')))
    Set-Content -Path $f -Value $json -Encoding utf8
    return $f
}

# --- Helper unico: imprime el detalle del caso y ejecuta la peticion ---
function Prueba {
    param(
        [string]$Numero,
        [string]$Titulo,
        [string]$Esperado,
        [string]$Metodo,
        [string]$Ruta,
        [string]$Token,
        [string]$TokenRol,
        [string]$Body
    )
    Write-Host ""
    Write-Host ("=" * 76) -ForegroundColor Cyan
    Write-Host (" CASO {0}  -  {1}" -f $Numero, $Titulo) -ForegroundColor Cyan
    Write-Host ("=" * 76) -ForegroundColor Cyan
    Write-Host (" Proposito / esperado : {0}" -f $Esperado) -ForegroundColor Yellow
    Write-Host " Peticion:" -ForegroundColor Gray
    Write-Host ("   {0} {1}{2}" -f $Metodo, $BASE, $Ruta) -ForegroundColor White
    if ($TokenRol) { Write-Host ("   Authorization: Bearer <token de {0}>" -f $TokenRol) -ForegroundColor White }
    elseif ($Token) { Write-Host ("   Authorization: Bearer {0}" -f $Token) -ForegroundColor White }
    if ($Body) { Write-Host ("   Cuerpo (JSON): {0}" -f $Body) -ForegroundColor White }

    $curlArgs = @('-s', '-i', '-X', $Metodo, "$BASE$Ruta")
    $mostrar  = "curl -i -X $Metodo `"$BASE$Ruta`""
    if ($Token) { $curlArgs += @('-H', "Authorization: Bearer $Token"); $mostrar += " -H `"Authorization: Bearer <token>`"" }
    if ($Body)  { $f = NuevoBody $Body; $curlArgs += @('-H', 'Content-Type: application/json', '-d', "@$f"); $mostrar += " -H `"Content-Type: application/json`" -d '$Body'" }
    Write-Host " Comando ejecutado:" -ForegroundColor Gray
    Write-Host ("   {0}" -f $mostrar) -ForegroundColor DarkGray
    Write-Host " Respuesta:" -ForegroundColor Gray
    & curl.exe @curlArgs
    Write-Host ""
}

# --- 0) Verificar que la app responde ---
Write-Host "Verificando que la aplicacion este arriba en $BASE ..." -ForegroundColor Gray
try {
    Invoke-WebRequest "$BASE/api/auth/login" -Method POST -ContentType 'application/json' `
        -Body '{"username":"x","password":"x"}' -TimeoutSec 5 -ErrorAction Stop | Out-Null
} catch {
    if (-not $_.Exception.Response) {
        Write-Host "No se pudo conectar. Inicia la app con: .\mvnw.cmd spring-boot:run" -ForegroundColor Red
        exit 1
    }
}
Write-Host "Aplicacion disponible." -ForegroundColor Green

# --- Tokens por rol (usuarios sembrados, contrasena: password123) ---
function Login($user, $pass) {
    try {
        $r = Invoke-RestMethod "$BASE/api/auth/login" -Method POST -ContentType 'application/json' `
            -Body (@{ username = $user; password = $pass } | ConvertTo-Json)
        return $r.token
    } catch { return $null }
}
$TOK_GERENTE  = Login 'gerente'   'password123'
$TOK_EMPLEADO = Login 'empleado1' 'password123'
$TOK_CLIENTE  = Login 'cliente1'  'password123'

# =====================================================================
#  GRUPO 1 - Autenticacion JWT
# =====================================================================
Prueba -Numero '1.1' -Titulo 'Login exitoso (token JWT)' `
    -Esperado '200 OK + campo token' `
    -Metodo 'POST' -Ruta '/api/auth/login' `
    -Body '{"username":"gerente","password":"password123"}'

Prueba -Numero '1.2' -Titulo 'Login con credenciales invalidas' `
    -Esperado '401 Unauthorized {error: Credenciales invalidas}' `
    -Metodo 'POST' -Ruta '/api/auth/login' `
    -Body '{"username":"gerente","password":"CLAVE_ERRONEA"}'

Prueba -Numero '1.3' -Titulo 'Acceso a endpoint protegido SIN token' `
    -Esperado '401/403 (no autenticado)' `
    -Metodo 'GET' -Ruta '/api/usuarios'

Prueba -Numero '1.4' -Titulo 'Acceso con token MANIPULADO (firma invalida)' `
    -Esperado '401/403 (firma no valida)' `
    -Metodo 'GET' -Ruta '/api/productos' `
    -Token 'eyJhbGciOiJIUzI1NiJ9.AAAA.firma_falsa'

# =====================================================================
#  GRUPO 2 - Autorizacion por roles
# =====================================================================
Prueba -Numero '2.1' -Titulo 'CLIENTE lee el catalogo (acceso permitido)' `
    -Esperado '200 OK (CLIENTE puede leer productos)' `
    -Metodo 'GET' -Ruta '/api/productos' -Token $TOK_CLIENTE -TokenRol 'CLIENTE'

Prueba -Numero '2.2' -Titulo 'CLIENTE intenta crear producto (rol insuficiente)' `
    -Esperado '403 Forbidden' `
    -Metodo 'POST' -Ruta '/api/productos' -Token $TOK_CLIENTE -TokenRol 'CLIENTE' `
    -Body '{"nombre":"Test","precio":1000,"stock":5,"categoria":{"id":1}}'

Prueba -Numero '2.3' -Titulo 'GERENTE accede a gestion de usuarios' `
    -Esperado '200 OK' `
    -Metodo 'GET' -Ruta '/api/usuarios' -Token $TOK_GERENTE -TokenRol 'GERENTE'

# =====================================================================
#  GRUPO 3 - SQL Injection
# =====================================================================
Prueba -Numero '3.1' -Titulo 'SQL Injection en login (intento de bypass)' `
    -Esperado '401 (el payload se trata como literal, NO hay bypass)' `
    -Metodo 'POST' -Ruta '/api/auth/login' `
    -Body '{"username":"'' OR ''1''=''1","password":"x"}'

# =====================================================================
#  GRUPO 4 - XSS
# =====================================================================
Prueba -Numero '4.1' -Titulo 'XSS en registro: username con <script>' `
    -Esperado '400 Bad Request (rechazado por @Pattern)' `
    -Metodo 'POST' -Ruta '/api/auth/register' `
    -Body '{"username":"<script>alert(1)</script>","password":"password123"}'

# =====================================================================
#  GRUPO 5 - Validacion de entrada (defensa en profundidad)
# =====================================================================
Prueba -Numero '5.1' -Titulo 'Producto con precio NEGATIVO (EMPLEADO)' `
    -Esperado '400 Bad Request (detalle: precio)' `
    -Metodo 'POST' -Ruta '/api/productos' -Token $TOK_EMPLEADO -TokenRol 'EMPLEADO' `
    -Body '{"nombre":"Arroz","precio":-100,"stock":5,"categoria":{"id":1}}'

Prueba -Numero '5.2' -Titulo 'Producto SIN nombre (EMPLEADO)' `
    -Esperado '400 Bad Request (detalle: nombre)' `
    -Metodo 'POST' -Ruta '/api/productos' -Token $TOK_EMPLEADO -TokenRol 'EMPLEADO' `
    -Body '{"precio":1000,"stock":5,"categoria":{"id":1}}'

# =====================================================================
Write-Host ("=" * 76) -ForegroundColor Green
Write-Host " FIN DE LAS EVIDENCIAS - captura cada bloque CASO x.x para el informe" -ForegroundColor Green
Write-Host ("=" * 76) -ForegroundColor Green

Get-ChildItem $env:TEMP -Filter 'mm_body_*.json' -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue
