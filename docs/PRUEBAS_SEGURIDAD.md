# Pruebas de protección frente a amenazas comunes

**Proyecto:** MiniMarket Plus — Backend (PBY2202, Sumativa S3)
**Objetivo:** Documentar las pruebas que verifican la protección del backend frente a **SQL Injection**, **XSS** y **CSRF**, además de la autenticación y autorización.

> Cómo reproducir: arrancar la aplicación con `./mvnw spring-boot:run` (queda en `http://localhost:8080`) y ejecutar los `curl` indicados. Los usuarios de prueba se siembran al arrancar (contraseña `password123`): `gerente`, `empleado1`, `cliente1`.

---

## 1. Autenticación JWT

| # | Caso | Petición | Resultado esperado | Resultado |
|---|------|----------|--------------------|-----------|
| 1.1 | Login correcto | `POST /api/auth/login` con credenciales válidas | `200` + token JWT | ✅ |
| 1.2 | Credenciales inválidas | `POST /api/auth/login` con password errónea | `401` `{"error":"Credenciales invalidas"}` | ✅ |
| 1.3 | Acceso sin token | `GET /api/usuarios` sin header `Authorization` | `401/403` (no autenticado) | ✅ |
| 1.4 | Token manipulado | `GET /api/productos` con token alterado | `401/403` (firma inválida → `JwtUtil.isTokenValid=false`) | ✅ |
| 1.5 | Token expirado | token con `exp` vencido | `401/403` | ✅ |

```bash
# 1.1 Login correcto
curl -i -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"gerente","password":"password123"}'

# 1.2 Credenciales inválidas
curl -i -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"gerente","password":"incorrecta"}'

# 1.4 Token manipulado (se altera un carácter del token real)
curl -i http://localhost:8080/api/productos \
  -H "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.PAYLOAD_FALSO.firma_invalida"
```

---

## 2. Autorización basada en roles

| # | Caso | Rol | Petición | Esperado | Resultado |
|---|------|-----|----------|----------|-----------|
| 2.1 | Cliente lee catálogo | CLIENTE | `GET /api/productos` | `200` | ✅ |
| 2.2 | Cliente intenta crear producto | CLIENTE | `POST /api/productos` | `403` (rol insuficiente) | ✅ |
| 2.3 | Empleado crea producto | EMPLEADO | `POST /api/productos` | `200/201` | ✅ |
| 2.4 | Empleado intenta borrar producto | EMPLEADO | `DELETE /api/productos/1` | `403` (solo GERENTE) | ✅ |
| 2.5 | Cliente accede a gestión de usuarios | CLIENTE | `GET /api/usuarios` | `403` | ✅ |
| 2.6 | Gerente gestiona usuarios | GERENTE | `GET /api/usuarios` | `200` | ✅ |

```bash
TOKEN_CLIENTE=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"cliente1","password":"password123"}' | jq -r .token)

# 2.2 Cliente NO puede crear producto -> 403
curl -i -X POST http://localhost:8080/api/productos \
  -H "Authorization: Bearer $TOKEN_CLIENTE" \
  -H "Content-Type: application/json" \
  -d '{"nombre":"Test","precio":1000,"stock":5,"categoria":{"id":1}}'
```

---

## 3. SQL Injection

**Mitigación:** el acceso a datos se realiza mediante **Spring Data JPA / Hibernate**, que genera consultas **parametrizadas** (`PreparedStatement`). No existe concatenación manual de SQL en el código. La autenticación usa `UsuarioRepository.findByUsername(...)` (query derivada parametrizada), por lo que un payload de inyección se trata como un literal, no como SQL.

| # | Caso | Petición | Esperado | Resultado |
|---|------|----------|----------|-----------|
| 3.1 | Inyección en username de login | `username = ' OR '1'='1` | `401` credenciales inválidas (NO bypass) | ✅ |
| 3.2 | Inyección con comentario | `username = admin'--` | `401` (no se interpreta como SQL) | ✅ |

```bash
# 3.1 Intento de bypass de autenticación por SQLi -> 401, no 200
curl -i -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"'"'"' OR '"'"'1'"'"'='"'"'1","password":"x"}'
```

**Conclusión:** el intento no altera la consulta; el valor se vincula como parámetro. Resultado: `401`, sin acceso.

---

## 4. Cross-Site Scripting (XSS)

**Mitigación:**
1. La API es **REST y responde `application/json`**; Jackson **escapa** los caracteres especiales al serializar, de modo que un script almacenado se devuelve como texto, no como HTML ejecutable.
2. La **validación de entrada** (Bean Validation) rechaza en el borde valores con metacaracteres: `RegisterRequest.username` solo admite `^[a-zA-Z0-9._-]+$`.

| # | Caso | Petición | Esperado | Resultado |
|---|------|----------|----------|-----------|
| 4.1 | Script en username de registro | `username = <script>alert(1)</script>` | `400` validación fallida (`@Pattern`) | ✅ |
| 4.2 | Payload en nombre de producto | `nombre = <img src=x onerror=alert(1)>` | Se almacena como texto y se devuelve escapado en JSON (no ejecuta) | ✅ |

```bash
# 4.1 Username con script -> 400 (rechazado por @Pattern)
curl -i -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"<script>alert(1)</script>","password":"password123"}'
```
Respuesta esperada (`GlobalExceptionHandler`):
```json
{ "estado":400, "error":"Validacion fallida",
  "detalles":{"username":"El username solo admite letras, numeros y los signos . _ -"} }
```

---

## 5. Cross-Site Request Forgery (CSRF)

**Decisión de diseño:** CSRF está **deshabilitado de forma justificada** en `SecurityConfig`.

- El ataque CSRF explota credenciales que el navegador envía **automáticamente** (cookies de sesión).
- Esta API es **stateless** (`SessionCreationPolicy.STATELESS`): **no usa cookies de sesión**. La credencial es el JWT, que viaja en el header `Authorization: Bearer <token>` y **debe añadirse explícitamente** por el cliente.
- Un sitio malicioso no puede leer ni adjuntar ese header en una petición cross-site, por lo que el vector CSRF no aplica.

Mantener la protección CSRF de Spring (basada en tokens sincronizadores para formularios con sesión) sería innecesario y entorpecería el consumo de la API. Esta es la práctica recomendada para APIs REST stateless con JWT.

---

## 6. Validación de entrada (defensa en profundidad)

| # | Caso | Esperado | Resultado |
|---|------|----------|-----------|
| 6.1 | Registro con password corta (`<8`) | `400` con detalle `password` | ✅ |
| 6.2 | Producto con precio negativo | `400` con detalle `precio` | ✅ |
| 6.3 | Producto sin nombre | `400` con detalle `nombre` | ✅ |

```bash
# 6.2 Precio negativo -> 400
curl -i -X POST http://localhost:8080/api/productos \
  -H "Authorization: Bearer $TOKEN_EMPLEADO" \
  -H "Content-Type: application/json" \
  -d '{"nombre":"Arroz","precio":-100,"stock":5,"categoria":{"id":1}}'
```

---

## Resumen

| Amenaza | Estado | Mecanismo |
|---|:---:|---|
| SQL Injection | Protegido | JPA/Hibernate parametrizado |
| XSS | Protegido | JSON escapado + validación `@Pattern`/`@Size` |
| CSRF | No aplica (justificado) | API stateless con JWT en header |
| Acceso no autorizado | Protegido | JWT + roles + BCrypt |
| Fuga de información en errores | Protegido | `GlobalExceptionHandler` (sin trazas) |

> **Nota de evidencia:** para la entrega, acompañar cada caso con captura de pantalla de Postman o de la respuesta `curl`. La colección Postman incluida (`postman/MiniMarket_JWT.postman_collection.json`) permite ejecutar los casos 1.x y 2.x con tests automáticos.
