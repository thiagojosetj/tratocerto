package com.tratocerto.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HerdTimelineTest {

    private static final StockKey PASTO_1 = new StockKey("cli-1", "prod-sal", "cocho-pasto-1");
    private static final StockKey CONFINAMENTO = new StockKey("cli-1", "prod-racao", "cocho-conf");

    @Test
    void preservesImmutablePastWhenHerdEventsOccurLater() {
        List<HerdEvent> events = List.of(
                new HerdEvent.LotDeclared(
                        "e1",
                        LocalDate.of(2026, 11, 1),
                        "lote-a",
                        PASTO_1,
                        100,
                        Mass.ofKilograms(200L),
                        Mass.ofGrams(1_000L),
                        EventAuthor.PRODUCER),
                new HerdEvent.AnimalsRemoved(
                        "e2", LocalDate.of(2026, 11, 10), "lote-a", 20, "venda", EventAuthor.PRODUCER));

        Map<String, LotState> stateNov5 = HerdTimeline.stateOn(LocalDate.of(2026, 11, 5), events);
        assertEquals(100, stateNov5.get("lote-a").headCount());
        assertEquals(Mass.ofKilograms(204L), stateNov5.get("lote-a").weightOn(LocalDate.of(2026, 11, 5)));

        Map<String, LotState> stateNov12 = HerdTimeline.stateOn(LocalDate.of(2026, 11, 12), events);
        assertEquals(80, stateNov12.get("lote-a").headCount());
        assertEquals(Mass.ofKilograms(211L), stateNov12.get("lote-a").weightOn(LocalDate.of(2026, 11, 12)));
    }

    @Test
    void transfersAnimalsBetweenLotsAtomicallyWithoutDoubleCounting() {
        List<HerdEvent> events = List.of(
                new HerdEvent.LotDeclared(
                        "e1",
                        LocalDate.of(2026, 11, 1),
                        "lote-pasto",
                        PASTO_1,
                        60,
                        Mass.ofKilograms(200L),
                        Mass.ofGrams(500L),
                        EventAuthor.PRODUCER),
                new HerdEvent.LotDeclared(
                        "e2",
                        LocalDate.of(2026, 11, 1),
                        "lote-conf",
                        CONFINAMENTO,
                        40,
                        Mass.ofKilograms(300L),
                        Mass.ofGrams(1_000L),
                        EventAuthor.SELLER),
                new HerdEvent.AnimalsTransferred(
                        "e3", LocalDate.of(2026, 11, 11), "lote-pasto", "lote-conf", 20, EventAuthor.PRODUCER));

        Map<String, LotState> state = HerdTimeline.stateOn(LocalDate.of(2026, 11, 11), events);
        LotState pasto = state.get("lote-pasto");
        LotState conf = state.get("lote-conf");

        assertEquals(40, pasto.headCount());
        assertEquals(60, conf.headCount());
        assertEquals(Mass.ofKilograms(205L), pasto.averageWeight());
        assertEquals(Mass.ofKilograms(275L), conf.averageWeight());

        List<LotState> pastoActive = HerdTimeline.activeLotsForStockOn(PASTO_1, LocalDate.of(2026, 11, 11), events);
        List<LotState> confActive = HerdTimeline.activeLotsForStockOn(CONFINAMENTO, LocalDate.of(2026, 11, 11), events);
        assertEquals(1, pastoActive.size());
        assertEquals(1, confActive.size());
    }

    @Test
    void handlesSameDayPriorityOrderingAdditionStockChangeWeightUpdateAndRemovalToZero() {
        // Eventos fora de ordem na mesma data: AnimalsAdded antes de LotDeclared em 01/11
        List<HerdEvent> events = List.of(
                new HerdEvent.AnimalsAdded(
                        "e2", LocalDate.of(2026, 11, 11), "lote-1", 10, Mass.ofKilograms(230L), EventAuthor.PRODUCER),
                new HerdEvent.AnimalsAdded(
                        "e2-same",
                        LocalDate.of(2026, 11, 1),
                        "lote-1",
                        10,
                        Mass.ofKilograms(220L),
                        EventAuthor.PRODUCER),
                new HerdEvent.LotDeclared(
                        "e1",
                        LocalDate.of(2026, 11, 1),
                        "lote-1",
                        PASTO_1,
                        10,
                        Mass.ofKilograms(200L),
                        Mass.ofGrams(1_000L),
                        EventAuthor.PRODUCER),
                new HerdEvent.LotStockChanged(
                        "e3", LocalDate.of(2026, 11, 15), "lote-1", CONFINAMENTO, EventAuthor.SELLER),
                new HerdEvent.LotWeightUpdated(
                        "e4",
                        LocalDate.of(2026, 11, 20),
                        "lote-1",
                        Mass.ofKilograms(240L),
                        Mass.ofGrams(1_200L),
                        EventAuthor.PRODUCER),
                new HerdEvent.AnimalsAdded(
                        "e4-same-day-add",
                        LocalDate.of(2026, 11, 20),
                        "lote-1",
                        10,
                        Mass.ofKilograms(280L),
                        EventAuthor.PRODUCER),
                new HerdEvent.AnimalsRemoved(
                        "e5", LocalDate.of(2026, 11, 25), "lote-1", 40, "venda total", EventAuthor.PRODUCER));

        LotState onNov11 =
                HerdTimeline.stateOn(LocalDate.of(2026, 11, 11), events).get("lote-1");
        assertEquals(30, onNov11.headCount());
        assertEquals(Mass.ofGrams(223_333L), onNov11.averageWeight());

        LotState onNov15 =
                HerdTimeline.stateOn(LocalDate.of(2026, 11, 15), events).get("lote-1");
        assertEquals(CONFINAMENTO, onNov15.stockKey());
        assertEquals(Mass.ofGrams(227_333L), onNov15.averageWeight());

        // Em 20/11: LotWeightUpdated (240 kg para 30 cab) executa ANTES de AnimalsAdded (10 cab a 280 kg) ->
        // (7200+2800)/40 = 250 kg!
        LotState onNov20 =
                HerdTimeline.stateOn(LocalDate.of(2026, 11, 20), events).get("lote-1");
        assertEquals(40, onNov20.headCount());
        assertEquals(Mass.ofKilograms(250L), onNov20.averageWeight());
        assertEquals(Mass.ofGrams(1_200L), onNov20.dailyWeightGain());

        // Em 25/11: lote zerado sai do mapa ativo; tentar AnimalsAdded sem redeclarar falha, e LotDeclared reabre
        assertTrue(HerdTimeline.stateOn(LocalDate.of(2026, 11, 25), events).isEmpty());
        assertThrows(
                IllegalArgumentException.class,
                () -> HerdTimeline.stateOn(
                        LocalDate.of(2026, 11, 26),
                        List.of(
                                events.get(0),
                                events.get(1),
                                events.get(2),
                                events.get(3),
                                events.get(4),
                                events.get(5),
                                events.get(6),
                                new HerdEvent.AnimalsAdded(
                                        "e6-bad",
                                        LocalDate.of(2026, 11, 26),
                                        "lote-1",
                                        5,
                                        Mass.ofKilograms(200L),
                                        EventAuthor.PRODUCER))));

        List<HerdEvent> redeclaredEvents = List.of(
                events.get(0),
                events.get(1),
                events.get(2),
                events.get(3),
                events.get(4),
                events.get(5),
                events.get(6),
                new HerdEvent.LotDeclared(
                        "e6",
                        LocalDate.of(2026, 11, 26),
                        "lote-1",
                        PASTO_1,
                        15,
                        Mass.ofKilograms(210L),
                        Mass.ZERO,
                        EventAuthor.SELLER));
        Map<String, LotState> redeclared = HerdTimeline.stateOn(LocalDate.of(2026, 11, 26), redeclaredEvents);
        assertEquals(15, redeclared.get("lote-1").headCount());
        assertEquals(Mass.ofKilograms(210L), redeclared.get("lote-1").weightOn(LocalDate.of(2026, 11, 26)));
        assertEquals("Produtor", EventAuthor.PRODUCER.labelPtBr());
        assertEquals("Vendedor", EventAuthor.SELLER.labelPtBr());
    }

    @Test
    void allowsFullExactTransferAndRejectsOverTransfer() {
        List<HerdEvent> base = List.of(
                new HerdEvent.LotDeclared(
                        "e1",
                        LocalDate.of(2026, 11, 1),
                        "lote-a",
                        PASTO_1,
                        10,
                        Mass.ofKilograms(200L),
                        Mass.ZERO,
                        EventAuthor.PRODUCER),
                new HerdEvent.LotDeclared(
                        "e2",
                        LocalDate.of(2026, 11, 1),
                        "lote-b",
                        CONFINAMENTO,
                        5,
                        Mass.ofKilograms(230L),
                        Mass.ZERO,
                        EventAuthor.SELLER));

        List<HerdEvent> fullTransfer = List.of(
                base.get(0),
                base.get(1),
                new HerdEvent.AnimalsTransferred(
                        "t1", LocalDate.of(2026, 11, 2), "lote-a", "lote-b", 10, EventAuthor.PRODUCER));
        Map<String, LotState> afterFull = HerdTimeline.stateOn(LocalDate.of(2026, 11, 2), fullTransfer);
        assertFalse(afterFull.containsKey("lote-a"));
        assertEquals(15, afterFull.get("lote-b").headCount());

        List<HerdEvent> overTransfer = List.of(
                base.get(0),
                base.get(1),
                new HerdEvent.AnimalsTransferred(
                        "t2", LocalDate.of(2026, 11, 2), "lote-a", "lote-b", 11, EventAuthor.PRODUCER));
        IllegalArgumentException transferEx = assertThrows(
                IllegalArgumentException.class, () -> HerdTimeline.stateOn(LocalDate.of(2026, 11, 2), overTransfer));
        assertEquals("cannot transfer more animals than present in lot lote-a", transferEx.getMessage());
    }

    @Test
    void rejectsDuplicateIdsInvalidLotTransitionsAndChronologyViolations() {
        HerdEvent declared = new HerdEvent.LotDeclared(
                "e1",
                LocalDate.of(2026, 11, 1),
                "lote-1",
                PASTO_1,
                10,
                Mass.ofKilograms(200L),
                Mass.ZERO,
                EventAuthor.PRODUCER);
        HerdEvent duplicateLotDifferentId = new HerdEvent.LotDeclared(
                "e1-dup-lot",
                LocalDate.of(2026, 11, 2),
                "lote-1",
                PASTO_1,
                10,
                Mass.ofKilograms(200L),
                Mass.ZERO,
                EventAuthor.PRODUCER);

        assertThrows(
                IllegalArgumentException.class,
                () -> HerdTimeline.stateOn(LocalDate.of(2026, 11, 5), List.of(declared, declared)));

        assertThrows(
                IllegalArgumentException.class,
                () -> HerdTimeline.stateOn(LocalDate.of(2026, 11, 5), List.of(declared, duplicateLotDifferentId)));

        IllegalArgumentException removeEx = assertThrows(
                IllegalArgumentException.class,
                () -> HerdTimeline.stateOn(
                        LocalDate.of(2026, 11, 5),
                        List.of(
                                declared,
                                new HerdEvent.AnimalsRemoved(
                                        "e2", LocalDate.of(2026, 11, 2), "lote-1", 11, "erro", EventAuthor.PRODUCER))));
        assertEquals("cannot remove more animals than present in lot lote-1", removeEx.getMessage());

        assertThrows(
                IllegalArgumentException.class,
                () -> HerdTimeline.stateOn(
                        LocalDate.of(2026, 11, 5),
                        List.of(
                                declared,
                                new HerdEvent.AnimalsTransferred(
                                        "e2",
                                        LocalDate.of(2026, 11, 2),
                                        "lote-1",
                                        "lote-inexistente",
                                        5,
                                        EventAuthor.PRODUCER))));

        assertThrows(
                IllegalArgumentException.class,
                () -> new HerdEvent.AnimalsTransferred(
                        "e3", LocalDate.of(2026, 11, 2), "lote-1", "lote-1", 1, EventAuthor.SELLER));

        LotState lot =
                new LotState("lote-1", PASTO_1, 10, Mass.ofKilograms(200L), Mass.ZERO, LocalDate.of(2026, 11, 5));
        IllegalArgumentException dateEx =
                assertThrows(IllegalArgumentException.class, () -> lot.weightOn(LocalDate.of(2026, 11, 4)));
        assertEquals("date must not precede weightReferenceDate", dateEx.getMessage());
    }

    @Test
    void enforcesDeterministicSameDayPriorityAndEmptyStateOnEarlierDate() {
        LocalDate nov01 = LocalDate.of(2026, 11, 1);
        List<HerdEvent> sameDay = List.of(
                new HerdEvent.AnimalsRemoved("rm-1", nov01, "lote-s", 2, "Venda", EventAuthor.PRODUCER),
                new HerdEvent.AnimalsTransferred("tr-1", nov01, "lote-s", "lote-t", 7, EventAuthor.PRODUCER),
                new HerdEvent.AnimalsAdded("ad-1", nov01, "lote-s", 6, Mass.ofKilograms(360L), EventAuthor.PRODUCER),
                new HerdEvent.LotStockChanged("sc-1", nov01, "lote-s", CONFINAMENTO, EventAuthor.SELLER),
                new HerdEvent.LotWeightUpdated(
                        "wu-1", nov01, "lote-s", Mass.ofKilograms(310L), Mass.ofGrams(500L), EventAuthor.SELLER),
                new HerdEvent.LotDeclared(
                        "dc-t", nov01, "lote-t", PASTO_1, 3, Mass.ofKilograms(240L), Mass.ZERO, EventAuthor.PRODUCER),
                new HerdEvent.LotDeclared(
                        "dc-s", nov01, "lote-s", PASTO_1, 4, Mass.ofKilograms(300L), Mass.ZERO, EventAuthor.PRODUCER));

        assertTrue(HerdTimeline.stateOn(nov01.minusDays(1L), sameDay).isEmpty());
        Map<String, LotState> after = HerdTimeline.stateOn(nov01, sameDay);
        // Ordem determinística no mesmo dia:
        // LotDeclared (4 cab, 300 kg) -> LotStockChanged (CONFINAMENTO) -> LotWeightUpdated (310 kg, GMD 500 g)
        // -> AnimalsAdded (+6 cab a 360 kg => 10 cab, média 340 kg) -> AnimalsTransferred (7 cab para lote-t)
        // -> AnimalsRemoved (2 cab => lote-s com 1 cab; lote-t com 3+7=10 cab, média 310 kg).
        LotState lotS = after.get("lote-s");
        assertEquals(1, lotS.headCount());
        assertEquals(CONFINAMENTO, lotS.stockKey());
        assertEquals(Mass.ofKilograms(340L), lotS.averageWeight());
        assertEquals(Mass.ofGrams(500L), lotS.dailyWeightGain());

        LotState lotT = after.get("lote-t");
        assertEquals(10, lotT.headCount());
        assertEquals(Mass.ofKilograms(310L), lotT.averageWeight());
    }
}
