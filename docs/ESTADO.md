# ESTADO.md — Estado Atual e Passagem de Bastão

> Atualizado apenas com fatos verificados no passado. Um chat novo deve conseguir continuar lendo `AGENTS.md`, `COORDENACAO.md`, este arquivo e os documentos canônicos referenciados (`docs/DECISIONS.md`, `docs/ROADMAP.md` e `docs/PRODUCT_SPEC.md`).

## 1. Branch e Git

- **Branch atual:** `fase-6/historico-relatorio` (ramificada de `fase-5/avisos-internos` `ae7e2aa` enquanto os PRs #1, #2 e #3 para `main` permaneciam abertos).
- **Remoto GitHub (`origin`):** `git@github.com:thiagojosetj/tratocerto.git` (`https://github.com/thiagojosetj/tratocerto`, repositório público).
- **Fluxo Git autorizado pelo usuário em 2026-12-04:** Commits e push contínuo em branches de fase/feature com abertura de PR para `main` a cada entrega (sem push direto em `main` e sem merge automático sem autorização explícita).
- **Alterações locais pré-existentes preservadas no working tree:** `AGENTS.md`, `COORDENACAO.md`, `docs/PROMPT_COORDENADOR.md` e `CLAUDE.md` (não incluídas nos commits da Fase 6).
- **Estado do repositório:** Entrega da Fase 6 (motor puro comparativo no `domain`, serviços em lote e telas SSR Thymeleaf leves para vendedor e produtor, testes de integração PostgreSQL real via Testcontainers, correções da revisão adversarial em `docs/revisoes/fase-6.md` e documentação em `docs/ROADMAP.md` e `docs/ESTADO.md`) validada pelo portão verde completo, pronta para commit final, push em `origin/fase-6/historico-relatorio` e abertura do PR #4 para `main`.

## 2. Último Portão Verde Executado

Comando executado: `.\gradlew.bat clean check pitest bootJar` — **código de saída 0** (`BUILD SUCCESSFUL`).

| Verificação | Resultado Verificado |
|---|---|
| `domain` — Testes unitários (`BusinessTimeTest` [3], `ConsumptionHistoryReportEngineTest` [9], `ConsumptionMetricProfileTest` [4], `HerdTimelineTest` [5], `InAppAlertEvaluatorTest` [5], `MassAndPackagingTest` [4], `PhysicalCheckReconcilerTest` [6], `PreconditionsTest` [4], `SeasonCalendarTest` [3], `StockProjectionEngineTest` [8]) | **51 testes**, 0 falhas, 0 erros, 0 ignorados |
| `domain` — Pureza (`checkDomainPurity`) | **Passou** (0 dependências externas em `compileClasspath`, `runtimeClasspath`, `annotationProcessor` e `testAnnotationProcessor`; apenas JUnit 5/opentest4j/apiguardian em teste) |
| `app` — Unitário (`DecimalInputParserTest` [4]) + Integração PostgreSQL real via Testcontainers (`ConsumptionHistoryReportIntegrationTest` [3], `InAppAlertsIntegrationTest` [3], `PersistenceRoundTripIntegrationTest` [1], `PostgresMigrationIntegrationTest` [4], `ProducerPortalIntegrationTest` [2], `SecurityIsolationAndLgpdIntegrationTest` [2], `SellerPortalIntegrationTest` [2]; `postgres:17-alpine`) | **21 testes**, 0 falhas, 0 erros, 0 ignorados |
| Spotless + Checkstyle (`main` e `test` em `:domain` e `:app`) | **0 erros e 0 avisos** |
| PITest (`:domain:pitest`, mutadores `STRONGER`) | **951 mutações geradas, 902 mortas (95%)**, **0 sem cobertura**, *test strength* **95%**, cobertura de linha **99%** (1957/1976), piso mínimo (`mutationThreshold`) mantido em **95%** |
| Empacotamento (`:app:bootJar`) | **Gerado** (`app/build/libs/app-0.1.0-SNAPSHOT.jar`, 63.982.443 bytes) |

## 3. O que Está Pronto e Provado

- **Fase 0** concluída em `fase-0/fundacao` (`369ce77`, `docs/revisoes/fase-0.md`).
- **Fase 1 (Domínio Matemático Puro)** concluída em `fase-1/dominio-matematico` (`1f43fe7`, `docs/revisoes/fase-1.md`).
- **Fase 2 (Persistência, Segurança e LGPD)** concluída em `fase-2/persistencia` (`f7df8bc` / `4770767`, `docs/revisoes/fase-2.md`).
- **Fase 3 (A Tela do Vendedor)** concluída em `fase-3/tela-vendedor` (`7674885`, PR #1 aberto, `docs/revisoes/fase-3.md`).
- **Fase 4 (A Visão do Produtor)** concluída em `fase-4/visao-produtor` (`2055b61`, PR #2 aberto, `docs/revisoes/fase-4.md`).
- **Fase 5 (Avisos Internos no Aplicativo)** concluída em `fase-5/avisos-internos` (`ae7e2aa`, PR #3 aberto, `docs/revisoes/fase-5.md`).
- **Fase 6 (Histórico e Relatório Comparativo)** concluída em `com.tratocerto.domain` + `com.tratocerto.app` (`docs/ROADMAP.md`, `docs/revisoes/fase-6.md`):
  - **Motor puro comparativo no `domain` (`ConsumptionHistoryReportEngine`, `ConsumptionHistoryReport`, `ConsumptionComparisonPeriod`, `PillarAggregateComparison`, `MetricPillarConsumption`, `MeasuredConsumption`, `ConsumptionVariance`, `ConsumptionReportStatus`, `ComparisonPeriodStatus`, `PillarAvailability`, `ConsumptionVarianceStatus`):**
    - Compara dia a dia (com GMD e transição sazonal águas × seca) os três pilares por cliente e produto: **projetado pela loja/padrão** (`REFERENCE_DEFAULT_ACCEPTED` / `SELLER_METRIC`), **declarado no cliente** (`CLIENT_OVERRIDE`) e **real medido** por conferência física, mantendo massa em `long` (gramas), embalagens exatas (`FormattedStock`, ADR-008) e ignorando `PurchaseOrdered` na formação de saldo.
    - Preserva honestidade dos números: projeções rotuladas como `Projeção`, origens/versões/bases explícitas, `ad libitum` sempre avaliado e exibido em faixa (`mín–máx`), cobertura parcial (`PARTIAL_COVERAGE`) sem fabricar desvios, proteção contra mistura de bases incompatíveis (`MIXED_MATTER_BASIS`: `AS_FED` × `DRY_MATTER`), suspensão após inconsistência física não resolvida (`SUSPENDED_BY_PRIOR_INCONSISTENCY` / `UNRESOLVED_INCONSISTENCY` excluída de totais medidos) e restrição estrita de agregados aos mesmos períodos comparáveis (`comparableMeasuredMass`).
  - **Orquestração sem N+1 e portais SSR leves (`BatchStockTimelineLoader`, `ConsumptionHistoryApplicationService`, `MetricHistorySupport`, `SellerReportController`, `ProducerReportController`):**
    - Central comparativa consolidada por cliente e produto em `/vendedor/relatorios` e detalhe por período em `/vendedor/relatorios/{id}` (com filtros SSR seguros por allow-list e sem oráculo de produtores/produtos não consentidos).
    - Central mobile leve do produtor em `/produtor/relatorios` e detalhe em `/produtor/relatorios/{id}` (zero JS, zero novas dependências, limite padrão de 10 períodos/versões recentes com `?completo=true`, mantendo payload mobile `< 32 KB` mesmo com 13+ conferências e totais consolidados sobre 100% do histórico).
    - Navegação e links diretos adicionados nos cabeçalhos (`seller-layout.html`, `producer-layout.html`) e nas telas operacionais (`seller-stock-detail.html`, `producer-stock-detail.html`).
  - **Revisão adversarial e testes:**
    - Revisão adversarial (3 lentes + cético: 16 achados avaliados; 2 Altos, 4 Médios e 4 Baixos/cobertura corrigidos; 6 refutados/documentados) registrada em `docs/revisoes/fase-6.md`.
    - `ConsumptionHistoryReportIntegrationTest` independente de ordem (`p6c-*`, `p6s-*`, `p6p-*`) provando comparação das 3 fontes, `ad libitum`, dados incompletos (`INSUFFICIENT_DATA`, `NOT_CONFIGURED`, `NOT_DECLARED`, `AWAITING_PHYSICAL_CHECK`), `UNRESOLVED_INCONSISTENCY`, transparência de comparabilidade parcial, paginação `< 32 KB`, transferência entre lotes, isolamento **HTTP 404**, revogação LGPD imediata, separação de papéis (`403`) e redirecionamento anônimo (`302 -> /login`).

## 4. Acompanhamento no Jira (`TRATO` / `TRATO-1`)

- **`TRATO-2`** (`Testes`, High): acompanha a revisão e decisão de integração dos PRs cumulativos #1–#3 (e agora PR #4 da Fase 6; merge aguarda autorização explícita do usuário).
- **`TRATO-4`** (Fase 6 — `Comparar consumo projetado, declarado e medido por cliente e produto`): movida para `Em andamento` durante a execução e preparada para registro final de evidências + transição para `Testes` após abertura do PR #4.
- **`TRATO-3`** (`A fazer`, Low): **Fase 7 — Endurecimento** (ensaio de restauração de backup, revisão completa de LGPD e acessibilidade).

## 5. Próximos Passos e Pontos em Aberto

- **Próximo passo autorizado pelo Roadmap:** **Fase 7 — Endurecimento** (`docs/ROADMAP.md` / `TRATO-3`):
  - Backup e restauração **testados na prática**, revisão completa de LGPD (incluindo `F2-18`: invalidação ativa de sessões HTTP quando `app_users.enabled` mudar para `false`) e revisão de acessibilidade.
- **Decisão pendente com o usuário:** revisão/aprovação de merge dos PRs abertos (#1, #2, #3 e #4) para `main`.
- **Calibrações futuras fora do escopo automático (`docs/PRODUCT_SPEC.md` §7):** catálogo específico inicial de produtos, valores numéricos típicos de prazo de entrega da loja e folga de segurança (a alinhar com o usuário/parceiro antes de eventual seed sem segredos).
- **Pendência fora do escopo inicial:** canais externos de aviso (WhatsApp/SMS/e-mail) exigem ADR aprovado pelo usuário antes de implementação.

## 6. Decisões da Conversa Incorporadas

- Nome definitivo **`TratoCerto`** (ADR-007), *single-store* com isolamento HTTP 404, entrada dupla vendedor/produtor com papéis e consentimento LGPD revogável (ADR-009 e ADR-011), exibição exata de embalagens (ADR-008), VPS Linux Docker alvo (ADR-010), adendos datados em ADR-004 (piso PITest em **95%**) e ADR-006 (sobrescrita no cliente e precedência temporal).
- Repositório público `thiagojosetj/tratocerto` no GitHub com push contínuo em branches de fase e abertura de PRs para `main`.
