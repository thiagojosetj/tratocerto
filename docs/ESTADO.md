# ESTADO.md — Estado Atual e Passagem de Bastão

> Atualizado apenas com fatos verificados no passado. Um chat novo deve conseguir continuar lendo `AGENTS.md`, `COORDENACAO.md`, este arquivo e os documentos canônicos referenciados (`docs/DECISIONS.md`, `docs/ROADMAP.md` e `docs/PRODUCT_SPEC.md`).

## 1. Branch e Git

- **Branch atual:** `fase-4/visao-produtor` (ramificada de `fase-3/tela-vendedor` `7674885` enquanto o PR #1 para `main` permanecia aberto).
- **Remoto GitHub (`origin`):** `git@github.com:thiagojosetj/tratocerto.git` (`https://github.com/thiagojosetj/tratocerto`, repositório público).
- **Fluxo Git autorizado pelo usuário em 2026-12-04:** Commits e push contínuo em branches de fase/feature com abertura de PR para `main` a cada entrega (sem push direto em `main`).
- **Estado do repositório:** Entrega da Fase 4 (portal SSR mobile leve do produtor sob `/produtor/**`, projeções e premissas explícitas à vista, conferência física rápida e eventos raros de rebanho com autoria `PRODUCER`, gestão de consentimento LGPD, revisão adversarial em `docs/revisoes/fase-4.md` e suíte de testes de integração) preparada para commit, push em `origin/fase-4/visao-produtor` e abertura de PR para `main`.

## 2. Último Portão Verde Executado

Comando executado: `.\gradlew.bat clean check pitest bootJar` — **código de saída 0** (`BUILD SUCCESSFUL`).

| Verificação | Resultado Verificado |
|---|---|
| `domain` — Testes unitários (`BusinessTimeTest`, `ConsumptionMetricProfileTest`, `HerdTimelineTest`, `MassAndPackagingTest`, `PhysicalCheckReconcilerTest`, `PreconditionsTest`, `SeasonCalendarTest`, `StockProjectionEngineTest`) | **37 testes**, 0 falhas, 0 erros, 0 ignorados |
| `domain` — Pureza (`checkDomainPurity`) | **Passou** (0 dependências externas em `compileClasspath`, `runtimeClasspath`, `annotationProcessor` e `testAnnotationProcessor`; apenas JUnit 5/opentest4j/apiguardian em teste) |
| `app` — Unitário (`DecimalInputParserTest` [4]) + Integração PostgreSQL real via Testcontainers (`PersistenceRoundTripIntegrationTest` [1], `PostgresMigrationIntegrationTest` [4], `ProducerPortalIntegrationTest` [2], `SecurityIsolationAndLgpdIntegrationTest` [2], `SellerPortalIntegrationTest` [2]; `postgres:17-alpine`) | **15 testes**, 0 falhas, 0 erros, 0 ignorados |
| Spotless + Checkstyle (`main` e `test` em `:domain` e `:app`) | **0 erros e 0 avisos** |
| PITest (`:domain:pitest`, mutadores `STRONGER`) | **497 mutações geradas, 475 mortas (96%)**, 22 sobreviventes, **0 sem cobertura**, *test strength* **96%**, cobertura de linha **99%** (992/1007), piso mínimo configurado (`mutationThreshold`) mantido em **95%** |
| Empacotamento (`:app:bootJar`) | **Gerado** (`app/build/libs/app-0.1.0-SNAPSHOT.jar`, 63.860.218 bytes) |

## 3. O que Está Pronto e Provado

- **Fase 0** concluída em `fase-0/fundacao` (`369ce77`, `docs/revisoes/fase-0.md`).
- **Fase 1 (Domínio Matemático Puro)** concluída em `fase-1/dominio-matematico` (`1f43fe7`, `docs/revisoes/fase-1.md`).
- **Fase 2 (Persistência, Segurança e LGPD)** concluída em `fase-2/persistencia` (`f7df8bc` / `4770767`, `docs/revisoes/fase-2.md`).
- **Fase 3 (A Tela do Vendedor)** concluída em `fase-3/tela-vendedor` (`7674885`, PR #1, `docs/revisoes/fase-3.md`).
- **Fase 4 (A Visão do Produtor)** concluída em `com.tratocerto.domain` + `com.tratocerto.app` (`docs/ROADMAP.md`, `docs/revisoes/fase-4.md`):
  - **Exposição direta da regra ativa (`ProjectionBasis.activeMetricProfile`):** `StockProjectionEngine` passou a devolver exatamente o `ConsumptionMetricProfile` aplicado (`SELLER_METRIC`, `CLIENT_OVERRIDE`, `REFERENCE_DEFAULT_ACCEPTED` ou `MEASURED_CHECK`), eliminando risco de divergência por colisão `(profileId, version)` ou perda de faixas após conferência subsequente (`StockProjectionEngineTest`, `ProducerPortalIntegrationTest`).
  - **Visão consolidada e detalhe mobile 3G leve (`/produtor/**`, ADR-003):**
    - `GET /produtor` redireciona para `/produtor/estoques`; `GET /` exibe atalho contextual por papel (`PRODUCER` / `SELLER`) mantendo fuso `America/Sao_Paulo`.
    - Listagem `/produtor/estoques` (`StockProjectionApplicationService.producerStocks` em lote `O(1)`, `ProducerOperationsService.loadStocksSummary`, `producer-stocks.html`) em cards empilhados sem tabela larga e sem JavaScript (`< 32 KB`, zero `<script>`), com contadores por `ReorderAlertLevel`, banner LGPD com acesso em 1 toque, saldo exato em embalagens (ADR-008), faixa `ad libitum` + datas previstas de esgotamento, cabeças, origem/versão da métrica, última conferência, destaque de `UNRESOLVED_INCONSISTENCY` e botão direto `"Conferência rápida"`.
    - Detalhe `/produtor/estoques/{stockAccountId}` (`ProducerOperationsService.loadStockDetail`, `producer-stock-detail.html`) com todas as premissas explícitas à vista (lotes ativos, faixas/GMD/matéria/autoria da métrica ativa, prazos de entrega/folga, calendário sazonal, última conciliação, status LGPD e painel transparente de `UNRESOLVED_INCONSISTENCY`).
    - Fluxo rápido de conferência física (`POST /produtor/estoques/{id}/conferencia`, inclusive `0`) com lock pessimista em `producers` e autoria `PRODUCER`, além de eventos raros de rebanho (`POST /produtor/estoques/{id}/rebanho` cobrindo os 6 `HerdEventType`s com autoria `PRODUCER`, sem trato diário) e gestão append-only de consentimento LGPD (`/produtor/consentimento`).
  - **Limites operacionais e isolamento (HTTP 404/CSRF/LGPD):**
    - `DecimalInputParser` unificado em `OperationalValidationException` com tetos explícitos (`10.000 t` e `100% PV/dia`) e `OperationalSupport` com limites de data (`[hoje - 5 anos, hoje]` para realizados / `[hoje - 5 anos, hoje + 2 anos]` para vigência futura/rebanho), cabeças (`100.000`), peso (`2.000 kg`), GMD (`10 kg/dia`) e dose fixa (`100.000 g/cab/dia`), protegendo contra DoS por datas extremas e `ArithmeticException`.
    - `ProducerPortalIntegrationTest` prova isolamento HTTP 404 em leitura, conferência, rebanho e `LOT_STOCK_CHANGED` cruzado, separação de papéis (403 para `ROLE_SELLER`), proteção CSRF, acesso do produtor mesmo com LGPD revogado e ocultamento 404 para o vendedor após revogação.
- Revisão adversarial da Fase 4 (3 lentes + cético: 15 achados avaliados, 3 Altos, 2 Médios e 7 Baixos sobreviventes corrigidos; 2 parcialmente refutados e 1 refutado documentados) registrada em `docs/revisoes/fase-4.md`.

## 4. Em Andamento Agora

- Nenhum trabalho de código pendente; executando portão final após atualização documental, commit, push em `origin/fase-4/visao-produtor` e abertura de PR para `main`.

## 5. Próximos Passos e Pontos em Aberto

- **Próximo passo autorizado pelo Roadmap:** **Fase 5 — Avisos** (`docs/ROADMAP.md`):
  - Alertas internos no aplicativo no ponto de reposição (`dias_restantes <= entrega + folga`) para vendedor e produtor (respeitando LGPD e isolamento HTTP 404).
- **Calibrações futuras não bloqueantes (`docs/PRODUCT_SPEC.md` §7):** catálogo específico inicial de produtos, valores numéricos típicos de prazo de entrega da loja e folga de segurança (a alinhar com o usuário/parceiro antes de eventual seed sem segredos).
- **Pendência fora do escopo inicial:** canais externos de aviso (WhatsApp/SMS/e-mail) exigem ADR aprovado pelo usuário antes de implementação.
- **Melhoria planejada para Fase 7 (`docs/revisoes/fase-2.md`):** invalidação ativa de sessões HTTP quando `app_users.enabled` mudar para `false` (`F2-18`).

## 6. Decisões da Conversa Incorporadas

- Nome definitivo **`TratoCerto`** (ADR-007), *single-store* com isolamento HTTP 404, entrada dupla vendedor/produtor com papéis e consentimento LGPD revogável (ADR-009 e ADR-011), exibição exata de embalagens (ADR-008), VPS Linux Docker alvo (ADR-010), adendos datados em ADR-004 (piso PITest em **95%**) e ADR-006 (sobrescrita no cliente e precedência temporal).
- Repositório público `thiagojosetj/tratocerto` no GitHub com push contínuo em branches de fase e abertura de PRs para `main`.
