package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.List;

/**
 * Fábricas explícitas de valores padrão de referência editáveis pelo vendedor (ADR-006).
 *
 * <p>O motor de projeção nunca injeta estes padrões silenciosamente: eles devem ser explicitamente aceitos ou
 * personalizados pelo vendedor antes de entrar em cálculo.
 */
public final class ReferenceConsumptionDefaults {

    private ReferenceConsumptionDefaults() {}

    /**
     * Padrão editável para ração de recria/engorda proporcional ao peso vivo (1,00% PV/dia, GMD 800 g/dia).
     *
     * @param profileId identificador lógico do perfil
     * @param effectiveDate data em que o vendedor aceitou o padrão
     * @param author autor da aceitação
     * @return perfil padrão marcado como {@link MetricSource#REFERENCE_DEFAULT_ACCEPTED}
     */
    public static ConsumptionMetricProfile growthFeedPercentLiveWeight(
            String profileId, LocalDate effectiveDate, EventAuthor author) {
        IntakeFormula onePercent = IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(100L));
        WeightBracketRule bracket = WeightBracketRule.openEnded(Mass.ZERO, onePercent, onePercent);
        return new ConsumptionMetricProfile(
                profileId,
                1,
                effectiveDate,
                author,
                MetricSource.REFERENCE_DEFAULT_ACCEPTED,
                "Padrão de referência: ração a 1,00% do peso vivo/dia (GMD padrão 0,8 kg/dia)",
                false,
                MatterBasis.AS_FED,
                Mass.ofGrams(800L),
                List.of(bracket));
    }

    /**
     * Padrão editável para sal mineral ad libitum com faixa diferenciada entre águas e seca.
     *
     * @param profileId identificador lógico do perfil
     * @param effectiveDate data em que o vendedor aceitou o padrão
     * @param author autor da aceitação
     * @return perfil ad libitum em faixa mínima–máxima
     */
    public static ConsumptionMetricProfile mineralSaltAdLibitum(
            String profileId, LocalDate effectiveDate, EventAuthor author) {
        IntakeFormula waters =
                new IntakeFormula.ProportionalToWeight(LiveWeightRate.ofMgPerKg(150L), LiveWeightRate.ofMgPerKg(250L));
        IntakeFormula dry =
                new IntakeFormula.ProportionalToWeight(LiveWeightRate.ofMgPerKg(250L), LiveWeightRate.ofMgPerKg(450L));
        WeightBracketRule bracket = WeightBracketRule.openEnded(Mass.ZERO, waters, dry);
        return new ConsumptionMetricProfile(
                profileId,
                1,
                effectiveDate,
                author,
                MetricSource.REFERENCE_DEFAULT_ACCEPTED,
                "Padrão de referência: sal mineral ad libitum (0,015–0,025% PV águas; 0,025–0,045% PV seca)",
                true,
                MatterBasis.AS_FED,
                Mass.ofGrams(400L),
                List.of(bracket));
    }

    /**
     * Padrão editável para suplemento proteico ad libitum com faixa e dobra típica na seca.
     *
     * @param profileId identificador lógico do perfil
     * @param effectiveDate data em que o vendedor aceitou o padrão
     * @param author autor da aceitação
     * @return perfil ad libitum proteico em faixa mínima–máxima
     */
    public static ConsumptionMetricProfile proteinSupplementAdLibitum(
            String profileId, LocalDate effectiveDate, EventAuthor author) {
        IntakeFormula waters = new IntakeFormula.ProportionalToWeight(
                LiveWeightRate.ofPercentBasisPoints(10L), LiveWeightRate.ofPercentBasisPoints(15L));
        IntakeFormula dry = new IntakeFormula.ProportionalToWeight(
                LiveWeightRate.ofPercentBasisPoints(20L), LiveWeightRate.ofPercentBasisPoints(30L));
        WeightBracketRule bracket = WeightBracketRule.openEnded(Mass.ZERO, waters, dry);
        return new ConsumptionMetricProfile(
                profileId,
                1,
                effectiveDate,
                author,
                MetricSource.REFERENCE_DEFAULT_ACCEPTED,
                "Padrão de referência: proteinado ad libitum (0,10–0,15% PV águas; 0,20–0,30% PV seca)",
                true,
                MatterBasis.AS_FED,
                Mass.ofGrams(500L),
                List.of(bracket));
    }

    /**
     * Padrão editável para núcleo ou aditivo de dose fixa por cabeça ao dia.
     *
     * @param profileId identificador lógico do perfil
     * @param effectiveDate data em que o vendedor aceitou o padrão
     * @param author autor da aceitação
     * @param gramsPerHeadPerDay dose fixa em gramas/cab/dia
     * @return perfil controlado de dose fixa
     */
    public static ConsumptionMetricProfile fixedCorePerHead(
            String profileId, LocalDate effectiveDate, EventAuthor author, long gramsPerHeadPerDay) {
        Preconditions.requirePositive(gramsPerHeadPerDay, "gramsPerHeadPerDay");
        IntakeFormula fixedDose = IntakeFormula.FixedPerHead.fixed(Mass.ofGrams(gramsPerHeadPerDay));
        WeightBracketRule bracket = WeightBracketRule.openEnded(Mass.ZERO, fixedDose, fixedDose);
        return new ConsumptionMetricProfile(
                profileId,
                1,
                effectiveDate,
                author,
                MetricSource.REFERENCE_DEFAULT_ACCEPTED,
                "Padrão de referência: núcleo dose fixa (" + gramsPerHeadPerDay + " g/cab/dia)",
                false,
                MatterBasis.AS_FED,
                Mass.ZERO,
                List.of(bracket));
    }

    /**
     * Padrão editável para silagem/volumoso na matéria natural proporcional ao peso vivo (ex.: 5,00% PV/dia MN).
     *
     * @param profileId identificador lógico do perfil
     * @param effectiveDate data em que o vendedor aceitou o padrão
     * @param author autor da aceitação
     * @return perfil de volumoso na matéria natural
     */
    public static ConsumptionMetricProfile silageAsFedPercentLiveWeight(
            String profileId, LocalDate effectiveDate, EventAuthor author) {
        IntakeFormula fivePercent = IntakeFormula.ProportionalToWeight.fixed(LiveWeightRate.ofPercentBasisPoints(500L));
        WeightBracketRule bracket = WeightBracketRule.openEnded(Mass.ZERO, fivePercent, fivePercent);
        return new ConsumptionMetricProfile(
                profileId,
                1,
                effectiveDate,
                author,
                MetricSource.REFERENCE_DEFAULT_ACCEPTED,
                "Padrão de referência: silagem 5,00% PV/dia em matéria natural (GMD padrão 0,9 kg/dia)",
                false,
                MatterBasis.AS_FED,
                Mass.ofGrams(900L),
                List.of(bracket));
    }
}
