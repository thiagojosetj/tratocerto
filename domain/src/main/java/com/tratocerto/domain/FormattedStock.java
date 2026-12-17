package com.tratocerto.domain;

/**
 * Decomposição exata de uma {@link Mass} em unidades comerciais inteiras e restante em gramas (ADR-008).
 *
 * <p>Nunca trunca fração de embalagem: 372 kg em sacos de 30 kg resulta em {@code 12 sacos e 12 kg}.
 */
public record FormattedStock(long wholeUnits, long remainderGrams, PackagingUnit unit) {

    private static final long GRAMS_PER_KILOGRAM = 1_000L;

    /** Valida invariantes da divisão euclidiana. */
    public FormattedStock {
        Preconditions.requireNonNegative(wholeUnits, "wholeUnits");
        Preconditions.requireNonNegative(remainderGrams, "remainderGrams");
        Preconditions.requireNonNull(unit, "unit");
        if (remainderGrams >= unit.unitGrams()) {
            throw new IllegalArgumentException("remainderGrams must be smaller than unitGrams");
        }
    }

    /**
     * Decompõe uma massa na unidade comercial informada sem perda de precisão.
     *
     * @param mass massa total em gramas
     * @param unit unidade comercial de compra
     * @return estoque decomposto em unidades inteiras e resto em gramas
     */
    public static FormattedStock from(Mass mass, PackagingUnit unit) {
        Mass validMass = Preconditions.requireNonNull(mass, "mass");
        PackagingUnit validUnit = Preconditions.requireNonNull(unit, "unit");
        long whole = validMass.grams() / validUnit.unitGrams();
        long remainder = validMass.grams() % validUnit.unitGrams();
        return new FormattedStock(whole, remainder, validUnit);
    }

    /**
     * Retorna os quilogramas inteiros contidos no restante.
     *
     * @return parte inteira em kg do restante
     */
    public long remainderWholeKilograms() {
        return remainderGrams / GRAMS_PER_KILOGRAM;
    }

    /**
     * Retorna os gramas residuais abaixo de 1 kg contidos no restante.
     *
     * @return gramas entre {@code 0} e {@code 999}
     */
    public long remainderSubKilogramGrams() {
        return remainderGrams % GRAMS_PER_KILOGRAM;
    }

    /**
     * Formata o estoque em português de forma consistente entre tela, relatório e aviso (ADR-008).
     *
     * @return texto legível com unidades inteiras e restante exato
     */
    public String formatPtBr() {
        String wholePart = wholeUnits + " " + unit.type().labelFor(wholeUnits);
        if (remainderGrams == 0L) {
            return wholePart;
        }
        String remainderPart = formatGramsAsKg(remainderGrams);
        if (wholeUnits == 0L) {
            return remainderPart;
        }
        return wholePart + " e " + remainderPart;
    }

    /**
     * Formata uma massa em gramas como quilogramas/gramas legíveis em português (sem ponto flutuante).
     *
     * @param grams quantidade em gramas ({@code >= 0})
     * @return texto formatado (ex.: {@code "12 kg"}, {@code "12,5 kg"}, {@code "500 g"})
     */
    public static String formatGramsAsKg(long grams) {
        Preconditions.requireNonNegative(grams, "grams");
        if (grams < GRAMS_PER_KILOGRAM) {
            return grams + " g";
        }
        long wholeKg = grams / GRAMS_PER_KILOGRAM;
        long subGrams = grams % GRAMS_PER_KILOGRAM;
        if (subGrams == 0L) {
            return wholeKg + " kg";
        }
        String padded = String.format("%03d", subGrams);
        int end = padded.length();
        while (padded.charAt(end - 1) == '0') {
            end--;
        }
        return wholeKg + "," + padded.substring(0, end) + " kg";
    }
}
