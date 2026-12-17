package com.tratocerto.app.service;

import com.tratocerto.domain.IntakeFormula;
import com.tratocerto.domain.LiveWeightRate;
import com.tratocerto.domain.Mass;
import com.tratocerto.domain.PackagingUnit;
import com.tratocerto.domain.WeightBracketRule;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Conversor e formatador exato na borda web usando {@link BigDecimal} e aritmética inteira {@code long}.
 *
 * <p>Nunca utiliza {@code double} ou {@code float} para massa ou taxas de consumo (§3 do AGENTS.md).
 */
public final class DecimalInputParser {

    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1_000L);
    private static final BigDecimal TEN_THOUSAND = BigDecimal.valueOf(10_000L);
    private static final long MAX_STOCK_MASS_GRAMS = 10_000_000_000L;
    private static final long MAX_LIVE_WEIGHT_RATE_MG_PER_KG = 1_000_000L;
    private static final int MAX_DECIMAL_INPUT_LENGTH = 32;
    private static final java.util.regex.Pattern PLAIN_DECIMAL_PATTERN =
            java.util.regex.Pattern.compile("^-?[0-9]+(\\.[0-9]+)?$");

    private DecimalInputParser() {}

    /**
     * Converte texto em quilogramas para gramas inteiros ({@code long}) aceitando vírgula ou ponto.
     *
     * @param raw valor textual em kg
     * @param fieldLabel nome amigável do campo para mensagens de erro
     * @param allowZero indica se zero é permitido
     * @return massa em gramas inteiros
     */
    public static long parseKilogramsToGrams(String raw, String fieldLabel, boolean allowZero) {
        BigDecimal decimal = parseDecimal(raw, fieldLabel);
        if (decimal.scale() > 3) {
            throw new OperationalValidationException(
                    fieldLabel + " aceita no máximo 3 casas decimais (precisão de 1 g).");
        }
        long grams;
        try {
            grams = decimal.multiply(THOUSAND).longValueExact();
        } catch (ArithmeticException ex) {
            throw new OperationalValidationException(fieldLabel + " excede o limite numérico suportado.");
        }
        if (grams < 0L || (!allowZero && grams == 0L)) {
            throw new OperationalValidationException(
                    fieldLabel + (allowZero ? " não pode ser negativo." : " deve ser maior que zero."));
        }
        return grams;
    }

    /**
     * Converte campo opcional em kg para gramas ({@code 0} quando vazio ou em branco).
     *
     * @param raw texto opcional em kg
     * @param fieldLabel nome amigável do campo
     * @return gramas inteiros ({@code >= 0})
     */
    public static long parseOptionalExtraKgToGrams(String raw, String fieldLabel) {
        if (raw == null || raw.trim().isEmpty()) {
            return 0L;
        }
        return parseKilogramsToGrams(raw, fieldLabel, true);
    }

    /**
     * Soma embalagens inteiras e quilogramas extras mantendo precisão exata em gramas inteiros.
     *
     * @param wholePackages quantidade de embalagens inteiras ({@code >= 0}, nulo equivale a {@code 0})
     * @param extraKgRaw quilogramas avulsos opcionais
     * @param unit unidade comercial da embalagem
     * @param allowZero indica se total igual a zero é permitido (ex.: conferência com cocho vazio)
     * @return massa total em gramas inteiros
     */
    public static long parsePackagingAndExtraToGrams(
            Long wholePackages, String extraKgRaw, PackagingUnit unit, boolean allowZero) {
        Objects.requireNonNull(unit, "unit");
        long units = wholePackages == null ? 0L : wholePackages;
        if (units < 0L) {
            throw new OperationalValidationException("Quantidade de embalagens não pode ser negativa.");
        }
        long extraGrams = parseOptionalExtraKgToGrams(extraKgRaw, "Quilos extras");
        long totalGrams;
        try {
            totalGrams = Math.addExact(Math.multiplyExact(units, unit.unitGrams()), extraGrams);
        } catch (ArithmeticException ex) {
            throw new OperationalValidationException("Quantidade total excede o limite numérico suportado.");
        }
        if (totalGrams > MAX_STOCK_MASS_GRAMS) {
            throw new OperationalValidationException(
                    "Quantidade total excede o limite operacional suportado (10.000 toneladas).");
        }
        if (!allowZero && totalGrams == 0L) {
            throw new OperationalValidationException(
                    "Informe pelo menos 1 embalagem ou uma quantidade positiva em kg.");
        }
        return totalGrams;
    }

    /**
     * Converte percentual de peso vivo ao dia (ex.: {@code 1,00} para {@code 1,00% PV/dia}) em {@code mg/kg PV/dia}.
     *
     * @param raw texto percentual ({@code >= 0})
     * @param fieldLabel nome amigável do campo
     * @return taxa exata em {@code mg/kg PV/dia}
     */
    public static long parsePercentLiveWeightToMgPerKg(String raw, String fieldLabel) {
        BigDecimal decimal = parseDecimal(raw, fieldLabel);
        if (decimal.scale() > 4) {
            throw new OperationalValidationException(
                    fieldLabel + " aceita no máximo 4 casas decimais (precisão de 1 mg/kg).");
        }
        long mgPerKg;
        try {
            mgPerKg = decimal.multiply(TEN_THOUSAND).longValueExact();
        } catch (ArithmeticException ex) {
            throw new OperationalValidationException(fieldLabel + " excede o limite numérico suportado.");
        }
        if (mgPerKg < 0L) {
            throw new OperationalValidationException(fieldLabel + " não pode ser negativo.");
        }
        if (mgPerKg > MAX_LIVE_WEIGHT_RATE_MG_PER_KG) {
            throw new OperationalValidationException(fieldLabel + " excede o limite máximo suportado (100% PV/dia).");
        }
        return mgPerKg;
    }

    /**
     * Converte valor inteiro não negativo em texto (ex.: {@code g/cab/dia}).
     *
     * @param raw valor textual inteiro
     * @param fieldLabel nome amigável do campo
     * @param allowZero indica se zero é permitido
     * @return valor inteiro {@code long}
     */
    public static long parseNonNegativeWholeLong(String raw, String fieldLabel, boolean allowZero) {
        BigDecimal decimal = parseDecimal(raw, fieldLabel);
        if (decimal.stripTrailingZeros().scale() > 0) {
            throw new OperationalValidationException(fieldLabel + " deve ser um número inteiro sem casas decimais.");
        }
        long value;
        try {
            value = decimal.longValueExact();
        } catch (ArithmeticException ex) {
            throw new OperationalValidationException(fieldLabel + " excede o limite numérico suportado.");
        }
        if (value < 0L || (!allowZero && value == 0L)) {
            throw new OperationalValidationException(
                    fieldLabel + (allowZero ? " não pode ser negativo." : " deve ser maior que zero."));
        }
        return value;
    }

    /** Formata gramas como string decimal em quilogramas com vírgula para exibição/formulário sem ponto flutuante. */
    public static String formatGramsAsKgPtBr(long grams) {
        return formatScaledInteger(grams, 1_000L, 3);
    }

    /** Formata gramas em kg com ponto decimal para valores de campo HTML sem separador de milhar. */
    public static String formatGramsAsKgInput(long grams) {
        return formatScaledInteger(grams, 1_000L, 3).replace(',', '.');
    }

    /** Formata taxa {@code mg/kg PV/dia} como percentual legível com vírgula (ex.: {@code 1,00} ou {@code 0,015}). */
    public static String formatMgPerKgAsPercentPtBr(long mgPerKg) {
        long whole = mgPerKg / 10_000L;
        long frac = mgPerKg % 10_000L;
        if (frac == 0L) {
            return whole + ",00";
        }
        String padded = String.format("%04d", frac);
        int end = padded.length();
        while (end > 2 && padded.charAt(end - 1) == '0') {
            end--;
        }
        return whole + "," + padded.substring(0, end);
    }

    /** Formata um {@link WeightBracketRule} de forma legível para tabelas de auditoria SSR. */
    public static String formatBracketSummaryPtBr(WeightBracketRule rule) {
        Objects.requireNonNull(rule, "rule");
        String minKg = formatGramsAsKgPtBr(rule.minWeightInclusive().grams()) + " kg";
        String rangeLabel = rule.maxWeightExclusive()
                .map(max -> minKg + " a < " + formatGramsAsKgPtBr(max.grams()) + " kg")
                .orElse(">= " + minKg);
        return rangeLabel
                + " | Águas: "
                + formatFormulaPtBr(rule.watersFormula())
                + " | Seca: "
                + formatFormulaPtBr(rule.dryFormula());
    }

    /** Formata uma {@link IntakeFormula} em português. */
    public static String formatFormulaPtBr(IntakeFormula formula) {
        return switch (formula) {
            case IntakeFormula.ProportionalToWeight prop -> {
                String minText = formatMgPerKgAsPercentPtBr(prop.minRate().mgPerKgPerDay());
                if (!prop.isStrictRange()) {
                    yield minText + "% PV/dia";
                }
                String maxText = formatMgPerKgAsPercentPtBr(prop.maxRate().mgPerKgPerDay());
                yield minText + "–" + maxText + "% PV/dia";
            }
            case IntakeFormula.FixedPerHead fixed -> {
                if (!fixed.isStrictRange()) {
                    yield fixed.minMass().grams() + " g/cab/dia";
                }
                yield fixed.minMass().grams() + "–" + fixed.maxMass().grams() + " g/cab/dia";
            }
        };
    }

    /** Extrai valor numérico formatado para preenchimento de formulário de fórmula de consumo. */
    public static String formatFormulaRateInput(LiveWeightRate rate) {
        return formatMgPerKgAsPercentPtBr(rate.mgPerKgPerDay());
    }

    /** Formata massa como {@code kg} legível com unidade. */
    public static String formatMassAsKgLabel(Mass mass) {
        Objects.requireNonNull(mass, "mass");
        return formatGramsAsKgPtBr(mass.grams()) + " kg";
    }

    private static BigDecimal parseDecimal(String raw, String fieldLabel) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new OperationalValidationException("Informe " + fieldLabel + ".");
        }
        String normalized = raw.trim().replace(" ", "").replace(',', '.');
        if (normalized.length() > MAX_DECIMAL_INPUT_LENGTH
                || !PLAIN_DECIMAL_PATTERN.matcher(normalized).matches()) {
            throw new OperationalValidationException(fieldLabel + " possui formato numérico inválido.");
        }
        return new BigDecimal(normalized);
    }

    private static String formatScaledInteger(long value, long scale, int maxDecimals) {
        long whole = value / scale;
        long frac = value % scale;
        if (frac == 0L) {
            return Long.toString(whole);
        }
        String padded = String.format("%0" + maxDecimals + "d", frac);
        int end = padded.length();
        while (padded.charAt(end - 1) == '0') {
            end--;
        }
        return whole + "," + padded.substring(0, end);
    }
}
