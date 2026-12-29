package com.tratocerto.app.service;

/** Exceção de validação segura em português para fluxos SSR da área do vendedor (sem PII ou stack trace). */
public class SellerValidationException extends OperationalValidationException {

    private static final long serialVersionUID = 1L;

    /**
     * Cria exceção de validação com mensagem orientada ao usuário.
     *
     * @param message mensagem segura em PT-BR
     */
    public SellerValidationException(String message) {
        super(message);
    }
}
