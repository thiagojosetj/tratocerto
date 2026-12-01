package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Perfil versionado e imutável de consumo em função do peso vivo (ADR-006 e ADR-009).
 *
 * <p>Permite ao vendedor aceitar padrões de referência, personalizar parâmetros na loja, sobrescrever por cliente e
 * incorporar recalibrações medidas por conferência física, sempre preservando data de vigência, autoria, origem e
 * versão aplicadas.
 */
public record ConsumptionMetricProfile(
        String profileId,
        int version,
        LocalDate effectiveDate,
        EventAuthor author,
        MetricSource source,
        String ruleDescription,
        boolean adLibitum,
        MatterBasis matterBasis,
        Mass defaultDailyWeightGain,
        List<WeightBracketRule> brackets) {

    /** Valida metadados, consistência de consumo livre e faixas contíguas sem lacunas nem sobreposição. */
    public ConsumptionMetricProfile {
        Preconditions.requireNonBlank(profileId, "profileId");
        Preconditions.requirePositive(version, "version");
        Preconditions.requireNonNull(effectiveDate, "effectiveDate");
        Preconditions.requireNonNull(author, "author");
        Preconditions.requireNonNull(source, "source");
        Preconditions.requireNonBlank(ruleDescription, "ruleDescription");
        Preconditions.requireNonNull(matterBasis, "matterBasis");
        Preconditions.requireNonNull(defaultDailyWeightGain, "defaultDailyWeightGain");
        List<WeightBracketRule> rawBrackets = Preconditions.requireNonNull(brackets, "brackets");
        if (rawBrackets.isEmpty()) {
            throw new IllegalArgumentException("brackets must not be empty");
        }
        brackets = List.copyOf(rawBrackets);
        validateBrackets(brackets, adLibitum);
    }

    private static void validateBrackets(List<WeightBracketRule> brackets, boolean adLibitum) {
        WeightBracketRule previous = null;
        for (WeightBracketRule bracket : brackets) {
            if (adLibitum
                    && (!bracket.watersFormula().isStrictRange()
                            || !bracket.dryFormula().isStrictRange())) {
                throw new IllegalArgumentException(
                        "ad libitum metric profile requires strict min < max range in all seasons");
            }
            if (!adLibitum
                    && (bracket.watersFormula().isStrictRange()
                            || bracket.dryFormula().isStrictRange())) {
                throw new IllegalArgumentException(
                        "controlled metric profile requires exact min == max intake in all seasons");
            }
            if (previous != null) {
                if (previous.maxWeightExclusive().isEmpty()) {
                    throw new IllegalArgumentException("open-ended weight bracket must be the last bracket");
                }
                if (!bracket.minWeightInclusive()
                        .equals(previous.maxWeightExclusive().get())) {
                    throw new IllegalArgumentException("weight brackets must be contiguous without gaps or overlaps");
                }
            }
            previous = bracket;
        }
    }

    /**
     * Calcula a faixa de consumo diário por cabeça para o peso vivo e estação informados.
     *
     * @param animalWeight peso vivo médio na data simulada
     * @param season estação vigente na data simulada
     * @return faixa mínima e máxima por cabeça no dia
     */
    public DailyIntakeRange dailyIntakeFor(Mass animalWeight, Season season) {
        Mass validWeight = Preconditions.requireNonNull(animalWeight, "animalWeight");
        Season validSeason = Preconditions.requireNonNull(season, "season");
        for (WeightBracketRule bracket : brackets) {
            if (bracket.matches(validWeight)) {
                return bracket.intakeFor(validWeight, validSeason);
            }
        }
        throw new IllegalStateException("no consumption bracket covers animal weight " + validWeight.grams() + " g");
    }

    /**
     * Cria nova versão imutável personalizada pelo vendedor para a loja.
     *
     * @param newEffectiveDate data de vigência da regra editada
     * @param newAuthor autor da edição
     * @param newDescription descrição da regra editada pelo vendedor
     * @param newDefaultGmd novo GMD padrão em gramas/dia
     * @param newBrackets novas faixas de peso e consumo
     * @return nova versão com {@code MetricSource.SELLER_METRIC}
     */
    public ConsumptionMetricProfile customizeBySeller(
            LocalDate newEffectiveDate,
            EventAuthor newAuthor,
            String newDescription,
            Mass newDefaultGmd,
            List<WeightBracketRule> newBrackets) {
        return newVersion(
                newEffectiveDate,
                newAuthor,
                MetricSource.SELLER_METRIC,
                newDescription,
                adLibitum,
                newDefaultGmd,
                newBrackets);
    }

    /**
     * Cria nova versão imutável sobrescrita para um cliente ou lote específico.
     *
     * @param newEffectiveDate data de vigência da sobrescrita
     * @param newAuthor autor da sobrescrita
     * @param newDescription descrição da regra sobrescrita
     * @param newDefaultGmd novo GMD padrão em gramas/dia
     * @param newBrackets novas faixas de peso e consumo
     * @return nova versão com {@code MetricSource.CLIENT_OVERRIDE}
     */
    public ConsumptionMetricProfile overrideForClient(
            LocalDate newEffectiveDate,
            EventAuthor newAuthor,
            String newDescription,
            Mass newDefaultGmd,
            List<WeightBracketRule> newBrackets) {
        return newVersion(
                newEffectiveDate,
                newAuthor,
                MetricSource.CLIENT_OVERRIDE,
                newDescription,
                adLibitum,
                newDefaultGmd,
                newBrackets);
    }

    /**
     * Cria nova versão recalibrada por conferência física para consumo controlado proporcional ao peso vivo.
     *
     * @param checkDate data da conferência física
     * @param checkAuthor autor da conferência
     * @param newDescription descrição do valor medido
     * @param measuredRate taxa proporcional medida ao peso vivo
     * @return nova versão com {@code MetricSource.MEASURED_CHECK}
     */
    public ConsumptionMetricProfile withMeasuredWeightRate(
            LocalDate checkDate, EventAuthor checkAuthor, String newDescription, LiveWeightRate measuredRate) {
        IntakeFormula formula = IntakeFormula.ProportionalToWeight.fixed(measuredRate);
        WeightBracketRule universalBracket = WeightBracketRule.openEnded(Mass.ZERO, formula, formula);
        return newVersion(
                checkDate,
                checkAuthor,
                MetricSource.MEASURED_CHECK,
                newDescription,
                false,
                defaultDailyWeightGain,
                List.of(universalBracket));
    }

    /**
     * Cria nova versão recalibrada por conferência física para consumo controlado por dose fixa.
     *
     * @param checkDate data da conferência física
     * @param checkAuthor autor da conferência
     * @param newDescription descrição do valor medido
     * @param measuredPerHead massa diária medida por cabeça
     * @return nova versão com {@code MetricSource.MEASURED_CHECK}
     */
    public ConsumptionMetricProfile withMeasuredFixedPerHead(
            LocalDate checkDate, EventAuthor checkAuthor, String newDescription, Mass measuredPerHead) {
        IntakeFormula formula = IntakeFormula.FixedPerHead.fixed(measuredPerHead);
        WeightBracketRule universalBracket = WeightBracketRule.openEnded(Mass.ZERO, formula, formula);
        return newVersion(
                checkDate,
                checkAuthor,
                MetricSource.MEASURED_CHECK,
                newDescription,
                false,
                defaultDailyWeightGain,
                List.of(universalBracket));
    }

    /**
     * Recalibra um perfil {@code ad libitum} mantendo a natureza em faixa ({@code min < max}), todas as faixas de
     * peso e a diferenciação sazonal águas × seca (§2.7 e §7 do AGENTS.md).
     *
     * @param checkDate data da conferência física
     * @param checkAuthor autor da conferência
     * @param newDescription explicação da recalibração
     * @param actualConsumedGrams consumo real observado no intervalo ({@code > 0})
     * @param projectedConsumedGrams consumo projetado pela métrica anterior no intervalo ({@code >= 0})
     * @return nova versão {@code ad libitum} escalada proporcionalmente com {@link MetricSource#MEASURED_CHECK}
     */
    public ConsumptionMetricProfile withMeasuredAdLibitumRatio(
            LocalDate checkDate,
            EventAuthor checkAuthor,
            String newDescription,
            long actualConsumedGrams,
            long projectedConsumedGrams) {
        Preconditions.requirePositive(actualConsumedGrams, "actualConsumedGrams");
        Preconditions.requireNonNegative(projectedConsumedGrams, "projectedConsumedGrams");
        if (!adLibitum) {
            throw new IllegalStateException("withMeasuredAdLibitumRatio requires an adLibitum profile");
        }
        if (projectedConsumedGrams == 0L) {
            return newVersion(
                    checkDate,
                    checkAuthor,
                    MetricSource.MEASURED_CHECK,
                    newDescription,
                    true,
                    defaultDailyWeightGain,
                    brackets);
        }

        List<WeightBracketRule> scaledBrackets = new ArrayList<>(brackets.size());
        for (WeightBracketRule bracket : brackets) {
            scaledBrackets.add(new WeightBracketRule(
                    bracket.minWeightInclusive(),
                    bracket.maxWeightExclusive(),
                    scaleRangeFormula(bracket.watersFormula(), actualConsumedGrams, projectedConsumedGrams),
                    scaleRangeFormula(bracket.dryFormula(), actualConsumedGrams, projectedConsumedGrams)));
        }
        return newVersion(
                checkDate,
                checkAuthor,
                MetricSource.MEASURED_CHECK,
                newDescription,
                true,
                defaultDailyWeightGain,
                scaledBrackets);
    }

    private static IntakeFormula scaleRangeFormula(IntakeFormula formula, long actualGrams, long projectedGrams) {
        return switch (formula) {
            case IntakeFormula.ProportionalToWeight prop -> {
                long minScaled = scalePositiveValue(prop.minRate().mgPerKgPerDay(), actualGrams, projectedGrams);
                long maxScaled = scalePositiveValue(prop.maxRate().mgPerKgPerDay(), actualGrams, projectedGrams);
                if (maxScaled <= minScaled) {
                    maxScaled = Math.addExact(minScaled, 1L);
                }
                yield new IntakeFormula.ProportionalToWeight(
                        LiveWeightRate.ofMgPerKg(minScaled), LiveWeightRate.ofMgPerKg(maxScaled));
            }
            case IntakeFormula.FixedPerHead fixed -> {
                long minScaled = scalePositiveValue(fixed.minMass().grams(), actualGrams, projectedGrams);
                long maxScaled = scalePositiveValue(fixed.maxMass().grams(), actualGrams, projectedGrams);
                if (maxScaled <= minScaled) {
                    maxScaled = Math.addExact(minScaled, 1L);
                }
                yield new IntakeFormula.FixedPerHead(Mass.ofGrams(minScaled), Mass.ofGrams(maxScaled));
            }
        };
    }

    private static long scalePositiveValue(long original, long actualGrams, long projectedGrams) {
        long numerator = Math.addExact(Math.multiplyExact(original, actualGrams), projectedGrams / 2L);
        return Math.max(1L, numerator / projectedGrams);
    }

    private ConsumptionMetricProfile newVersion(
            LocalDate newEffectiveDate,
            EventAuthor newAuthor,
            MetricSource newSource,
            String newDescription,
            boolean newAdLibitum,
            Mass newDefaultGmd,
            List<WeightBracketRule> newBrackets) {
        return new ConsumptionMetricProfile(
                profileId,
                Math.incrementExact(version),
                newEffectiveDate,
                newAuthor,
                newSource,
                newDescription,
                newAdLibitum,
                matterBasis,
                newDefaultGmd,
                newBrackets);
    }
}
