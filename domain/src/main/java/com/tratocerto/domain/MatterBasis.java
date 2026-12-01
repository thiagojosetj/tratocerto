package com.tratocerto.domain;

/** Base de expressão da taxa de consumo configurada pelo vendedor ou declarada. */
public enum MatterBasis {
    AS_FED("Matéria natural (produto tal qual)"),
    DRY_MATTER("Matéria seca");

    private final String labelPtBr;

    MatterBasis(String labelPtBr) {
        this.labelPtBr = labelPtBr;
    }

    /**
     * Retorna a descrição em português da base de matéria.
     *
     * @return rótulo em português
     */
    public String labelPtBr() {
        return labelPtBr;
    }
}
