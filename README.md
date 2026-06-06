# MiniMarket Plus — Backend con Spring Security + JWT

Evaluación **Sumativa Semana 3** — Desarrollo Backend II (PBY2202).
*"Integrando seguridad en aplicaciones Backend"*.

Implementa autenticación y autorización **stateless** con **JSON Web Tokens (JWT)** sobre el backend base del minimarket, e integra protección frente a amenazas comunes (inyección SQL, XSS, CSRF) siguiendo buenas prácticas de la industria.

> **Trabajo incremental.** Esta entrega parte de la base construida en la Formativa S2 (Spring Security + JWT, calificada *Completamente Logrado*) y la consolida con: validación de entrada robusta, manejo centralizado de errores y documentación técnica de la protección frente a amenazas. Ver [`docs/INFORME_TECNICO.md`](docs/INFORME_TECNICO.md) y [`docs/PRUEBAS_SEGURIDAD.md`](docs/PRUEBAS_SEGURIDAD.md).

## Stack
- Java 17 · Spring Boot 3.4.1
- Spring Security · Spring Data JPA · H2 (en memoria)
- jjwt 0.12.6 (firma HS256)

## Cómo ejecutar
```bash
./mvnw spring-boot:run
```
La aplicación queda en `http://localhost:8080`. La consola H2 está en `/h2-console`.

## Usuarios de prueba (sembrados al arrancar)
Contraseña para todos: `password123`

| Usuario    | Rol            |
|------------|----------------|
| `gerente`  | ROLE_GERENTE   |
| `empleado1`| ROLE_EMPLEADO  |
| `cliente1` | ROLE_CLIENTE   |

## Endpoints de autenticación (públicos)
- `POST /api/auth/register` — registra un usuario (cifra la contraseña con BCrypt).
- `POST /api/auth/login` — valida credenciales y devuelve un JWT.

Ejemplo de login:
```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"gerente","password":"password123"}'
```
Usar el token devuelto en las peticiones protegidas:
```
Authorization: Bearer <token>
```

## Autorización por roles
| Recurso | CLIENTE | EMPLEADO | GERENTE |
|---|:---:|:---:|:---:|
| `/api/productos`, `/api/categorias` (GET) | ✓ | ✓ | ✓ |
| `/api/productos`, `/api/categorias` (POST/PUT) | ✗ | ✓ | ✓ |
| `/api/productos`, `/api/categorias` (DELETE) | ✗ | ✗ | ✓ |
| `/api/inventario/**` | ✗ | ✓ | ✓ |
| `/api/carrito/**` | ✓ | ✓ | ✓ |
| `/api/ventas`, `/api/detalle-ventas` (POST) | ✓ | ✓ | ✓ |
| `/api/usuarios/**` | ✗ | ✗ | ✓ |

## Componentes de seguridad
- `security/util/JwtUtil` — genera y valida tokens (HS256, claims `sub`/`roles`/`iat`/`exp`).
- `security/filter/JwtAuthenticationFilter` — `OncePerRequestFilter` que valida el token y autentica al usuario.
- `security/config/SecurityConfig` — STATELESS, filtro JWT y reglas de autorización por rol (`@EnableMethodSecurity`).
- `controller/AuthController` — registro y login.
- `config/DataInitializer` — roles y usuarios de prueba.
- `exception/GlobalExceptionHandler` — respuestas de error consistentes; convierte fallos de validación en `400` con detalle por campo, sin exponer trazas internas.

## Protección frente a amenazas (resumen)
| Amenaza | Mitigación implementada |
|---|---|
| **SQL Injection** | Acceso a datos vía Spring Data JPA / Hibernate (consultas parametrizadas); sin SQL concatenado. |
| **XSS** | API REST que responde JSON (Jackson escapa la salida) + validación de entrada con Bean Validation (`@Pattern`, `@Size`) que rechaza metacaracteres en el borde. |
| **CSRF** | Deshabilitado de forma **justificada**: la API es *stateless* y no usa cookies de sesión; la autenticación viaja en el header `Authorization: Bearer`, no explotable por CSRF. |
| **Acceso no autorizado** | JWT obligatorio + autorización por rol en `SecurityConfig` y `@PreAuthorize`; contraseñas con BCrypt. |
| **Fuga de credenciales/secretos** | `jwt.secret` externalizado por variable de entorno; contraseñas nunca en texto plano. |

Detalle y evidencia de pruebas en [`docs/PRUEBAS_SEGURIDAD.md`](docs/PRUEBAS_SEGURIDAD.md).

## Validación de entrada
Los endpoints de escritura validan el cuerpo con **Bean Validation** (`@Valid`):
- `RegisterRequest` — username alfanumérico de 3–50 caracteres (`@Pattern`), password mínimo 8.
- `Producto` — nombre obligatorio (≤120), precio positivo, stock ≥ 0.
- `Categoria` — nombre obligatorio y único (≤80).

Una petición inválida devuelve `400 Bad Request` con el detalle por campo (ver `GlobalExceptionHandler`).

## Pruebas con Postman
La carpeta [`postman/`](postman/) incluye la colección `MiniMarket_JWT.postman_collection.json`.
Impórtala en Postman, ejecuta primero los **Login** (guardan el token en variables de colección) y luego el resto de peticiones. Incluye casos positivos y negativos con tests automáticos (Runner).

## Configuración JWT
En `application.properties`:
```
jwt.secret=${JWT_SECRET:...}   # en producción usar variable de entorno
jwt.expiration=3600000          # 1 hora
```
