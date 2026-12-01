package com.tratocerto.domain;

import java.time.LocalDate;
import java.util.List;

/**
 * Eventos append-only relacionados a compra, entrega e conferência física de estoque.
 *
 * <p>A compra ({@link PurchaseOrdered}) nunca soma saldo; apenas a entrega ({@link StockDelivered}) inicia ou
 * incrementa o estoque disponível na data efetiva de recebimento (§7 do AGENTS.md).
 */
public sealed interface StockEvent
        permits StockEvent.PurchaseOrdered, StockEvent.StockDelivered, StockEvent.PhysicalInventoryCheck {

    /** Identificador único do evento. */
    String eventId();

    /** Chave independente de estoque afetada. */
    StockKey stockKey();

    /** Data civil efetiva do evento no fuso de negócio. */
    LocalDate eventDate();

    /** Autor do lançamento ({@link EventAuthor#SELLER} ou {@link EventAuthor#PRODUCER}). */
    EventAuthor author();

    /**
     * Soma a massa total entregue para {@code stockKey} exatamente na data informada.
     *
     * @param stockKey chave do estoque
     * @param date data civil de entrega
     * @param stockEvents histórico de eventos de estoque
     * @return soma das entregas na data em gramas
     */
    static long deliveredGramsOnDate(StockKey stockKey, LocalDate date, List<StockEvent> stockEvents) {
        long sum = 0L;
        for (StockEvent event : stockEvents) {
            if (event instanceof StockDelivered delivered
                    && delivered.stockKey().equals(stockKey)
                    && delivered.eventDate().equals(date)) {
                sum = Math.addExact(sum, delivered.deliveredMass().grams());
            }
        }
        return sum;
    }

    /**
     * Pedido/venda registrada antes do recebimento físico; não soma ao estoque disponível.
     *
     * @param eventId identificador do evento
     * @param stockKey estoque de destino
     * @param eventDate data da compra/venda
     * @param expectedDeliveryDate previsão de entrega (opcional apenas quando ainda não definida)
     * @param orderedMass massa comprada em gramas
     * @param packagingUnit unidade comercial de compra
     * @param author autor do registro
     */
    record PurchaseOrdered(
            String eventId,
            StockKey stockKey,
            LocalDate eventDate,
            LocalDate expectedDeliveryDate,
            Mass orderedMass,
            PackagingUnit packagingUnit,
            EventAuthor author)
            implements StockEvent {

        /** Valida campos obrigatórios da compra. */
        public PurchaseOrdered {
            Preconditions.requireNonBlank(eventId, "eventId");
            Preconditions.requireNonNull(stockKey, "stockKey");
            Preconditions.requireNonNull(eventDate, "eventDate");
            Preconditions.requireNonNull(orderedMass, "orderedMass");
            Preconditions.requirePositive(orderedMass.grams(), "orderedMass");
            Preconditions.requireNonNull(packagingUnit, "packagingUnit");
            Preconditions.requireNonNull(author, "author");
        }
    }

    /**
     * Entrega física efetivada no cliente/cocho; incrementa o estoque na data da entrega.
     *
     * @param eventId identificador do evento
     * @param stockKey estoque incrementado
     * @param eventDate data efetiva da entrega (início do estoque)
     * @param deliveredMass massa entregue em gramas
     * @param packagingUnit unidade comercial entregue
     * @param author autor do registro
     */
    record StockDelivered(
            String eventId,
            StockKey stockKey,
            LocalDate eventDate,
            Mass deliveredMass,
            PackagingUnit packagingUnit,
            EventAuthor author)
            implements StockEvent {

        /** Valida campos obrigatórios da entrega. */
        public StockDelivered {
            Preconditions.requireNonBlank(eventId, "eventId");
            Preconditions.requireNonNull(stockKey, "stockKey");
            Preconditions.requireNonNull(eventDate, "eventDate");
            Preconditions.requireNonNull(deliveredMass, "deliveredMass");
            Preconditions.requirePositive(deliveredMass.grams(), "deliveredMass");
            Preconditions.requireNonNull(packagingUnit, "packagingUnit");
            Preconditions.requireNonNull(author, "author");
        }
    }

    /**
     * Conferência física de galpão/cocho em uma data; vence a projeção (§2.4).
     *
     * @param eventId identificador do evento
     * @param stockKey estoque conferido
     * @param eventDate data da contagem física
     * @param countedMass massa fisicamente contada em gramas ({@code >= 0})
     * @param author autor da conferência
     */
    record PhysicalInventoryCheck(
            String eventId, StockKey stockKey, LocalDate eventDate, Mass countedMass, EventAuthor author)
            implements StockEvent {

        /** Valida campos obrigatórios da conferência física. */
        public PhysicalInventoryCheck {
            Preconditions.requireNonBlank(eventId, "eventId");
            Preconditions.requireNonNull(stockKey, "stockKey");
            Preconditions.requireNonNull(eventDate, "eventDate");
            Preconditions.requireNonNull(countedMass, "countedMass");
            Preconditions.requireNonNull(author, "author");
        }
    }
}
