package com.tratocerto.domain;

import java.util.Optional;

/**
 * Faixa de peso vivo {@code [minWeightInclusive, maxWeightExclusive)} (ou aberta no topo quando
 * {@code maxWeightExclusive} estiver vazio) com fórmulas configuráveis para águas e seca.
 */
public record WeightBracketRule(
        Mass minWeightInclusive,
        Optional<Mass> maxWeightExclusive,
        IntakeFormula watersFormula,
        IntakeFormula dryFormula) {

    /**
     * Construtor para faixa fechada no limite superior {@code [minWeightInclusive, maxWeightExclusive)}.
     *
     * @param minWeightInclusive peso mínimo inclusivo
     * @param maxWeightExclusive peso máximo exclusivo
     * @param watersFormula fórmula para época das águas
     * @param dryFormula fórmula para época da seca
     */
    public WeightBracketRule(
            Mass minWeightInclusive, Mass maxWeightExclusive, IntakeFormula watersFormula, IntakeFormula dryFormula) {
        this(
                minWeightInclusive,
                Optional.of(Preconditions.requireNonNull(maxWeightExclusive, "maxWeightExclusive")),
                watersFormula,
                dryFormula);
    }

    /** Valida limites estritamente crescentes e fórmulas não nulas. */
    public WeightBracketRule {
        Preconditions.requireNonNull(minWeightInclusive, "minWeightInclusive");
        Preconditions.requireNonNull(maxWeightExclusive, "maxWeightExclusive");
        Preconditions.requireNonNull(watersFormula, "watersFormula");
        Preconditions.requireNonNull(dryFormula, "dryFormula");
        if (maxWeightExclusive.isPresent() && !minWeightInclusive.isLessThan(maxWeightExclusive.get())) {
            throw new IllegalArgumentException("minWeightInclusive must be strictly less than maxWeightExclusive");
        }
    }

    /**
     * Cria faixa aberta no topo ({@code weight >= minWeightInclusive}) para evitar falha quando animais crescem acima
     * do último teto.
     *
     * @param minWeightInclusive peso mínimo inclusivo
     * @param watersFormula fórmula para águas
     * @param dryFormula fórmula para seca
     * @return faixa aberta superior
     */
    public static WeightBracketRule openEnded(
            Mass minWeightInclusive, IntakeFormula watersFormula, IntakeFormula dryFormula) {
        return new WeightBracketRule(minWeightInclusive, Optional.empty(), watersFormula, dryFormula);
    }

    /**
     * Verifica se o peso informado pertence ao intervalo da faixa.
     *
     * @param weight peso vivo do animal
     * @return {@code true} se o peso estiver dentro da faixa
     */
    public boolean matches(Mass weight) {
        Mass validWeight = Preconditions.requireNonNull(weight, "weight");
        if (validWeight.isLessThan(minWeightInclusive)) {
            return false;
        }
        return maxWeightExclusive.map(validWeight::isLessThan).orElse(true);
    }

    /**
     * Calcula a faixa de consumo diário por cabeça na estação especificada.
     *
     * @param weight peso vivo do animal
     * @param season estação vigente ({@link Season#WATERS} ou {@link Season#DRY})
     * @return consumo diário mínimo e máximo por cabeça
     */
    public DailyIntakeRange intakeFor(Mass weight, Season season) {
        Season validSeason = Preconditions.requireNonNull(season, "season");
        IntakeFormula formula = validSeason == Season.WATERS ? watersFormula : dryFormula;
        return formula.dailyIntakeFor(weight);
    }
}
