package com.tratocerto.app.web;

import com.tratocerto.app.service.ResourceNotFoundException;
import org.springframework.beans.InvalidPropertyException;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Tratamento global garantindo HTTP 404 uniforme e páginas de erro genéricas sem PII ou stack trace. */
@ControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Retorna HTTP 404 para recurso ou rota inexistente, acesso cruzado ou ausência de consentimento LGPD.
     */
    @ExceptionHandler({ResourceNotFoundException.class, NoResourceFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String handleNotFound() {
        return "error-404";
    }

    /** Retorna HTTP 400 genérico quando parâmetros ou payloads de formulário são inválidos ou ausentes. */
    @ExceptionHandler({
        MethodArgumentTypeMismatchException.class,
        MissingServletRequestParameterException.class,
        BindException.class,
        InvalidPropertyException.class
    })
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public String handleBadRequest() {
        return "error";
    }

    /** Retorna HTTP 405 genérico quando o método HTTP não é suportado pela rota. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    @ResponseStatus(HttpStatus.METHOD_NOT_ALLOWED)
    public String handleMethodNotAllowed() {
        return "error";
    }
}
