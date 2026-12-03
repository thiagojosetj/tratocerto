package com.tratocerto.app.service;

import com.tratocerto.app.persistence.LgpdConsentEventEntity;
import com.tratocerto.app.persistence.LgpdConsentEventRepository;
import com.tratocerto.app.persistence.LgpdConsentStatus;
import com.tratocerto.app.persistence.ProducerRepository;
import com.tratocerto.domain.BusinessTime;
import com.tratocerto.domain.EventAuthor;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gestão append-only do consentimento LGPD para visibilidade do vendedor sobre projeções do produtor. */
@Service
public class LgpdConsentService {

    private static final int MAX_NOTE_LENGTH = 240;
    private static final DateTimeFormatter BUSINESS_TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(BusinessTime.ZONE_ID);

    private final LgpdConsentEventRepository consentRepository;
    private final ProducerRepository producerRepository;
    private final Clock businessClock;

    public LgpdConsentService(
            LgpdConsentEventRepository consentRepository, ProducerRepository producerRepository, Clock businessClock) {
        this.consentRepository = consentRepository;
        this.producerRepository = producerRepository;
        this.businessClock = businessClock;
    }

    /** Verifica se o último evento registrado para o produtor concede visibilidade ao vendedor (fail-closed). */
    @Transactional(readOnly = true)
    public boolean isSellerVisibilityGranted(String producerId) {
        Objects.requireNonNull(producerId, "producerId");
        return consentRepository
                .findTopByProducerIdOrderByIdDesc(producerId)
                .map(event -> event.getStatus() == LgpdConsentStatus.GRANTED)
                .orElse(false);
    }

    /** Retorna os IDs de produtores cujo consentimento LGPD vigente é {@code GRANTED}. */
    @Transactional(readOnly = true)
    public List<String> currentlyConsentedProducerIds() {
        return consentRepository.findCurrentlyConsentedProducerIds();
    }

    /** Grava novo evento append-only de concessão ou revogação pelo próprio produtor sob lock pessimista. */
    @Transactional
    public void recordConsentDecision(String producerId, LgpdConsentStatus status, String note) {
        Objects.requireNonNull(producerId, "producerId");
        Objects.requireNonNull(status, "status");
        producerRepository.findByIdForUpdate(producerId).orElseThrow(ResourceNotFoundException::new);
        String normalizedNote = normalizeNote(note);
        consentRepository.saveAndFlush(new LgpdConsentEventEntity(
                producerId, status, EventAuthor.PRODUCER, normalizedNote, Instant.now(businessClock)));
    }

    /** Lista o histórico imutável de decisões de consentimento do produtor (mais recente primeiro). */
    @Transactional(readOnly = true)
    public List<ConsentHistoryEntry> historyForProducer(String producerId) {
        Objects.requireNonNull(producerId, "producerId");
        return consentRepository.findByProducerIdOrderByIdDesc(producerId).stream()
                .map(event -> new ConsentHistoryEntry(
                        event.getStatus(),
                        event.getNote(),
                        event.getRecordedAt(),
                        BUSINESS_TIMESTAMP_FORMAT.format(event.getRecordedAt())
                                + " ("
                                + BusinessTime.ZONE_ID.getId()
                                + ")"))
                .toList();
    }

    private static String normalizeNote(String note) {
        if (note == null) {
            return null;
        }
        String sanitized = note.replaceAll("[\\p{Cntrl}]+", " ").trim();
        if (sanitized.isEmpty()) {
            return null;
        }
        return sanitized.length() <= MAX_NOTE_LENGTH ? sanitized : sanitized.substring(0, MAX_NOTE_LENGTH);
    }

    /** Item imutável para exibição SSR do histórico LGPD sem expor entidade JPA à camada web. */
    public record ConsentHistoryEntry(
            LgpdConsentStatus status, String note, Instant recordedAt, String formattedTimestamp) {}
}
