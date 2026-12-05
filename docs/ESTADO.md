# ESTADO.md — Estado Atual e Passagem de Bastão

> Atualizado apenas com fatos verificados no passado. Um chat novo deve conseguir continuar lendo `AGENTS.md`, `COORDENACAO.md`, este arquivo e os documentos canônicos referenciados (`docs/DECISIONS.md`, `docs/ROADMAP.md` e `docs/PRODUCT_SPEC.md`).

## 1. Branch e Git

- **Branch atual:** `fase-3/tela-vendedor` (ramificada de `main` `4770767`, que consolidou `fase-2/persistencia` com os ajustes de continuidade).
- **Remoto GitHub (`origin`):** `git@github.com:thiagojosetj/tratocerto.git` (`https://github.com/thiagojosetj/tratocerto`, repositório público).
- **Fluxo Git autorizado pelo usuário em 2026-12-04:** `main`, `fase-0/fundacao`, `fase-1/dominio-matematico` e `fase-2/persistencia` publicadas em `origin`; o usuário autorizou explicitamente enviar commits em branches de fase/feature e abrir PRs para `main` a cada entrega (sem push direto em `main` após a inicialização).
- **Estado do repositório:** Entrega da Fase 3 (camada operacional SSR do vendedor sob `/vendedor/**`, fila ordenada com contadores/base/proveniência, formulários de compra vs entrega, conferência física, resolução explícita de `UNRESOLVED_INCONSISTENCY`, declaração e eventos de rebanho, configuração/edição de métricas na loja e sobrescrita por cliente, revisão adversarial em `docs/revisoes/fase-3.md` e suíte de testes ampliada) preparada para commit, push em `origin/fase-3/tela-vendedor` e abertura de PR para `main`.

## 2. Último Portão Verde Executado

Comando executado: `.\gradlew.bat clean check pitest bootJar` — **código de saída 0** (`BUILD SUCCESSFUL`).

| Verificação | Resultado Verificado |
|---|---|
| `domain` — Testes unitários (`BusinessTimeTest`, `ConsumptionMetricProfileTest`, `HerdTimelineTest`, `MassAndPackagingTest`, `PhysicalCheckReconcilerTest`, `PreconditionsTest`, `SeasonCalendarTest`, `StockProjectionEngineTest`) | **37 testes**, 0 falhas, 0 erros, 0 ignorados |
| `domain` — Pureza (`checkDomainPurity`) | **Passou** (0 dependências externas em `compileClasspath`, `runtimeClasspath`, `annotationProcessor` e `testAnnotationProcessor`; apenas JUnit 5/opentest4j/apiguardian em teste) |
| `app` — Unitário (`DecimalInputParserTest` [4]) + Integração PostgreSQL real via Testcontainers (`PersistenceRoundTripIntegrationTest` [1], `PostgresMigrationIntegrationTest` [4], `SecurityIsolationAndLgpdIntegrationTest` [2], `SellerPortalIntegrationTest` [2]; `postgres:17-alpine`) | **13 testes**, 0 falhas, 0 erros, 0 ignorados |
| Spotless + Checkstyle (`main` e `test` em `:domain` e `:app`) | **0 erros e 0 avisos** |
| PITest (`:domain:pitest`, mutadores `STRONGER`) | **497 mutações geradas, 474 mortas (95%)** (472 eliminadas + 2 timeout), 23 sobreviventes, **0 sem cobertura**, *test strength* **95%**, cobertura de linha **99%** (990/1005), piso mínimo configurado (`mutationThreshold`) mantido em **95%** |
| Empacotamento (`:app:bootJar`) | **Gerado** (`app/build/libs/app-0.1.0-SNAPSHOT.jar`, 63.821.088 bytes) |

## 3. O que Está Pronto e Provado

- **Fase 0** concluída em `fase-0/fundacao` (`369ce77`, `docs/revisoes/fase-0.md`).
- **Fase 1 (Domínio Matemático Puro)** concluída em `fase-1/dominio-matematico` (`1f43fe7`, `docs/revisoes/fase-1.md`).
- **Fase 2 (Persistência, Segurança e LGPD)** concluída em `fase-2/persistencia` (`f7df8bc` / `4770767`, `docs/revisoes/fase-2.md`).
- **Fase 3 (A Tela do Vendedor)** concluída em `com.tratocerto.app` (`docs/ROADMAP.md`, `docs/revisoes/fase-3.md`):
  - **Conversão exata sem ponto flutuante (`DecimalInputParser`):** parsing estrito via `BigDecimal` -> `long` (gramas inteiros e `mg/kg PV/dia`) rejeitando notação científica e entradas malformadas/overflow (`DecimalInputParserTest`).
  - **Orquestração e escrita LGPD-safe (`SellerOperationsService`, `ReferenceDefaultPreset`, DTOs imutáveis):**
    - Fila operacional (`/vendedor/fila`) com contadores por `ReorderAlertLevel`, projeção rotulada como projeção, saldo exato em embalagens (ADR-008), cabeças, origem/versão da métrica, data de reposição e faixa explícita em `ad libitum`.
    - Lançamento separado de **Compra (`PURCHASE_ORDERED`, não soma saldo)** vs **Entrega (`STOCK_DELIVERED`)**, **Conferência física** (inclusive `0` quando zerado) e fluxo explícito append-only para **resolução de `UNRESOLVED_INCONSISTENCY`** preservando a conferência original no histórico.
    - Declaração e todos os 6 tipos de eventos de **rebanho** (`LOT_DECLARED`, `ANIMALS_ADDED`, `ANIMALS_REMOVED`, `ANIMALS_TRANSFERRED`, `LOT_STOCK_CHANGED` validado para o mesmo produtor, `LOT_WEIGHT_UPDATED`), sem lançamento diário de trato.
    - Gestão de **métricas de consumo por peso** (`/vendedor/metricas`, `/vendedor/metricas/produtos/{productId}`, `/vendedor/estoques/{stockAccountId}/metricas`): aceitação explícita dos 5 padrões em `ReferenceConsumptionDefaults`, personalização na loja por faixas contíguas de peso (0 kg até aberto no topo, águas × seca, `% PV/dia` ou `g/cab/dia`, controlado vs `ad libitum`, `AS_FED`/`DRY_MATTER`), sobrescrita por cliente/lote (`CLIENT_OVERRIDE`) com evolução canônica (`F2-19`), distinção entre regra vigente hoje e `Vigência futura`, e histórico imutável visível.
  - **SSR Thymeleaf leve (ADR-003) + Segurança/HTTP 404 (ADR-011):** templates em `templates/seller-*.html`, fragmentos reutilizáveis (`fragments/seller-layout.html`, `fragments/metric-form.html`, `fragments/metric-history.html`), CSS leve em `static/css/tratocerto.css` (zero SPA/pipeline JS), CSRF em todos os POSTs, `BindException`/`InvalidPropertyException` tratados em HTTP 400 genérico no `GlobalExceptionHandler`, e **HTTP 404** em leitura, escrita e troca de cocho cruzada para contas inexistentes ou sem consentimento LGPD vigente (provado inclusive em teste multithread concorrente de revogação × escrita em `SellerPortalIntegrationTest`).
- Revisão adversarial da Fase 3 (3 lentes + cético: 12 itens únicos avaliados, todos os 6 Médios e 5 Baixos sobreviventes corrigidos) registrada em `docs/revisoes/fase-3.md`.

## 4. Em Andamento Agora

- Nenhum trabalho de código pendente; finalizando commit, push em `origin/fase-3/tela-vendedor` e abertura do PR para `main`.

## 5. Próximos Passos e Pontos em Aberto

- **Próximo passo autorizado pelo Roadmap:** **Fase 4 — A visão do produtor** (`docs/ROADMAP.md`):
  - Evoluir `ROLE_PRODUCER` (`/produtor/**`) com interface mobile leve para 3G ruim: listagem dos estoques do produtor, projeção com premissas explícitas à vista, botão/fluxo rápido de conferência física pelo produtor (`recordProducerStockEvent`), eventos raros de rebanho pelo produtor (`recordHerdEvent` com autoria `PRODUCER`) e gestão de consentimento LGPD com testes provando isolamento HTTP 404.
- **Calibrações futuras não bloqueantes (`docs/PRODUCT_SPEC.md` §7):** valores numéricos típicos de prazo de entrega da loja e folga de segurança (a alinhar com o parceiro do usuário) e catálogo específico inicial de produtos.
- **Pendência fora do escopo inicial:** canais externos de aviso (WhatsApp/SMS/e-mail) exigem ADR aprovado pelo usuário antes de implementação.
- **Melhoria planejada para Fase 7 (`docs/revisoes/fase-2.md`):** invalidação ativa de sessões HTTP quando `app_users.enabled` mudar para `false` (`F2-18`).

## 6. Decisões da Conversa Incorporadas

- Nome definitivo **`TratoCerto`** (ADR-007), *single-store* com isolamento HTTP 404, entrada dupla vendedor/produtor com papéis e consentimento LGPD revogável (ADR-009 e ADR-011), exibição exata de embalagens (ADR-008), VPS Linux Docker alvo (ADR-010), adendos datados em ADR-004 (piso PITest em **95%**) e ADR-006 (sobrescrita no cliente e precedência temporal).
- Repositório público `thiagojosetj/tratocerto` no GitHub com push contínuo em branches de fase e abertura de PRs para `main`.
