package com.tratocerto.app.service;

/**
 * Exceção lançada tanto para recursos inexistentes quanto para acesso cruzado não autorizado (sempre HTTP 404, nunca
 * 403, conforme AGENTS.md §6.1 e ADR-011).
 */
public class ResourceNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Cria exceção com mensagem genérica livre de PII ou pistas sobre existência do recurso. */
    public ResourceNotFoundException() {
        super("Recurso não encontrado.");
    }
}
