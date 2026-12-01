package com.tratocerto.domain;

/** Regra de cálculo de consumo diário por cabeça para uma faixa de peso e estação. */
public sealed interface IntakeFormula permits IntakeFormula.ProportionalToWeight, IntakeFormula.FixedPerHead {

    /**
     * Calcula a faixa de consumo diário por cabeça para o peso vivo informado.
     *
     * @param animalWeight peso vivo médio do animal
     * @return faixa mínima e máxima diária por cabeça
     */
    DailyIntakeRange dailyIntakeFor(Mass animalWeight);

    /**
     * Indica se a fórmula produz uma faixa estrita ({@code min < max}), obrigatória para consumo livre.
     *
     * @return {@code true} se o limite mínimo for estritamente menor que o máximo
     */
    boolean isStrictRange();

    /**
     * Consumo proporcional ao peso vivo ({@code % PV/dia} ou {@code g/kg PV/dia}).
     *
     * @param minRate taxa mínima (igual à máxima em consumo controlado)
     * @param maxRate taxa máxima
     */
    record ProportionalToWeight(LiveWeightRate minRate, LiveWeightRate maxRate) implements IntakeFormula {

        /** Valida que as taxas são não nulas e {@code minRate <= maxRate}. */
        public ProportionalToWeight {
            Preconditions.requireNonNull(minRate, "minRate");
            Preconditions.requireNonNull(maxRate, "maxRate");
            if (minRate.compareTo(maxRate) > 0) {
                throw new IllegalArgumentException("minRate must not exceed maxRate");
            }
        }

        /**
         * Cria regra proporcional pontual ({@code minRate == maxRate}).
         *
         * @param exactRate taxa exata
         * @return instância pontual
         */
        public static ProportionalToWeight fixed(LiveWeightRate exactRate) {
            LiveWeightRate valid = Preconditions.requireNonNull(exactRate, "exactRate");
            return new ProportionalToWeight(valid, valid);
        }

        @Override
        public DailyIntakeRange dailyIntakeFor(Mass animalWeight) {
            return new DailyIntakeRange(minRate.dailyIntakeFor(animalWeight), maxRate.dailyIntakeFor(animalWeight));
        }

        @Override
        public boolean isStrictRange() {
            return minRate.compareTo(maxRate) < 0;
        }
    }

    /**
     * Consumo por dose fixa em gramas por cabeça ao dia (ou faixa em gramas/cab/dia para ad libitum).
     *
     * @param minMass massa mínima diária por cabeça
     * @param maxMass massa máxima diária por cabeça
     */
    record FixedPerHead(Mass minMass, Mass maxMass) implements IntakeFormula {

        /** Valida que mínimo e máximo são não nulos e {@code minMass <= maxMass}. */
        public FixedPerHead {
            Preconditions.requireNonNull(minMass, "minMass");
            Preconditions.requireNonNull(maxMass, "maxMass");
            if (minMass.isGreaterThan(maxMass)) {
                throw new IllegalArgumentException("minMass must not exceed maxMass");
            }
        }

        /**
         * Cria regra fixa pontual ({@code minMass == maxMass}).
         *
         * @param exactMass consumo fixo diário por cabeça
         * @return instância pontual
         */
        public static FixedPerHead fixed(Mass exactMass) {
            Mass valid = Preconditions.requireNonNull(exactMass, "exactMass");
            return new FixedPerHead(valid, valid);
        }

        @Override
        public DailyIntakeRange dailyIntakeFor(Mass animalWeight) {
            Preconditions.requireNonNull(animalWeight, "animalWeight");
            return new DailyIntakeRange(minMass, maxMass);
        }

        @Override
        public boolean isStrictRange() {
            return minMass.isLessThan(maxMass);
        }
    }
}
