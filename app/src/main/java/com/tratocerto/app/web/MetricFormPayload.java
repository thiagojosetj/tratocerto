package com.tratocerto.app.web;

import com.tratocerto.app.persistence.FormulaType;
import com.tratocerto.app.service.DecimalInputParser;
import com.tratocerto.app.service.SellerMetricFormCommand;
import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.IntakeFormula;
import com.tratocerto.domain.MatterBasis;
import com.tratocerto.domain.WeightBracketRule;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;

/** Objeto de binding Spring MVC para formulários SSR de configuração e sobrescrita de métricas. */
public class MetricFormPayload {

    private static final int DEFAULT_SLOT_COUNT = 3;
    private static final int MAX_BRACKETS = 12;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate effectiveDate;

    private String ruleDescription;
    private boolean adLibitum;
    private MatterBasis matterBasis = MatterBasis.AS_FED;
    private String defaultGmdKgRaw = "0,8";
    private int bracketCount = 1;
    private List<BracketPayload> brackets = defaultBrackets(DEFAULT_SLOT_COUNT);

    public MetricFormPayload() {}

    /** Cria payload pré-preenchido sem truncar faixas existentes e sem fixar máximo espúrio no modo controlado. */
    public static MetricFormPayload fromProfile(ConsumptionMetricProfile profile, LocalDate defaultDate) {
        MetricFormPayload payload = new MetricFormPayload();
        payload.setEffectiveDate(defaultDate);
        if (profile == null) {
            return payload;
        }
        payload.setRuleDescription(profile.ruleDescription());
        payload.setAdLibitum(profile.adLibitum());
        payload.setMatterBasis(profile.matterBasis());
        payload.setDefaultGmdKgRaw(DecimalInputParser.formatGramsAsKgPtBr(
                profile.defaultDailyWeightGain().grams()));
        List<WeightBracketRule> rules = profile.brackets();
        int count = Math.min(MAX_BRACKETS, rules.size());
        int slotCount = Math.max(DEFAULT_SLOT_COUNT, count);
        payload.setBracketCount(Math.max(1, count));
        List<BracketPayload> rows = defaultBrackets(slotCount);
        for (int i = 0; i < count; i++) {
            rows.set(i, BracketPayload.fromRule(rules.get(i), profile.adLibitum()));
        }
        payload.setBrackets(rows);
        return payload;
    }

    /** Converte o payload web no comando imutável de serviço preservando {@code bracketCount} para validação. */
    public SellerMetricFormCommand toCommand() {
        int safeCopyCount = Math.max(0, Math.min(MAX_BRACKETS, bracketCount));
        List<SellerMetricFormCommand.MetricBracketInput> inputs = new ArrayList<>(safeCopyCount);
        for (int i = 0; i < safeCopyCount; i++) {
            BracketPayload row = i < brackets.size() ? brackets.get(i) : new BracketPayload();
            inputs.add(new SellerMetricFormCommand.MetricBracketInput(
                    row.getMinWeightKgRaw(),
                    row.getMaxWeightKgRaw(),
                    row.getWatersFormulaType(),
                    row.getWatersMinRaw(),
                    row.getWatersMaxRaw(),
                    row.getDryFormulaType(),
                    row.getDryMinRaw(),
                    row.getDryMaxRaw()));
        }
        return new SellerMetricFormCommand(
                effectiveDate, ruleDescription, adLibitum, matterBasis, defaultGmdKgRaw, bracketCount, inputs);
    }

    private static List<BracketPayload> defaultBrackets(int slotCount) {
        List<BracketPayload> rows = new ArrayList<>(slotCount);
        BracketPayload first = new BracketPayload();
        first.setMinWeightKgRaw("0");
        rows.add(first);
        for (int i = 1; i < slotCount; i++) {
            rows.add(new BracketPayload());
        }
        return rows;
    }

    public LocalDate getEffectiveDate() {
        return effectiveDate;
    }

    public void setEffectiveDate(LocalDate effectiveDate) {
        this.effectiveDate = effectiveDate;
    }

    public String getRuleDescription() {
        return ruleDescription;
    }

    public void setRuleDescription(String ruleDescription) {
        this.ruleDescription = ruleDescription;
    }

    public boolean isAdLibitum() {
        return adLibitum;
    }

    public void setAdLibitum(boolean adLibitum) {
        this.adLibitum = adLibitum;
    }

    public MatterBasis getMatterBasis() {
        return matterBasis;
    }

    public void setMatterBasis(MatterBasis matterBasis) {
        this.matterBasis = matterBasis;
    }

    public String getDefaultGmdKgRaw() {
        return defaultGmdKgRaw;
    }

    public void setDefaultGmdKgRaw(String defaultGmdKgRaw) {
        this.defaultGmdKgRaw = defaultGmdKgRaw;
    }

    public int getBracketCount() {
        return bracketCount;
    }

    public void setBracketCount(int bracketCount) {
        this.bracketCount = bracketCount;
    }

    public List<BracketPayload> getBrackets() {
        return brackets;
    }

    public void setBrackets(List<BracketPayload> brackets) {
        this.brackets = brackets == null ? defaultBrackets(DEFAULT_SLOT_COUNT) : brackets;
    }

    /** Subestrutura mutável de binding de uma faixa de peso no formulário Thymeleaf. */
    public static class BracketPayload {

        private String minWeightKgRaw = "";
        private String maxWeightKgRaw = "";
        private FormulaType watersFormulaType = FormulaType.PROPORTIONAL_TO_WEIGHT;
        private String watersMinRaw = "";
        private String watersMaxRaw = "";
        private FormulaType dryFormulaType = FormulaType.PROPORTIONAL_TO_WEIGHT;
        private String dryMinRaw = "";
        private String dryMaxRaw = "";

        public static BracketPayload fromRule(WeightBracketRule rule, boolean adLibitum) {
            BracketPayload row = new BracketPayload();
            row.setMinWeightKgRaw(DecimalInputParser.formatGramsAsKgPtBr(
                    rule.minWeightInclusive().grams()));
            row.setMaxWeightKgRaw(rule.maxWeightExclusive()
                    .map(max -> DecimalInputParser.formatGramsAsKgPtBr(max.grams()))
                    .orElse(""));
            fillFormula(rule.watersFormula(), true, adLibitum, row);
            fillFormula(rule.dryFormula(), false, adLibitum, row);
            return row;
        }

        private static void fillFormula(IntakeFormula formula, boolean waters, boolean adLibitum, BracketPayload row) {
            switch (formula) {
                case IntakeFormula.ProportionalToWeight prop -> {
                    String min = DecimalInputParser.formatFormulaRateInput(prop.minRate());
                    String max = adLibitum ? DecimalInputParser.formatFormulaRateInput(prop.maxRate()) : "";
                    if (waters) {
                        row.setWatersFormulaType(FormulaType.PROPORTIONAL_TO_WEIGHT);
                        row.setWatersMinRaw(min);
                        row.setWatersMaxRaw(max);
                    } else {
                        row.setDryFormulaType(FormulaType.PROPORTIONAL_TO_WEIGHT);
                        row.setDryMinRaw(min);
                        row.setDryMaxRaw(max);
                    }
                }
                case IntakeFormula.FixedPerHead fixed -> {
                    String min = Long.toString(fixed.minMass().grams());
                    String max = adLibitum ? Long.toString(fixed.maxMass().grams()) : "";
                    if (waters) {
                        row.setWatersFormulaType(FormulaType.FIXED_PER_HEAD);
                        row.setWatersMinRaw(min);
                        row.setWatersMaxRaw(max);
                    } else {
                        row.setDryFormulaType(FormulaType.FIXED_PER_HEAD);
                        row.setDryMinRaw(min);
                        row.setDryMaxRaw(max);
                    }
                }
            }
        }

        public String getMinWeightKgRaw() {
            return minWeightKgRaw;
        }

        public void setMinWeightKgRaw(String minWeightKgRaw) {
            this.minWeightKgRaw = minWeightKgRaw;
        }

        public String getMaxWeightKgRaw() {
            return maxWeightKgRaw;
        }

        public void setMaxWeightKgRaw(String maxWeightKgRaw) {
            this.maxWeightKgRaw = maxWeightKgRaw;
        }

        public FormulaType getWatersFormulaType() {
            return watersFormulaType;
        }

        public void setWatersFormulaType(FormulaType watersFormulaType) {
            this.watersFormulaType = watersFormulaType;
        }

        public String getWatersMinRaw() {
            return watersMinRaw;
        }

        public void setWatersMinRaw(String watersMinRaw) {
            this.watersMinRaw = watersMinRaw;
        }

        public String getWatersMaxRaw() {
            return watersMaxRaw;
        }

        public void setWatersMaxRaw(String watersMaxRaw) {
            this.watersMaxRaw = watersMaxRaw;
        }

        public FormulaType getDryFormulaType() {
            return dryFormulaType;
        }

        public void setDryFormulaType(FormulaType dryFormulaType) {
            this.dryFormulaType = dryFormulaType;
        }

        public String getDryMinRaw() {
            return dryMinRaw;
        }

        public void setDryMinRaw(String dryMinRaw) {
            this.dryMinRaw = dryMinRaw;
        }

        public String getDryMaxRaw() {
            return dryMaxRaw;
        }

        public void setDryMaxRaw(String dryMaxRaw) {
            this.dryMaxRaw = dryMaxRaw;
        }
    }
}
