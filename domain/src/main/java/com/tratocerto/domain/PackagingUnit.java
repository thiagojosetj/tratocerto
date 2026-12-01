package com.tratocerto.domain;

/** Unidade comercial de embalagem na borda de entrada e exibição (ex.: saco de 30 kg, big bag de 500 kg). */
public record PackagingUnit(String label, PackagingType type, long unitGrams) {

    private static final long GRAMS_PER_TONNE = 1_000_000L;

    /** Valida rótulo, tipo e massa positiva em gramas. */
    public PackagingUnit {
        Preconditions.requireNonBlank(label, "label");
        Preconditions.requireNonNull(type, "type");
        Preconditions.requirePositive(unitGrams, "unitGrams");
    }

    /**
     * Cria unidade de saco com peso inteiro em quilogramas (ex.: 30 kg, 40 kg).
     *
     * @param kilograms peso líquido de cada saco em kg ({@code > 0})
     * @return {@link PackagingUnit} correspondente
     */
    public static PackagingUnit sack(int kilograms) {
        Preconditions.requirePositive(kilograms, "kilograms");
        return new PackagingUnit("saco " + kilograms + " kg", PackagingType.SACK, kilograms * 1_000L);
    }

    /**
     * Cria unidade de big bag com peso inteiro em quilogramas (ex.: 500 kg, 1000 kg).
     *
     * @param kilograms peso líquido de cada big bag em kg ({@code > 0})
     * @return {@link PackagingUnit} correspondente
     */
    public static PackagingUnit bigBag(int kilograms) {
        Preconditions.requirePositive(kilograms, "kilograms");
        return new PackagingUnit("big bag " + kilograms + " kg", PackagingType.BIG_BAG, kilograms * 1_000L);
    }

    /**
     * Cria unidade granel de 1 tonelada (1.000.000 g).
     *
     * @return {@link PackagingUnit} para granel
     */
    public static PackagingUnit bulkTonne() {
        return new PackagingUnit("granel (tonelada)", PackagingType.BULK_TONNE, GRAMS_PER_TONNE);
    }

    /**
     * Converte uma quantidade inteira de embalagens para {@link Mass} em gramas.
     *
     * @param count número de embalagens ({@code >= 0})
     * @return massa total equivalente
     */
    public Mass massForUnits(long count) {
        Preconditions.requireNonNegative(count, "count");
        return Mass.ofGrams(Math.multiplyExact(unitGrams, count));
    }
}
