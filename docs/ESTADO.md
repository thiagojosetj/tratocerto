# ESTADO.md — Estado Atual e Passagem de Bastão

> Atualizado apenas com fatos verificados no passado. Um chat novo deve conseguir continuar lendo `AGENTS.md`, `COORDENACAO.md`, este arquivo e os documentos canônicos referenciados (`docs/DECISIONS.md`, `docs/ROADMAP.md` e `docs/PRODUCT_SPEC.md`).

## 1. Branch e Git

- **Branch atual:** `fase-7/endurecimento` (ramificada de `fase-6/historico-relatorio` `1d43afa`, acumulando as entregas enquanto os PRs #1–#4 para `main` aguardam revisão/decisão de merge).
- **Remoto GitHub (`origin`):** `git@github.com:thiagojosetj/tratocerto.git` (`https://github.com/thiagojosetj/tratocerto`, repositório público).
- **Fluxo Git autorizado pelo usuário em 2026-12-04:** Commits e push contínuo em branches de fase/feature com abertura de PR para `main` a cada entrega (sem push direto em `main` e sem merge automático sem autorização explícita).
- **Alterações locais pré-existentes preservadas no working tree:** `AGENTS.md`, `COORDENACAO.md`, `docs/PROMPT_COORDENADOR.md` e `CLAUDE.md` (não incluídas nos commits da Fase 7).
- **Estado do repositório:** Todas as 8 fases planejadas no `docs/ROADMAP.md` (Fases 0 a 7) foram concluídas e validadas pelo portão verde completo, com a Fase 7 pronta para push em `origin/fase-7/endurecimento` e abertura do PR #5 para `main`.

## 2. Último Portão Verde Executado

Comando executado após a última alteração de código e testes: `.\gradlew.bat clean check pitest bootJar` — **código de saída 0** (`BUILD SUCCESSFUL`).

| Verificação | Resultado Verificado |
|---|---|
| `domain` — Testes unitários (`BusinessTimeTest` [3], `ConsumptionHistoryReportEngineTest` [9], `ConsumptionMetricProfileTest` [4], `HerdTimelineTest` [5], `InAppAlertEvaluatorTest` [5], `MassAndPackagingTest` [4], `PhysicalCheckReconcilerTest` [6], `PreconditionsTest` [4], `SeasonCalendarTest` [3], `StockProjectionEngineTest` [8]) | **51 testes**, 0 falhas, 0 erros, 0 ignorados |
| `domain` — Pureza (`checkDomainPurity`) | **Passou** (0 dependências externas em `compileClasspath`, `runtimeClasspath`, `annotationProcessor` e `testAnnotationProcessor`; apenas JUnit 5/opentest4j/apiguardian em teste) |
| `app` — Unitário (`DecimalInputParserTest` [4]) + Integração PostgreSQL real via Testcontainers (`AccessibilityAndHardeningIntegrationTest` [1], `BackupAndRestoreIntegrationTest` [1], `ConsumptionHistoryReportIntegrationTest` [3], `InAppAlertsIntegrationTest` [3], `PersistenceRoundTripIntegrationTest` [1], `PostgresMigrationIntegrationTest` [4], `ProducerPortalIntegrationTest` [2], `SecurityIsolationAndLgpdIntegrationTest` [3], `SellerPortalIntegrationTest` [2]; `postgres:17-alpine`) | **24 testes**, 0 falhas, 0 erros, 0 ignorados |
| Spotless + Checkstyle (`main` e `test` em `:domain` e `:app`) | **0 erros e 0 avisos** |
| PITest (`:domain:pitest`, mutadores `STRONGER`) | **951 mutações geradas, 902 mortas (95%)**, **0 sem cobertura**, *test strength* **95%**, cobertura de linha **99%** (1957/1976), piso mínimo (`mutationThreshold`) mantido em **95%** |
| Empacotamento (`:app:bootJar`) | **Gerado** (`app/build/libs/app-0.1.0-SNAPSHOT.jar`, 63.986.862 bytes) |

## 3. O que Está Pronto e Provado

- **Fase 0** concluída em `fase-0/fundacao` (`369ce77`, `docs/revisoes/fase-0.md`).
- **Fase 1 (Domínio Matemático Puro)** concluída em `fase-1/dominio-matematico` (`1f43fe7`, `docs/revisoes/fase-1.md`).
- **Fase 2 (Persistência, Segurança e LGPD)** concluída em `fase-2/persistencia` (`f7df8bc` / `4770767`, `docs/revisoes/fase-2.md`).
- **Fase 3 (A Tela do Vendedor)** concluída em `fase-3/tela-vendedor` (`7674885`, PR #1 aberto, `docs/revisoes/fase-3.md`).
- **Fase 4 (A Visão do Produtor)** concluída em `fase-4/visao-produtor` (`2055b61`, PR #2 aberto, `docs/revisoes/fase-4.md`).
- **Fase 5 (Avisos Internos no Aplicativo)** concluída em `fase-5/avisos-internos` (`ae7e2aa`, PR #3 aberto, `docs/revisoes/fase-5.md`).
- **Fase 6 (Histórico e Relatório Comparativo)** concluída em `fase-6/historico-relatorio` (`1d43afa`, PR #4 aberto, `docs/revisoes/fase-6.md`).
- **Fase 7 (Endurecimento)** concluída em `fase-7/endurecimento` (`docs/ROADMAP.md`, `docs/revisoes/fase-7.md`):
  - **Backup e restauração testados na prática (`TRATO-3`, `docs/BACKUP_RESTORE.md`):**
    - Scripts portáveis para VPS Linux Docker e host (`scripts/backup-postgres.sh`, `scripts/restore-postgres.sh`) com geração/validação obrigatória de SHA-256, `pg_restore --list`, travas explícitas contra sobrescrita de banco não vazio (`0` objetos de usuário/tabelas) e checagem rígida das **12 triggers `append-only`** e histórico Flyway.
    - **Ensaio 1 (Docker CLI real):** containers efêmeros `postgres:17-alpine` com massa 100% sintética comprovando backup, recusa sem `.sha256`, restauração em base descartável, recusa de segunda execução em base não vazia, bloqueio de `TRUNCATE TABLE stock_events` por `reject_append_only_mutation()` e preservação integral da origem.
    - **Ensaio 2 (`BackupAndRestoreIntegrationTest`):** executa `pg_dump` do container gerenciado pelo Spring, verifica SHA-256 dentro de container `postgres:17-alpine` descartável independente, executa `pg_restore --exit-on-error --single-transaction --no-owner --no-privileges`, valida `Flyway.validate()`, confere todas as **12 tabelas** + valores sintéticos + histórico `GRANTED`/`REVOKED`, comprova rejeição `"append-only"` em `UPDATE`/`DELETE`/`TRUNCATE` nas **6 tabelas append-only** e confirma preservação da origem.
  - **Revisão completa de LGPD e segurança (`docs/LGPD_REVISAO.md`):**
    - Encerramento definitivo do achado residual `F2-18` via `ActiveUserSessionEnforcementFilter` + `AppUserRepository.existsByIdAndEnabledTrue` (posicionado após `HeaderWriterFilter` em `SecurityConfig`), invalidando imediatamente sessões ativas de contas `PRODUCER` e `SELLER` desabilitadas (`enabled = false`) tanto em `GET` quanto em `POST` com redirecionamento para `/login?disabled`.
    - Cabeçalhos defensivos (`Content-Security-Policy` com `script-src 'none'` e `frame-ancestors 'none'`, `Referrer-Policy: no-referrer`, `nosniff`, `DENY`, `Cache-Control: no-store`) e propriedades de sessão/cookie em `application.properties` (`http-only`, `same-site=lax`, `timeout=30m`, `TRATOCERTO_COOKIE_SECURE` e `TRATOCERTO_FORWARD_HEADERS_STRATEGY:none`), provados em `SecurityIsolationAndLgpdIntegrationTest` (incluindo HTTP `405`).
  - **Revisão completa de acessibilidade WCAG 2.1 AA (`docs/ACESSIBILIDADE_REVISAO.md`):**
    - Bordas de controles (`<input>`, `<select>` e `.filter-pill`) ajustadas para `#6f7c68` (`4,41:1` sobre `#ffffff`, WCAG SC 1.4.11), foco `:focus-visible` de alto contraste, *skip links* para `#conteudo-principal` fora do `<header>`, `aria-current` em navegação e filtros, `scope="col"` em **todos** os `<th>`, `aria-label` em campos inline, páginas de erro estilizadas (`error.html`, `error-404.html`), zero `<script>` e payload mobile `< 32 KB` validados em `AccessibilityAndHardeningIntegrationTest`.
  - **Revisão adversarial (3 lentes + cético):** registrada em `docs/revisoes/fase-7.md` (22 grupos consolidados: 0 Críticos, 0 Altos, todos os 6 Médios sobreviventes e 10 de 11 Baixos corrigidos; `F7-08` documentado como risco residual aceito de baixa severidade).

## 4. Acompanhamento no Jira (`TRATO` / `TRATO-1`)

- **`TRATO-2`** (`Testes`, High): acompanha a revisão e decisão de integração dos PRs cumulativos abertos (#1–#4 e #5 da Fase 7; merge aguarda autorização explícita do usuário).
- **`TRATO-4`** (`Testes`, Medium): Fase 6 concluída com PR #4 aberto e evidências registradas.
- **`TRATO-3`** (`Em andamento` -> pronto para `Testes`, Low): **Fase 7 — Endurecimento** concluída na branch `fase-7/endurecimento` aguardando envio do PR #5 e atualização final no cartão.

## 5. Próximos Passos e Pontos em Aberto

- **Conclusão do roadmap inicial:** todas as fases planejadas (Fases 0–7) estão implementadas e validadas localmente.
- **Decisão pendente com o usuário (não executar sem autorização):** revisão, aprovação e merge dos PRs abertos (#1, #2, #3, #4 e #5) para `main` (observando que são cumulativos na ordem de fases até `fase-7/endurecimento`).
- **Calibrações futuras fora do escopo automático (`docs/PRODUCT_SPEC.md` §7):** catálogo inicial de produtos da loja, prazos padrão de entrega e folga de segurança (requer definição do usuário/parceiro antes de eventual seed sem segredos).
- **Pendências fora do escopo inicial (exigem ADR aprovado):** canais externos de aviso (WhatsApp/SMS/e-mail) e eventual provisão/publicação real em VPS Linux Docker (ADR-010).

## 6. Decisões da Conversa Incorporadas

- Nome definitivo **`TratoCerto`** (ADR-007), *single-store* com isolamento HTTP 404, entrada dupla vendedor/produtor com papéis e consentimento LGPD revogável (ADR-009 e ADR-011), exibição exata de embalagens (ADR-008), VPS Linux Docker alvo (ADR-010), adendos datados em ADR-004 (piso PITest em **95%**) e ADR-006 (sobrescrita no cliente e precedência temporal).
- Repositório público `thiagojosetj/tratocerto` no GitHub com push contínuo em branches de fase e abertura de PRs para `main`.
