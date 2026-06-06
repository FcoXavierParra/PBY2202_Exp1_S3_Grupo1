package com.minimarket.security.config;

import com.minimarket.security.filter.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Configuracion de seguridad personalizada para MiniMarket Plus.
 *
 * Migra el esquema stateful (formLogin) de la semana 1 a un esquema STATELESS
 * basado en JWT (semana 2):
 *  - Deshabilita la autenticacion por defecto (formLogin/httpBasic).
 *  - No crea sesiones HTTP (SessionCreationPolicy.STATELESS).
 *  - Registra el JwtAuthenticationFilter antes del filtro estandar de
 *    usuario/contrasena de Spring Security.
 *  - Define la autorizacion basada en roles CLIENTE / EMPLEADO / GERENTE.
 *
 * @EnableMethodSecurity habilita ademas el uso de @PreAuthorize a nivel de metodo.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // CSRF se deshabilita porque la API es stateless y no usa cookies de sesion.
                .csrf(csrf -> csrf.disable())
                // Sin estado: no se crean ni usan sesiones HTTP (autenticacion por token).
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Respuestas JSON consistentes ante fallos de seguridad (sin exponer detalles internos):
                //  - 401 cuando falta el token o es invalido (no autenticado)
                //  - 403 cuando el usuario esta autenticado pero su rol no tiene permiso
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authEx) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"error\":\"No autenticado: token ausente o invalido\"}");
                        })
                        .accessDeniedHandler((request, response, deniedEx) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"error\":\"Acceso denegado: no cuenta con permisos para este recurso\"}");
                        })
                )
                .authorizeHttpRequests(auth -> auth
                        // --- Rutas publicas ---
                        .requestMatchers("/api/auth/**").permitAll()   // registro y login
                        .requestMatchers("/public/**").permitAll()     // recurso publico
                        .requestMatchers("/h2-console/**").permitAll()  // consola H2 (solo desarrollo)

                        // --- Gestion de usuarios: solo GERENTE ---
                        .requestMatchers("/api/usuarios/**").hasRole("GERENTE")

                        // --- Catalogo (productos/categorias): lectura para cualquier autenticado;
                        //     escritura solo EMPLEADO/GERENTE; borrado solo GERENTE ---
                        .requestMatchers(HttpMethod.GET, "/api/productos/**", "/api/categorias/**")
                            .hasAnyRole("CLIENTE", "EMPLEADO", "GERENTE")
                        .requestMatchers(HttpMethod.DELETE, "/api/productos/**", "/api/categorias/**")
                            .hasRole("GERENTE")
                        .requestMatchers("/api/productos/**", "/api/categorias/**")
                            .hasAnyRole("EMPLEADO", "GERENTE")

                        // --- Inventario: operativo de EMPLEADO/GERENTE; borrado solo GERENTE ---
                        .requestMatchers(HttpMethod.DELETE, "/api/inventario/**").hasRole("GERENTE")
                        .requestMatchers("/api/inventario/**").hasAnyRole("EMPLEADO", "GERENTE")

                        // --- Carrito: propio del CLIENTE (tambien accesible por EMPLEADO/GERENTE) ---
                        .requestMatchers("/api/carrito/**").hasAnyRole("CLIENTE", "EMPLEADO", "GERENTE")

                        // --- Ventas y detalle de ventas ---
                        .requestMatchers(HttpMethod.POST, "/api/ventas/**", "/api/detalle-ventas/**")
                            .hasAnyRole("CLIENTE", "EMPLEADO", "GERENTE")
                        .requestMatchers(HttpMethod.DELETE, "/api/ventas/**", "/api/detalle-ventas/**")
                            .hasRole("GERENTE")
                        .requestMatchers("/api/ventas/**", "/api/detalle-ventas/**")
                            .hasAnyRole("EMPLEADO", "GERENTE")

                        // --- Cualquier otra peticion requiere autenticacion ---
                        .anyRequest().authenticated()
                )
                // Permite que la consola H2 se muestre en un frame (solo desarrollo).
                .headers(headers -> headers.frameOptions(frame -> frame.disable()))
                // Registra el filtro JWT antes de la autenticacion estandar de Spring Security.
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authConfig) throws Exception {
        return authConfig.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(); // Hashing seguro de contrasenas (BCrypt)
    }
}
