# Informe Técnico — Integración de Seguridad en Backend

**Asignatura:** Desarrollo Backend II (PBY2202) — Experiencia 1, Semana 3 (Sumativa)
**Proyecto:** MiniMarket Plus — API Backend
**Integrantes:** _(completar)_
**Profesor:** Ányelo Castellón Ríos
**Fecha:** _(completar)_
**Repositorio GitHub:** _(completar enlace del repositorio S3)_

> Este informe sigue la estructura de la pauta de evaluación, de modo que cada sección
> responde directamente a un criterio evaluado.

---

## 1. Análisis de amenazas de seguridad (Criterio 1)

### 1.1 Contexto del proyecto
"MiniMarket Plus" es una cadena de minimarkets con 10 sucursales y planes de expansión. Su
backend gestiona **inventario centralizado, ventas/pedidos en línea y usuarios** (clientes y
empleados), manejando **datos personales y transacciones**. Esto obliga a cumplir la **Ley
N.º 19.628 de Protección de la Vida Privada (Chile)** y a proteger información sensible.

El backend reutilizado proviene de "Desarrollo Backend I": una API REST (Spring Boot + JPA + H2)
que originalmente **no incorporaba mecanismos de seguridad**. Sobre esa base se integra la capa
de seguridad.

### 1.2 Amenazas identificadas y su impacto

| # | Amenaza | Cómo aplica a MiniMarket Plus | Impacto |
|---|---------|-------------------------------|---------|
| A1 | **Acceso no autorizado** a datos/operaciones | Sin autenticación, cualquiera consulta o modifica productos, inventario, ventas y usuarios | Fuga de datos personales, manipulación de stock y precios, fraude |
| A2 | **SQL Injection** | Entradas (login, búsquedas, alta de productos) que lleguen a la BD | Lectura/alteración/borrado masivo de datos; bypass de login |
| A3 | **Cross-Site Scripting (XSS)** | Texto malicioso almacenado (ej. nombre de producto) y reflejado a un cliente web | Robo de sesión/tokens en el front, ejecución de scripts |
| A4 | **CSRF** | Acciones forzadas desde un sitio malicioso aprovechando credenciales del navegador | Operaciones no consentidas (solo relevante con sesiones por cookie) |
| A5 | **Robo / manipulación de credenciales y tokens** | Contraseñas en texto plano, secreto JWT expuesto, tokens sin expiración | Suplantación de identidad, escalamiento de privilegios |
| A6 | **Escalamiento de privilegios** | Un cliente accediendo a operaciones de empleado/gerente | Acceso a gestión de usuarios, borrado de datos |
| A7 | **Fuga de información en errores** | Trazas de pila o mensajes internos en respuestas de error | Reconocimiento del sistema por un atacante |

Estas amenazas se corresponden con varias categorías de **OWASP Top 10** (A01 Broken Access
Control, A03 Injection, A07 Identification & Authentication Failures, A05 Security Misconfiguration).

---

## 2. Selección de la estrategia y framework de seguridad (Criterio 1 / 2)

### 2.1 Estrategias de autenticación evaluadas

| Estrategia | Ventajas | Desventajas | ¿Apta para el caso? |
|------------|----------|-------------|---------------------|
| **En memoria** | Rápida de configurar | No persiste usuarios; solo pruebas | No (no escalable) |
| **JDBC / Base de datos (sesión)** | Persistente | Stateful: el servidor guarda sesión; escala peor; requiere CSRF | Parcial |
| **LDAP / LDAPS** | Centraliza identidades corporativas | Requiere infraestructura de directorio; sobredimensionado para clientes finales | No para este alcance |
| **JWT (stateless)** | Sin estado en servidor, escalable horizontalmente, ideal para API REST/microservicios, transporta roles | Hay que gestionar expiración y firma con cuidado | **Sí (seleccionada)** |

### 2.2 Justificación de JWT
Se selecciona **JWT** porque:
- El caso exige **sesiones stateless** y escalabilidad ante el crecimiento (más sucursales/usuarios).
- Una API REST consumida por web/móvil se beneficia de un token autocontenido que viaja en el
  header `Authorization`, evitando estado de sesión en el servidor.
- JWT transporta los **roles** como *claim*, habilitando autorización por rol sin consultar la BD
  en cada petición.

**Framework:** **Spring Security**, por integración nativa con Spring Boot, soporte de filtros,
`UserDetailsService`, codificadores de contraseña (BCrypt) y autorización declarativa por rol.

### 2.3 Usuarios y roles definidos
| Rol | Perfil | Nivel de acceso |
|-----|--------|-----------------|
| `ROLE_CLIENTE` | Cliente final | Lectura de catálogo, carrito, crear ventas propias |
| `ROLE_EMPLEADO` | Personal de sucursal | Gestión operativa de catálogo e inventario |
| `ROLE_GERENTE` | Administrador | Control total, incl. gestión de usuarios y borrados |

---

## 3. Guía de configuración del framework de seguridad (Criterio 2 / 3)

### 3.1 Dependencias (`pom.xml`)
- `spring-boot-starter-security` — framework de seguridad.
- `spring-boot-starter-web` — API REST.
- `spring-boot-starter-validation` — Bean Validation (`@Valid`).
- `io.jsonwebtoken:jjwt-*` 0.12.6 — generación y validación de JWT.
- `spring-boot-starter-data-jpa` + H2 — persistencia.

### 3.2 Almacenamiento seguro de contraseñas
`SecurityConfig` define un `PasswordEncoder` con **BCrypt**. Las contraseñas se cifran al
registrar (`AuthController.register` → `passwordEncoder.encode(...)`) y **nunca** se guardan en
texto plano.

### 3.3 Autenticación: `UserDetailsService`
`CustomUserDetailsService` carga el usuario desde la base de datos (`UsuarioRepository`) y lo
adapta a `CustomUserDetails`, exponiendo sus roles como `GrantedAuthority`.

### 3.4 JWT: generación y validación
`JwtUtil` (algoritmo **HS256**):
- `generateToken(username, roles)` — emite token firmado con *claims* `sub`, `roles`, `iat`, `exp`.
- `isTokenValid(token, username)` — verifica firma (al parsear) y expiración.
- La **clave secreta** y la **expiración** se inyectan desde `application.properties`
  (`jwt.secret`, `jwt.expiration`); el secreto se externaliza por variable de entorno `JWT_SECRET`.

### 3.5 Filtro de autenticación
`JwtAuthenticationFilter` (`OncePerRequestFilter`) intercepta cada petición, extrae el token del
header `Authorization: Bearer`, lo valida y, si es correcto, establece la autenticación en el
`SecurityContext`. Se registra **antes** de `UsernamePasswordAuthenticationFilter`.

### 3.6 Configuración central (`SecurityConfig`)
- `csrf.disable()` — justificado (API stateless, ver §4.4).
- `sessionCreationPolicy(STATELESS)` — sin sesiones HTTP.
- Reglas de autorización por ruta/método y rol (`requestMatchers(...).hasRole/hasAnyRole`).
- `@EnableMethodSecurity` — habilita `@PreAuthorize` a nivel de método (ej. `UsuarioController`).
- `addFilterBefore(jwtAuthenticationFilter, ...)`.

### 3.7 Matriz de roles y permisos por endpoint (Criterio 4)
| Recurso | CLIENTE | EMPLEADO | GERENTE |
|---|:---:|:---:|:---:|
| `/api/auth/**` (login, register) | público | público | público |
| `/api/productos`, `/api/categorias` — GET | ✓ | ✓ | ✓ |
| `/api/productos`, `/api/categorias` — POST/PUT | ✗ | ✓ | ✓ |
| `/api/productos`, `/api/categorias` — DELETE | ✗ | ✗ | ✓ |
| `/api/inventario/**` | ✗ | ✓ | ✓ |
| `/api/carrito/**` | ✓ | ✓ | ✓ |
| `/api/ventas`, `/api/detalle-ventas` — POST | ✓ | ✓ | ✓ |
| `/api/ventas`, `/api/detalle-ventas` — DELETE | ✗ | ✗ | ✓ |
| `/api/usuarios/**` | ✗ | ✗ | ✓ |

---

## 4. Explicación técnica: cómo las configuraciones protegen el backend (Criterio 3 / 5)

### 4.1 Contra acceso no autorizado y escalamiento (A1, A6)
Toda ruta distinta de las públicas exige `authenticated()`. El JWT contiene los roles; las reglas
`hasRole/hasAnyRole` y `@PreAuthorize` garantizan que cada perfil acceda **solo** a sus recursos.
Un cliente que intente `POST /api/productos` recibe **403**.

### 4.2 Contra SQL Injection (A2)
El acceso a datos usa **Spring Data JPA**, que genera consultas **parametrizadas**. No hay SQL
concatenado. Un payload como `' OR '1'='1` se trata como literal → el login devuelve **401**, no
hay bypass. (Ver `docs/PRUEBAS_SEGURIDAD.md` §3.)

### 4.3 Contra XSS (A3)
1. La API responde **JSON**; Jackson escapa la salida, evitando ejecución de scripts.
2. **Bean Validation** rechaza entradas peligrosas en el borde: `RegisterRequest.username` solo
   admite `^[a-zA-Z0-9._-]+$`, bloqueando `<script>` y similares con **400**.

### 4.4 Contra CSRF (A4) — decisión justificada
CSRF se **deshabilita** porque la API es **stateless** y autentica por header `Authorization:
Bearer`, no por cookies de sesión que el navegador envíe automáticamente. Sin cookie de sesión,
el vector CSRF clásico no aplica. Es la práctica recomendada para APIs REST con JWT.

### 4.5 Contra robo de credenciales/tokens (A5)
- Contraseñas con **BCrypt** (hash + salt), nunca en claro.
- Tokens **firmados (HS256)** y con **expiración**; un token manipulado falla la verificación de
  firma → **401**.
- Secreto JWT **externalizado** (`JWT_SECRET`), no hardcodeado en el repositorio.

### 4.6 Contra fuga de información en errores (A7)
`GlobalExceptionHandler` centraliza los errores y devuelve respuestas controladas (ej. `400` con
detalle por campo en validación) **sin** trazas de pila ni detalles internos.

### 4.7 Cumplimiento normativo (Ley 19.628)
El cifrado de contraseñas, el control de acceso por rol y la minimización de exposición de datos
en las respuestas contribuyen al **resguardo de datos personales** exigido por la legislación
chilena de protección de datos.

---

## 5. Pruebas realizadas (Criterio 5)
Las pruebas funcionales y de seguridad (autenticación, autorización por rol, SQLi, XSS, CSRF y
validación) están documentadas con casos y comandos reproducibles en
[`docs/PRUEBAS_SEGURIDAD.md`](PRUEBAS_SEGURIDAD.md). La colección Postman incluida
(`postman/MiniMarket_JWT.postman_collection.json`) automatiza los casos de autenticación y roles.

> Adjuntar capturas de pantalla de las ejecuciones como evidencia en la entrega.

---

## 6. Publicación en GitHub (Criterio 6)
El proyecto se publica en un repositorio con estructura estándar Maven, `README.md` con guía de
ejecución, `docs/` con este informe y las pruebas, y `.gitignore` que excluye artefactos de
compilación (`target/`) y archivos de IDE. _(Pegar aquí el enlace del repositorio S3.)_

---

## 7. Conclusiones
- Se integró una capa de seguridad **completa** sobre el backend base: autenticación JWT
  stateless, autorización por roles, cifrado de contraseñas y validación de entrada.
- La protección frente a las amenazas identificadas (SQLi, XSS, CSRF, acceso no autorizado) se
  fundamenta en mecanismos del framework y buenas prácticas, no en parches puntuales.
- Las decisiones de diseño (p. ej. deshabilitar CSRF) están **justificadas** según el modelo
  stateless, alineadas con estándares de la industria (OWASP).
- El resultado es una base segura, mantenible y escalable, acorde a las necesidades de
  MiniMarket Plus.
