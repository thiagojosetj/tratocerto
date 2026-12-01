# ESTADO.md — Estado Atual e Passagem de Bastão

> Atualizado apenas com fatos verificados no passado. Um chat novo deve conseguir continuar lendo `AGENTS.md`, `COORDENACAO.md`, este arquivo e os documentos canônicos referenciados (`docs/DECISIONS.md`, `docs/ROADMAP.md` e `docs/PRODUCT_SPEC.md`).

## 1. Branch e Git

- **Branch atual:** `fase-1/dominio-matematico` (ramificada de `fase-0/fundacao` `369ce77`; commit `0adf49f` com renomeação para `TratoCerto` e ADRs 007–010).
- **Estado do repositório:** Entrega completa da Fase 1 (domínio matemático puro + revisão adversarial em `docs/revisoes/fase-1.md` + correções) versionada nesta branch após execução final do portão canônico, com árvore de trabalho limpa após o commit.
- **Remoto / Push / PR:** Nenhum remoto configurado; nada enviado para `main` nem PR aberto.

## 2. Último Portão Verde Executado

Comando executado: `.\gradlew.bat clean check pitest bootJar` — **código de saída 0** (`BUILD SUCCESSFUL`).

| Verificação | Resultado Verificado |
|---|---|
| `domain` — Testes unitários (`BusinessTimeTest`, `PreconditionsTest`, `MassAndPackagingTest`, `SeasonCalendarTest`, `ConsumptionMetricProfileTest`, `HerdTimelineTest`, `PhysicalCheckReconcilerTest`, `StockProjectionEngineTest`) | **37 testes**, 0 falhas, 0 erros, 0 ignorados |
| `domain` — Pureza (`checkDomainPurity`) | **Passou** (0 dependências externas em `compileClasspath`, `runtimeClasspath`, `annotationProcessor` e `testAnnotationProcessor`; apenas JUnit 5/opentest4j/apiguardian em teste) |
| `app` — Integração PostgreSQL real via Testcontainers (`PostgresMigrationIntegrationTest`, `postgres:17-alpine`) | **3 testes**, 0 falhas, 0 erros, 0 ignorados |
| Spotless + Checkstyle (`main` e `test` em `:domain` e `:app`) | **0 erros e 0 avisos** |
| PITest (`:domain:pitest`, mutadores `STRONGER`) | **496 mutações geradas, 472 mortas (95%: 470 KILLED + 2 TIMED_OUT)**, 23 sobreviventes residuais (equivalentes/limítrofes de comparação), 1 sem cobertura (`PurchaseOrdered` em switch exaustivo após filtro), *test strength* **95%**, cobertura de linha **99%** (987/1002), piso mínimo configurado (`mutationThreshold`) elevado para **95%** |
| Empacotamento (`:app:bootJar`) | **Gerado** (`app/build/libs/app-0.1.0-SNAPSHOT.jar`) |

## 3. O que Está Pronto e Provado

- **Fase 0** concluída em `fase-0/fundacao` (`369ce77`, `docs/revisoes/fase-0.md`).
- **Renomeação para `TratoCerto`** e formalização dos ADRs 007–010 em `0adf49f` (`docs/DECISIONS.md`).
- **Fase 1 (Domínio Matemático Puro)** concluída em `com.tratocerto.domain` (`docs/ROADMAP.md`, `docs/PRODUCT_SPEC.md`):
  - Massa inteira em gramas (`Mass`) e decomposição exata de embalagens (`PackagingType`, `PackagingUnit`, `FormattedStock`, ADR-008).
  - Sazonalidade configurável (`Season`, `SeasonCalendar`) capturando transição águas × seca durante projeções.
  - Métricas de consumo por peso configuráveis pelo vendedor (`LiveWeightRate`, `DailyIntakeRange`, `IntakeFormula`, `WeightBracketRule`, `ConsumptionMetricProfile`, `ReferenceConsumptionDefaults`, `MetricSource`, `MatterBasis`, ADR-006) com padrões editáveis nunca aplicados em silêncio, faixas contíguas/abertas no topo, autoria, vigência (`effectiveDate`), versionamento append-only e sobrescrita por cliente/lote.
  - Linha do tempo imutável de estoque e rebanho (`EventAuthor`, `StockKey`, `StockEvent`, `HerdEvent`, `LotState`, `HerdTimeline`, ADR-009) com distinção compra vs entrega, rejeição de `eventId` duplicado, prioridade determinística no mesmo dia e transferência atômica entre lotes sem dupla contagem.
  - Conciliação de conferência física (`PhysicalCheckReconciler`, `CheckReconciliationStatus`, `CheckReconciliationResult`) preservando faixa `ad libitum` e sazonalidade após recalibração, vencendo projeção com mensagem explícita e expondo inconsistências sem clamp silencioso.
  - Motor de projeção dia a dia (`StockProjectionEngine`, `ProjectionStatus`, `ProjectionBasis`, `ProjectionResult`, `ReorderPolicy`, `ReorderAlertLevel`, `ReorderQueue`) descontando consumo desde a primeira entrega/conferência até `asOfDate`, mantendo precedência causal de métricas após conferências antigas, preservando inconsistências anteriores e ordenando a fila por data de reposição.
- Revisão adversarial da Fase 1 (3 lentes + cético: 15 achados consolidados, 15 corrigidos, 0 refutados) registrada em `docs/revisoes/fase-1.md`.

## 4. Em Andamento Agora

- Nenhum trabalho de código em andamento; Fase 1 concluída.

## 5. Pré-requisitos e Pontos em Aberto para Próximas Fases

- **Pré-requisito obrigatório na abertura da Fase 2 (Persistência — `docs/DECISIONS.md` e `docs/ROADMAP.md`):** Formalizar o **ADR de Spring Security (`ROLE_SELLER` e `ROLE_PRODUCER`), gestão de credenciais demo/produção e esquema de consentimento LGPD revogável** antes de modelar tabelas de usuários, sessões e acesso cruzado `HTTP 404`.
- **Calibrações futuras não bloqueantes (`docs/PRODUCT_SPEC.md` §7):** valores numéricos típicos de prazo de entrega da loja e folga de segurança (a alinhar com o parceiro do usuário) e catálogo inicial de produtos na Fase 3.

## 6. Decisões da Conversa Incorporadas

- Nome definitivo **`TratoCerto`** (ADR-007), *single-store* com isolamento HTTP 404, entrada dupla vendedor/produtor com papéis e consentimento LGPD (ADR-009), exibição exata de embalagens (ADR-008), VPS Linux Docker alvo (ADR-010), adendos datados em ADR-004 (piso PITest elevado para **95%**) e ADR-006 (sobrescrita no cliente e precedência temporal).
