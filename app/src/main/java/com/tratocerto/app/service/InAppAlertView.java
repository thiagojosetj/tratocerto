package com.tratocerto.app.service;

import com.tratocerto.domain.InAppAlert;
import java.time.LocalDate;

/** Visão imutável de um aviso interno pronto para renderização SSR com estado de ciência por papel. */
public record InAppAlertView(
        String stockAccountId,
        String producerOperationalLabel,
        String productName,
        String troughId,
        InAppAlert alert,
        boolean acknowledged,
        LocalDate acknowledgedAsOfDate,
        String acknowledgedTimestampPtBr,
        String acknowledgedNote,
        boolean hasPriorCycleAcknowledgement) {}
