package com.tratocerto.app.service;

import com.tratocerto.domain.ConsumptionMetricProfile;
import com.tratocerto.domain.EventAuthor;
import com.tratocerto.domain.ReferenceConsumptionDefaults;
import java.time.LocalDate;

/**
 * Padrões explícitos de referência disponíveis em {@link ReferenceConsumptionDefaults} para aceitação pelo vendedor.
 */
public enum ReferenceDefaultPreset {
    GROWTH_FEED_PERCENT_LW(
            "Ração recria/engorda (1,00% PV/dia, GMD 0,8 kg/dia)",
            "Consumo controlado proporcional ao peso vivo em matéria natural.", false),
    MINERAL_SALT_AD_LIBITUM(
            "Sal mineral ad libitum (faixa águas/seca)",
            "Consumo livre em faixa mín–máx (0,015–0,025% PV águas; 0,025–0,045% PV seca).",
            true),
    PROTEIN_SUPPLEMENT_AD_LIBITUM(
            "Proteinado ad libitum (faixa águas/seca)",
            "Consumo livre em faixa mín–máx (0,10–0,15% PV águas; 0,20–0,30% PV seca).",
            true),
    FIXED_CORE_PER_HEAD(
            "Núcleo ou aditivo em dose fixa (g/cab/dia)",
            "Consumo controlado por dose fixa diária por cabeça informada pelo vendedor.",
            false),
    SILAGE_AS_FED_PERCENT_LW(
            "Silagem/volumoso (5,00% PV/dia MN, GMD 0,9 kg/dia)",
            "Consumo controlado proporcional ao peso vivo em matéria natural.", false);

    private final String labelPtBr;
    private final String descriptionPtBr;
    private final boolean adLibitum;

    ReferenceDefaultPreset(String labelPtBr, String descriptionPtBr, boolean adLibitum) {
        this.labelPtBr = labelPtBr;
        this.descriptionPtBr = descriptionPtBr;
        this.adLibitum = adLibitum;
    }

    public String labelPtBr() {
        return labelPtBr;
    }

    public String descriptionPtBr() {
        return descriptionPtBr;
    }

    public boolean isAdLibitum() {
        return adLibitum;
    }

    /** Constrói o perfil de referência correspondente utilizando estritamente as fábricas do módulo {@code domain}. */
    public ConsumptionMetricProfile buildTemplate(String profileId, LocalDate effectiveDate, long fixedGramsPerHead) {
        return switch (this) {
            case GROWTH_FEED_PERCENT_LW ->
                ReferenceConsumptionDefaults.growthFeedPercentLiveWeight(profileId, effectiveDate, EventAuthor.SELLER);
            case MINERAL_SALT_AD_LIBITUM ->
                ReferenceConsumptionDefaults.mineralSaltAdLibitum(profileId, effectiveDate, EventAuthor.SELLER);
            case PROTEIN_SUPPLEMENT_AD_LIBITUM ->
                ReferenceConsumptionDefaults.proteinSupplementAdLibitum(profileId, effectiveDate, EventAuthor.SELLER);
            case FIXED_CORE_PER_HEAD ->
                ReferenceConsumptionDefaults.fixedCorePerHead(
                        profileId, effectiveDate, EventAuthor.SELLER, fixedGramsPerHead);
            case SILAGE_AS_FED_PERCENT_LW ->
                ReferenceConsumptionDefaults.silageAsFedPercentLiveWeight(profileId, effectiveDate, EventAuthor.SELLER);
        };
    }
}
