# ESTADO.md — Estado Atual e Passagem de Bastão

> Atualizado apenas com fatos verificados no passado. Um chat novo deve conseguir continuar lendo `AGENTS.md`, `COORDENACAO.md`, este arquivo e os documentos canônicos referenciados (`docs/DECISIONS.md`, `docs/ROADMAP.md` e `docs/PRODUCT_SPEC.md`).

## 1. Branch e Git

- **Branch atual:** `fase-2/persistencia` (ramificada de `fase-1/dominio-matematico` `1f43fe7`).
- **Estado do repositório:** Entrega completa da Fase 2 (migração Flyway `V2`, entidades JPA `Persistable`, repositórios parametrizados, camada Spring Security + ADR-011, consentimento LGPD append-only e revogável, isolamento HTTP 404 em acesso cruzado, revisão adversarial em `docs/revisoes/fase-2.md` e correções) versionada nesta branch após execução final do portão canônico.
- **Remoto / Push / PR:** Nenhum remoto configurado; nada enviado para `main` nem PR aberto.

## 2. Último Portão Verde Executado

Comando executado: `.\gradlew.bat clean check pitest bootJar` — **código de saída 0** (`BUILD SUCCESSFUL`).

| Verificação | Resultado Verificado |
|---|---|
| `domain` — Testes unitários (`BusinessTimeTest`, `ConsumptionMetricProfileTest`, `HerdTimelineTest`, `MassAndPackagingTest`, `PhysicalCheckReconcilerTest`, `PreconditionsTest`, `SeasonCalendarTest`, `StockProjectionEngineTest`) | **37 testes**, 0 falhas, 0 erros, 0 ignorados |
| `domain` — Pureza (`checkDomainPurity`) | **Passou** (0 dependências externas em `compileClasspath`, `runtimeClasspath`, `annotationProcessor` e `testAnnotationProcessor`; apenas JUnit 5/opentest4j/apiguardian em teste) |
| `app` — Integração PostgreSQL real via Testcontainers (`PostgresMigrationIntegrationTest` [4], `PersistenceRoundTripIntegrationTest` [1], `SecurityIsolationAndLgpdIntegrationTest` [2]; `postgres:17-alpine`) | **7 testes**, 0 falhas, 0 erros, 0 ignorados |
| Spotless + Checkstyle (`main` e `test` em `:domain` e `:app`) | **0 erros e 0 avisos** |
| PITest (`:domain:pitest`, mutadores `STRONGER`) | **497 mutações geradas, 474 mortas (95%)**, 23 sobreviventes, **0 sem cobertura**, *test strength* **95%**, cobertura de linha **99%** (990/1005), piso mínimo configurado (`mutationThreshold`) mantido em **95%** |
| Empacotamento (`:app:bootJar`) | **Gerado** (`app/build/libs/app-0.1.0-SNAPSHOT.jar`, 63.743.307 bytes) |

## 3. O que Está Pronto e Provado

- **Fase 0** concluída em `fase-0/fundacao` (`369ce77`, `docs/revisoes/fase-0.md`).
- **Fase 1 (Domínio Matemático Puro)** concluída em `fase-1/dominio-matematico` (`1f43fe7`, `docs/revisoes/fase-1.md`), com refinamento na Fase 2 em `StockProjectionEngine` garantindo precedência `effectiveDate -> MetricSource.precedence() -> version -> profileId` na mesma data de vigência e base completa também em `EXCEEDS_HORIZON`.
- **Fase 2 (Persistência, Segurança e LGPD)** concluída em `com.tratocerto.app` (`docs/ROADMAP.md`, `docs/DECISIONS.md` ADR-011):
  - **Flyway `V2__core_persistence_schema.sql`** validado contra `postgres:17-alpine` com `spring.jpa.hibernate.ddl-auto=validate` e `spring.jpa.open-in-view=false`: `producers`, `app_users`, `products`, `stock_accounts` (com validação de datas sazonais válidas), `stock_events`, `herd_events` (com FK composta impedindo referência cruzada entre produtores), `consumption_metric_profiles` (com binding estrito entre `scope_type`, `author` e `metric_source`), `consumption_metric_brackets` e `lgpd_consent_events`.
  - **Imutabilidade append-only garantida em banco e JPA:** triggers `BEFORE UPDATE OR DELETE` (`FOR EACH ROW`) e `BEFORE TRUNCATE` (`FOR EACH STATEMENT`) nas 5 tabelas append-only + `Persistable<String>` nas entidades com `@Id` atribuído rejeitando qualquer duplicata silenciosa.
  - **Orquestração e escrita segura (`com.tratocerto.app.service`):** `StockProjectionApplicationService` delega 100% do cálculo ao `domain` (incluindo pré-carregamento em lote na fila do vendedor e consulta única `findConsentedById`); `StockWriteService` separa fluxos de vendedor e produtor, serializa alterações concorrentes via locks pessimistas e valida `HerdTimeline.stateOn(...)` antes de gravar eventos de rebanho; `LgpdConsentService` registra concessões/revogações append-only sob lock do produtor com formatação em `America/Sao_Paulo`.
  - **Segurança Spring Security e Isolamento HTTP 404 (`com.tratocerto.app.security`, `com.tratocerto.app.web`):** sessões *stateful* com `BCryptPasswordEncoder`, CSRF ativo, separação entre `ROLE_SELLER` (`/vendedor/**`) e `ROLE_PRODUCER` (`/produtor/**`), `GlobalExceptionHandler` + `error-404.html` / `error.html` sem Whitelabel nem PII, e zero segredos versionados.
  - **Provas de integração em PostgreSQL real:** migrações `V1`/`V2`, rejeição de `UPDATE`/`DELETE`/`TRUNCATE` nas 5 tabelas append-only, round-trip exato com `domain` (`CLIENT_OVERRIDE`, `MEASURED_CHECK`, `adLibitum`, transferência entre lotes sem dupla contagem, inconsistência visível), rejeição de `eventId` duplicado e `HerdTimeline` inválida, login/logout/`enabled=false`, CSRF, escape XSS e **HTTP 404** tanto em acesso cruzado entre produtores quanto na ausência/revogação de consentimento LGPD.
- Revisão adversarial da Fase 2 (3 lentes + cético: 25 itens avaliados, todos os Crítico/Alto/Médio sobreviventes corrigidos) registrada em `docs/revisoes/fase-2.md`.

## 4. Em Andamento Agora

- Nenhum trabalho de código em andamento; Fase 2 concluída.

## 5. Próximos Passos e Pontos em Aberto

- **Próximo passo autorizado pelo Roadmap:** **Fase 3 — A tela do vendedor** (`docs/ROADMAP.md`):
  - Evoluir `ROLE_SELLER` em Thymeleaf SSR leve (`SellerStockController` e formulários SSR com CSRF) consumindo os serviços da Fase 2:
    - Fila operacional de reposição ordenada por urgência e data (`sellerReorderQueue`).
    - Telas/formulários de lançamento de compra vs entrega (`recordSellerStockEvent`), declaração/eventos de rebanho pelo vendedor (`recordHerdEvent`), conferência física e configuração/edição de métricas de consumo por peso (`saveSellerMetricProfileVersion`: aceitar padrões de referência, customizar por faixa na loja e sobrescrever por cliente/lote com proveniência visível).
    - Fluxo explícito de resolução para `UNRESOLVED_INCONSISTENCY`.
- **Calibrações futuras não bloqueantes (`docs/PRODUCT_SPEC.md` §7):** valores numéricos típicos de prazo de entrega da loja e folga de segurança (a alinhar com o parceiro do usuário) e catálogo inicial de produtos na Fase 3.
- **Pendência fora do escopo inicial:** canais externos de aviso (WhatsApp/SMS/e-mail) exigem ADR aprovado pelo usuário antes de implementação.
- **Melhorias de endurecimento planejadas para Fases posteriores (`docs/revisoes/fase-2.md`):** invalidação ativa de sessões quando `app_users.enabled` mudar para `false` (`F2-18`, Fase 7) e evolução de versão única por perfil na UI do vendedor (`F2-19`, Fase 3).

## 6. Decisões da Conversa Incorporadas

- Nome definitivo **`TratoCerto`** (ADR-007), *single-store* com isolamento HTTP 404, entrada dupla vendedor/produtor com papéis e consentimento LGPD revogável (ADR-009 e ADR-011), exibição exata de embalagens (ADR-008), VPS Linux Docker alvo (ADR-010), adendos datados em ADR-004 (piso PITest em **95%**) e ADR-006 (sobrescrita no cliente e precedência temporal).
- **Preferência explícita de continuidade:** quando o usuário pedir ao Codex um chat para o TratoCerto, crie-o dentro do projeto correspondente à pasta deste checkout e confirme o vínculo conforme [AGENTS.md](../AGENTS.md). Ao sugerir a troca, ofereça a opção clicável quando disponível e mantenha o prompt pronto para copiar.

## 7. Validação da continuidade no Codex em 2026-12-04

A regra de encaminhamento foi revisada nos quatro Markdown de continuidade. `git diff --check` e a checagem dos links locais passaram. A consulta ao Codex retornou a pasta agregadora, mas não o cadastro individual da pasta `Cocho`. Até haver um cadastro inequívoco, ofereça o prompt para abertura dentro do projeto correto.

O coordenador executou `.\gradlew.bat clean check pitest bootJar` com código 0 e 44 testes (37 de domínio e 7 do app, sem falhas, erros ou casos ignorados). PITest gerou 497 mutações, com 472 eliminadas, 2 com timeout, 23 sobreviventes e nenhuma sem cobertura. O resumo de 474/497 inclui os timeouts. A alteração foi documental.
