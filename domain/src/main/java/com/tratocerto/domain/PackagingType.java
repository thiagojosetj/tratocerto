package com.tratocerto.domain;

/** Tipo comercial de embalagem comprada pelo produtor. */
public enum PackagingType {
    SACK("saco", "sacos"),
    BIG_BAG("big bag", "big bags"),
    BULK_TONNE("tonelada", "toneladas");

    private final String singularLabel;
    private final String pluralLabel;

    PackagingType(String singularLabel, String pluralLabel) {
        this.singularLabel = singularLabel;
        this.pluralLabel = pluralLabel;
    }

    /**
     * Retorna o rótulo no singular em português.
     *
     * @return rótulo singular
     */
    public String singularLabel() {
        return singularLabel;
    }

    /**
     * Retorna o rótulo no plural em português.
     *
     * @return rótulo plural
     */
    public String pluralLabel() {
        return pluralLabel;
    }

    /**
     * Seleciona o rótulo singular apenas quando a quantidade inteira é 1.
     *
     * @param count quantidade inteira de embalagens
     * @return rótulo flexionado
     */
    public String labelFor(long count) {
        return count == 1L ? singularLabel : pluralLabel;
    }
}
