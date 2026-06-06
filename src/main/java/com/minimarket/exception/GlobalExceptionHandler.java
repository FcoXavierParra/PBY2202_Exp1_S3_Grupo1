package com.minimarket.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Manejo centralizado de errores de la API.
 *
 * Su objetivo principal en el contexto de seguridad es devolver respuestas
 * consistentes y controladas cuando la validacion de entrada (Bean Validation)
 * rechaza una peticion. De esta forma:
 *  - El cliente recibe un detalle claro de que campo fallo y por que (400).
 *  - La aplicacion NO expone trazas de pila ni detalles internos que pudieran
 *    ayudar a un atacante (evita fuga de informacion).
 *
 * Esto respalda la proteccion frente a entradas maliciosas (XSS / inyeccion),
 * ya que cualquier dato que no cumpla las restricciones se rechaza en el borde.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Se dispara cuando un @RequestBody anotado con @Valid no cumple las
     * restricciones de Bean Validation. Devuelve 400 con el mapa campo -> mensaje.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errores = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errores.put(error.getField(), error.getDefaultMessage());
        }

        Map<String, Object> body = new HashMap<>();
        body.put("estado", HttpStatus.BAD_REQUEST.value());
        body.put("error", "Validacion fallida");
        body.put("detalles", errores);
        return ResponseEntity.badRequest().body(body);
    }
}
