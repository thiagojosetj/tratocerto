# ESTADO.md — Estado Atual e Passagem de Bastão

> Atualizado apenas com fatos verificados no passado. Um chat novo deve conseguir continuar lendo `AGENTS.md`, `COORDENACAO.md`, este arquivo e os documentos canônicos referenciados (`docs/DECISIONS.md`, `docs/ROADMAP.md` e `docs/PRODUCT_SPEC.md`).

## 1. Branch e Git

- **Branch atual:** `fase-5/avisos-internos` (ramificada de `fase-4/visao-produtor` `2055b61` enquanto os PRs #1 e #2 para `main` permaneciam abertos).
- **Remoto GitHub (`origin`):** `git@github.com:thiagojosetj/tratocerto.git` (`https://github.com/thiagojosetj/tratocerto`, repositório público).
- **Fluxo Git autorizado pelo usuário em 2026-12-04:** Commits e push contínuo em branches de fase/feature com abertura de PR para `main` a cada entrega (sem push direto em `main`).
- **Estado do repositório:** Entrega da Fase 5 (avaliação pura de avisos internos no ponto de reposição no módulo `domain`, migração Flyway `V3__in_app_alerts.sql` com tabela append-only `alert_acknowledgements`, central de avisos SSR leve em `/vendedor/avisos` e `/produtor/avisos`, integração nos painéis/detalhes com badge de pendências, revisão adversarial em `docs/revisoes/fase-5.md` e suíte de testes de integração) preparada para commit, push em `origin/fase-5/avisos-internos` e abertura de PR para `main`.

## 2. Último Portão Verde Executado

Comando executado: `.\gradlew.bat clean check pitest bootJar` — **código de saída 0** (`BUILD SUCCESSFUL`).

| Verificação | Resultado Verificado |
|---|---|
| `domain` — Testes unitários (`BusinessTimeTest` [3], `ConsumptionMetricProfileTest` [4], `HerdTimelineTest` [5], `InAppAlertEvaluatorTest` [5], `MassAndPackagingTest` [4], `PhysicalCheckReconcilerTest` [6], `PreconditionsTest` [4], `SeasonCalendarTest` [3], `StockProjectionEngineTest` [8]) | **42 testes**, 0 falhas, 0 erros, 0 ignorados |
| `domain` — Pureza (`checkDomainPurity`) | **Passou** (0 dependências externas em `compileClasspath`, `runtimeClasspath`, `annotationProcessor` e `testAnnotationProcessor`; apenas JUnit 5/opentest4j/apiguardian em teste) |
| `app` — Unitário (`DecimalInputParserTest` [4]) + Integração PostgreSQL real via Testcontainers (`InAppAlertsIntegrationTest` [3], `PersistenceRoundTripIntegrationTest` [1], `PostgresMigrationIntegrationTest` [4], `ProducerPortalIntegrationTest` [2], `SecurityIsolationAndLgpdIntegrationTest` [2], `SellerPortalIntegrationTest` [2]; `postgres:17-alpine`) | **18 testes**, 0 falhas, 0 erros, 0 ignorados |
| Spotless + Checkstyle (`main` e `test` em `:domain` e `:app`) | **0 erros e 0 avisos** |
| PITest (`:domain:pitest`, mutadores `STRONGER`) | **569 mutações geradas, 545 mortas (96%)**, 24 sobreviventes, **0 sem cobertura**, *test strength* **96%**, cobertura de linha **99%** (1159/1174), piso mínimo (`mutationThreshold`) mantido em **95%** |
| Empacotamento (`:app:bootJar`) | **Gerado** (`app/build/libs/app-0.1.0-SNAPSHOT.jar`, 63.903.273 bytes) |

## 3. O que Está Pronto e Provado

- **Fase 0** concluída em `fase-0/fundacao` (`369ce77`, `docs/revisoes/fase-0.md`).
- **Fase 1 (Domínio Matemático Puro)** concluída em `fase-1/dominio-matematico` (`1f43fe7`, `docs/revisoes/fase-1.md`).
- **Fase 2 (Persistência, Segurança e LGPD)** concluída em `fase-2/persistencia` (`f7df8bc` / `4770767`, `docs/revisoes/fase-2.md`).
- **Fase 3 (A Tela do Vendedor)** concluída em `fase-3/tela-vendedor` (`7674885`, PR #1, `docs/revisoes/fase-3.md`).
- **Fase 4 (A Visão do Produtor)** concluída em `fase-4/visao-produtor` (`2055b61`, PR #2, `docs/revisoes/fase-4.md`).
- **Fase 5 (Avisos Internos no Aplicativo)** concluída em `com.tratocerto.domain` + `com.tratocerto.app` (`docs/ROADMAP.md`, `docs/revisoes/fase-5.md`):
  - **Motor puro de avisos no `domain` (`InAppAlertCategory`, `InAppAlert`, `InAppAlertEvaluator`):**
    - Avalia `ProjectionResult` contra `ReorderPolicy` (`dias_restantes <= entrega + folga`), emitindo avisos priorizados para `STOCK_DEPLETED`, `REORDER_POINT_REACHED`, `UNRESOLVED_INCONSISTENCY` e `DATA_PENDING` (`NO_HERD_DECLARED` / `MISSING_CONSUMPTION_METRIC`) e omitindo contas em margem segura (`OK` / `EXCEEDS_HORIZON`).
    - Mantém honestidade dos números (`Projeção` rotulada, faixa `mín–máx` e limite conservador explícito para `ad libitum`, base completa, janela configurada `Entrega X d + folga Y d`) e gera `conditionFingerprint` determinístico sensível a mudanças de premissas/saldo/conferência/métrica/política (sem reabrir `STOCK_DEPLETED` à meia-noite na ausência de novos eventos).
  - **Persistência append-only de ciência (`V3__in_app_alerts.sql`, `AlertAcknowledgementEntity`, `AlertAcknowledgementRepository`):**
    - Tabela `alert_acknowledgements` protegida por triggers `BEFORE UPDATE OR DELETE` e `BEFORE TRUNCATE` (`reject_append_only_mutation()`) e FK composta `fk_alert_ack_user_role` garantindo compatibilidade de papel com `app_users(id, role)`, validada em `PostgresMigrationIntegrationTest`.
    - Consultas limitadas (`Pageable` top-25 para histórico, busca agrupada por `(conta, fingerprint)` ativo e `existsBy...`) sem carga ilimitada em memória.
  - **Orquestração e isolamento (`InAppAlertService`, `StockProjectionView`, `StockProjectionApplicationService`):**
    - Ciência separada por papel (`SELLER` × `PRODUCER`, sem vazamento de `note`), idempotente no mesmo ciclo e automaticamente invalidada quando novos eventos materiais (`latestMaterialActivityAt`, exceto `PURCHASE_ORDERED`) ou mudanças de `conditionFingerprint` reabrem o aviso.
    - Lock pessimista em `producers` (`findByIdForUpdate`) antes da verificação LGPD/propriedade e persistência; ocultamento imediato de avisos, contadores e histórico após revogação LGPD e retorno **HTTP 404** em acesso negado/cruzado.
  - **Portais SSR Thymeleaf leves (`SellerAlertController`, `ProducerAlertController`, `AlertFilterSupport`, `seller-alerts.html`, `producer-alerts.html`, `fragments/alert-card.html`):**
    - Zero JavaScript (`<script>` ausente), filtros SSR por allow-list, redirecionamento seguro por allow-list (`detail` ou lista), badge persistente de avisos pendentes nos cabeçalhos, banner compacto na fila/listagem e painel `detailBanner` nos detalhes (`/vendedor/estoques/{id}` e `/produtor/estoques/{id}`), com payload mobile do produtor `< 32 KB`.
  - **Revisão adversarial e testes:**
    - Revisão adversarial (3 lentes + cético: 16 achados avaliados; 1 Alto, 5 Médios e 6 Baixos corrigidos; 4 documentados com refutação parcial) registrada em `docs/revisoes/fase-5.md`.
    - `InAppAlertsIntegrationTest` independente de ordem (`p5r-*`, `p5a-*`, `p5s-*`) provando honestidade dos números, faixa `ad libitum`, ciência append-only/idempotente, isolamento de notas entre papéis, reabertura após mudança de condição/ciclo, isolamento **HTTP 404**, revogação LGPD, separação de papéis (403), CSRF e open redirect.

## 4. Em Andamento Agora

- Nenhum trabalho de código pendente; portão verde final validado após revisão adversarial, pronto para commit, push em `origin/fase-5/avisos-internos` e abertura de PR para `main`.

## 5. Próximos Passos e Pontos em Aberto

- **Próximo passo autorizado pelo Roadmap:** **Fase 6 — Histórico e relatório** (`docs/ROADMAP.md`):
  - Comparação histórica entre consumo projetado (pelas métricas do vendedor/padrão), consumo declarado e consumo real medido por cliente e produto.
- **Calibrações futuras não bloqueantes (`docs/PRODUCT_SPEC.md` §7):** catálogo específico inicial de produtos, valores numéricos típicos de prazo de entrega da loja e folga de segurança (a alinhar com o usuário/parceiro antes de eventual seed sem segredos).
- **Pendência fora do escopo inicial:** canais externos de aviso (WhatsApp/SMS/e-mail) exigem ADR aprovado pelo usuário antes de implementação.
- **Melhoria planejada para Fase 7 (`docs/revisoes/fase-2.md`):** invalidação ativa de sessões HTTP quando `app_users.enabled` mudar para `false` (`F2-18`).

## 6. Decisões da Conversa Incorporadas

- Nome definitivo **`TratoCerto`** (ADR-007), *single-store* com isolamento HTTP 404, entrada dupla vendedor/produtor com papéis e consentimento LGPD revogável (ADR-009 e ADR-011), exibição exata de embalagens (ADR-008), VPS Linux Docker alvo (ADR-010), adendos datados em ADR-004 (piso PITest em **95%**) e ADR-006 (sobrescrita no cliente e precedência temporal).
- Repositório público `thiagojosetj/tratocerto` no GitHub com push contínuo em branches de fase e abertura de PRs para `main`.
