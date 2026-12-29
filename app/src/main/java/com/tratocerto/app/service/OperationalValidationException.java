package com.tratocerto.app.service;

/** Exceção de validação segura em português para fluxos operacionais SSR (sem PII ou stack trace). */
public class OperationalValidationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Cria exceção de validação com mensagem orientada ao usuário.
     *
     * @param message mensagem segura em PT-BR
     */
    public OperationalValidationException(String message) {
        super(message);
    }
}
