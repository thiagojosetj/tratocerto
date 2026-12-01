package com.tratocerto.domain;

/** Guardas puros de validação de argumentos para o módulo de domínio. */
public final class Preconditions {

    private Preconditions() {}

    /**
     * Garante que a referência não é nula.
     *
     * @param value valor a validar
     * @param name nome do parâmetro para mensagem explícita
     * @param <T> tipo do valor
     * @return o próprio valor quando não nulo
     */
    public static <T> T requireNonNull(T value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
        return value;
    }

    /**
     * Garante que o texto não é nulo nem em branco.
     *
     * @param value texto a validar
     * @param name nome do parâmetro para mensagem explícita
     * @return texto original quando válido
     */
    public static String requireNonBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    /**
     * Garante que o número inteiro longo é estritamente positivo ({@code > 0}).
     *
     * @param value valor numérico
     * @param name nome do parâmetro para mensagem explícita
     * @return o próprio valor quando {@code > 0}
     */
    public static long requirePositive(long value, String name) {
        if (value <= 0L) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        return value;
    }

    /**
     * Garante que o número inteiro longo não é negativo ({@code >= 0}).
     *
     * @param value valor numérico
     * @param name nome do parâmetro para mensagem explícita
     * @return o próprio valor quando {@code >= 0}
     */
    public static long requireNonNegative(long value, String name) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must not be negative");
        }
        return value;
    }
}
