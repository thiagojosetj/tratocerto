# Revisão Adversarial — Fase 3 (A Tela do Vendedor)

Revisão executada com três lentes independentes (Lente 1: Segurança, LGPD, HTTP 404, CSRF, XSS, PII e Concorrência; Lente 2: Fidelidade de Spec, Honestidade dos Números, Append-only, Sem `double`/`float`, Inconsistência e Métricas ADR-006; Lente 3: Arquitetura, Pureza do `domain`, SSR Thymeleaf/ADR-003, Performance/N+1 e Qualidade de Testes) seguidas de passagem cética consolidada sobre os **16 achados brutos** (com deduplicação entre lentes para **12 itens únicos**).

- **Resumo consolidado (12 itens únicos avaliados pelo Cético):**
  - **0 achados Críticos / 0 Altos**
  - **6 achados Médios sobreviventes** (`F3-01` a `F3-06`) → **todos corrigidos na Fase 3**
  - **5 achados Baixos sobreviventes** (`F3-07` a `F3-11`) → **todos corrigidos na Fase 3**
  - **1 achado parcialmente refutado / documentado** (`F3-12` — consultas repetidas de leitura única sem N+1)

---

## 1. Achados Sobreviventes Corrigidos na Fase 3

| ID | Lente(s) | Severidade Final (Cético) | Origem | Achado e Evidência | Correção Aplicada |
|---|---|---|---|---|---|
| `F3-01` (`L2-01`, `L3-1`) | L2, L3 | **Médio** | `introduzido pelo diff` | `SellerOperationsService.selectEffectiveProfile` e `listStoreProductMetricSummaries` não filtravam `!effectiveDate.isAfter(today)` e `listStoreProductMetricSummaries` não aplicava `MetricSource.precedence()` na mesma data, podendo exibir regra futura como vigente hoje. | Introduzidos `selectEffectiveProfileOn(..., today)` e `buildProductMetricSummary(..., today)` usando a ordem `effectiveDate -> MetricSource.precedence() -> version -> profileId`; versões futuras são rotuladas explicitamente como `Vigência futura` na lista, histórico e cabeçalho sem ocultar a ausência de regra vigente hoje. |
| `F3-02` (`L1-1`) | L1 | **Médio** | `introduzido pelo diff` | `DecimalInputParser.parseDecimal` aceitava notação científica (ex.: `1e100000000`), permitindo travamento de CPU ou `OutOfMemoryError` em `BigDecimal.longValueExact()`. | Adicionado limite máximo de 32 caracteres e validação por regex decimal estrita (`^-?[0-9]+(\.[0-9]+)?$`) antes de instanciar `BigDecimal`; provado em `DecimalInputParserTest`. |
| `F3-03` (`L2-02`) | L2 | **Médio** | `introduzido pelo diff` | O editor customizado permitia salvar curvas que não iniciavam em `0 kg` ou com a última faixa fechada, levando `ConsumptionMetricProfile.dailyIntakeFor` a lançar `IllegalStateException` (HTTP 500) na projeção/fila. | `SellerOperationsService.buildCustomProfile` passou a exigir `minWeightInclusive == 0 kg` na primeira faixa e `maxWeightExclusive.isEmpty()` na última faixa, devolvendo `SellerValidationException` clara em PT-BR; provado em `SellerPortalIntegrationTest`. |
| `F3-04` (`L3-2`, `L2-05`) | L2, L3 | **Médio** | `introduzido pelo diff` | `MetricFormPayload.fromProfile` truncava silenciosamente perfis com `> 3` faixas e `toCommand()` limitava `bracketCount` silenciosamente. | Elevado o suporte dinâmico em `MetricFormPayload` até 12 faixas (`DEFAULT_SLOT_COUNT = 3`, `MAX_BRACKETS = 12`) sem truncar perfis existentes e validando `bracketCount` explicitamente em `SellerOperationsService`. |
| `F3-05` (`L3-3`) | L3 | **Médio** | `introduzido pelo diff` | `MetricFormPayload.BracketPayload.fillFormula` pré-preenchia `watersMaxRaw` e `dryMaxRaw` mesmo no modo controlado (`adLibitum = false`), fazendo edições apenas do valor exato falharem com erro de máximo divergente. | `BracketPayload.fromRule` agora recebe `adLibitum` e deixa `watersMaxRaw`/`dryMaxRaw` vazios quando `!adLibitum`; provado em `SellerPortalIntegrationTest`. |
| `F3-06` (`L1-2`, `L3-6`) | L1, L3 | **Baixo** *(ajustado de Médio/Baixo)* | `introduzido pelo diff` / `pré-existente` | `BindException` em `@ModelAttribute` e `InvalidPropertyException` (`brackets[256]`) não passavam pelo `GlobalExceptionHandler`; além disso, erro de validação em `MetricFormPayload` descartava os campos digitados após o redirect. | Adicionados `BindException.class` e `InvalidPropertyException.class` ao handler HTTP 400 (`error.html`) no `GlobalExceptionHandler` e preservado `metricForm` via flash attribute nos redirects com erro; provado em `SellerPortalIntegrationTest`. |
| `F3-07` (`L1-3`) | L1 | **Baixo** | `introduzido pelo diff` | `SellerStockController` e `SellerMetricsController` concatenavam `@PathVariable` diretamente em strings `"redirect:/..."` sem codificação de segmento URI. | Substituídos por variáveis de template URI via `redirectAttributes.addAttribute(...)` + `"redirect:/vendedor/.../{id}"`. |
| `F3-08` (`L2-03`) | L2 | **Baixo** | `introduzido pelo diff` | Texto orientativo do painel de `UNRESOLVED_INCONSISTENCY` em `seller-stock-detail.html` mencionava `"atualize os eventos de rebanho/conferência"`, sugerindo mutabilidade inexistente de conferência anterior. | Texto ajustado para esclarecer histórico append-only e registro de entrega omitida ou evento retroativo de rebanho (em caso de consumo zerado). |
| `F3-09` (`L2-04`) | L2 | **Baixo** | `introduzido pelo diff` | `seller-queue.html` exibia `"Esgotamento previsto: YYYY-MM-DD"` sem `"a partir de:"` quando produto `ad libitum` tinha `earliestDepletionDate` dentro do horizonte e `latestDepletionDate` além de 365 dias. | Ajustado o rótulo condicional para `"Esgotamento previsto a partir de: "` nesse cenário. |
| `F3-10` (`L3-5`) | L3 | **Baixo** | `introduzido pelo diff` | Tabela de histórico de versões de métricas estava duplicada entre `seller-product-metrics.html` e `seller-stock-metrics.html`, e `parseSeasonFormula` repetia checagem de limites controlado vs `ad libitum`. | Extraído o fragmento `templates/fragments/metric-history.html` e o helper `SellerOperationsService.resolveMaxBound(...)`. |
| `F3-11` (`L1-4`, `L3-7`) | L1, L3 | **Baixo** | `introduzido pelo diff` | Faltavam casos de teste para notação científica/overflow no parser, página `/vendedor/estoques/{id}/metricas`, `FIXED_CORE_PER_HEAD`, vigência futura, `BindException`/`InvalidPropertyException`, `POST` em produto inexistente, `403`/anônimo nas novas rotas, logout do vendedor e concorrência multithread LGPD vs escrita. | Todos os cenários adicionados e comprovados em `DecimalInputParserTest` e `SellerPortalIntegrationTest`. |

---

## 2. Achado Parcialmente Refutado pelo Cético

| ID Original | Lente | Classificação do Cético | Justificativa Técnica Factual |
|---|---|---|---|
| `F3-12` (`L3-4`) | L3 | **Parcialmente Refutado** *(Baixo)* | Não há laço N+1 em nenhuma tela da Fase 3 (`loadQueueSummary`, `listStoreProductMetricSummaries`, `loadStoreProductMetrics` e `loadStockDetail` executam número constante `O(1)` de consultas por conta/visão). As consultas repetidas em `loadStockDetail` e `loadClientStockMetrics` decorrem de reaproveitar `StockProjectionApplicationService.projectForSeller(...)` sem alterar o serviço estável da Fase 2; mantido assim por simplicidade e baixo acoplamento sem impacto mensurável no modelo *single-store* (ADR-007). |
