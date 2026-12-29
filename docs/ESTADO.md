# ESTADO.md — Estado Atual e Passagem de Bastão

> Atualizado apenas com fatos verificados no passado. Um chat novo deve conseguir continuar lendo `AGENTS.md`, `COORDENACAO.md`, este arquivo e os documentos canônicos referenciados (`docs/DECISIONS.md`, `docs/ROADMAP.md` e `docs/PRODUCT_SPEC.md`).

## 1. Branch e Git

- **Branch atual:** `endurecimento/pos-fase-7-producao` (ramificada de `fase-7/endurecimento` `ee41e89`, acumulando as entregas enquanto os PRs #1–#5 para `main` aguardam revisão/decisão de merge).
- **Remoto GitHub (`origin`):** `git@github.com:thiagojosetj/tratocerto.git` (`https://github.com/thiagojosetj/tratocerto`, repositório público).
- **Fluxo Git autorizado pelo usuário em 2026-12-04:** Commits e push contínuo em branches de fase/feature com abertura de PR para `main` a cada entrega (sem push direto em `main` e sem merge automático sem autorização explícita).
- **Alterações locais pré-existentes preservadas no working tree:** `AGENTS.md`, `COORDENACAO.md`, `docs/PROMPT_COORDENADOR.md` e `CLAUDE.md` (não incluídas nos commits).
- **Estado do repositório:** Todas as 8 fases planejadas no `docs/ROADMAP.md` (Fases 0 a 7) e o ciclo de endurecimento pós-Fase 7 (fechamento de `F7-08`, `F7-22`, `F6-16`, pilha Docker/Caddy `ADR-010`, CI GitHub Actions, `README.md` e revisão adversarial `docs/revisoes/pos-fase-7.md`) estão concluídos e validados pelo portão verde completo, prontos para o PR #6 para `main`.

## 2. Último Portão Verde Executado

Comando executado após a última alteração de código e testes: `.\gradlew.bat clean check pitest bootJar` — **código de saída 0** (`BUILD SUCCESSFUL`).

| Verificação | Resultado Verificado |
|---|---|
| `domain` — Testes unitários (`BusinessTimeTest` [3], `ConsumptionHistoryReportEngineTest` [10], `ConsumptionMetricProfileTest` [4], `HerdTimelineTest` [6], `InAppAlertEvaluatorTest` [6], `MassAndPackagingTest` [4], `PhysicalCheckReconcilerTest` [7], `PreconditionsTest` [4], `SeasonCalendarTest` [3], `StockProjectionEngineTest` [8]) | **55 testes**, 0 falhas, 0 erros, 0 ignorados |
| `domain` — Pureza (`checkDomainPurity`) | **Passou** (0 dependências externas em `compileClasspath`, `runtimeClasspath`, `annotationProcessor` e `testAnnotationProcessor`; apenas JUnit 5/opentest4j/apiguardian em teste) |
| `app` — Unitário (`DecimalInputParserTest` [4]) + Integração PostgreSQL real via Testcontainers (`AccessibilityAndHardeningIntegrationTest` [1], `BackupAndRestoreIntegrationTest` [1], `ConsumptionHistoryReportIntegrationTest` [3], `InAppAlertsIntegrationTest` [3], `PersistenceRoundTripIntegrationTest` [1], `PostgresMigrationIntegrationTest` [4], `ProducerPortalIntegrationTest` [2], `SecurityIsolationAndLgpdIntegrationTest` [3], `SellerPortalIntegrationTest` [2]; `postgres:17-alpine`, **4 `HikariPool`s** compartilhados) | **24 testes**, 0 falhas, 0 erros, 0 ignorados |
| Spotless + Checkstyle (`main` e `test` em `:domain` e `:app`) | **0 erros e 0 avisos** |
| PITest (`:domain:pitest`, mutadores `STRONGER`) | **937 mutações geradas, 894 mortas (95%)**, **0 sem cobertura**, *test strength* **95%**, cobertura de linha **99%** (1961/1977), `ConditionalsBoundaryMutator` **97%**, `MathMutator`/`EmptyObjectReturnValsMutator`/`NullReturnValsMutator` **100%**, piso mínimo (`mutationThreshold`) mantido em **95%** |
| Empacotamento (`:app:bootJar`) | **Gerado** (`app/build/libs/app-0.1.0-SNAPSHOT.jar`, 63.987.292 bytes) |
| Docker / Compose / CI | `docker compose -f deploy/docker-compose.yml config -q` positivo (`exit 0`) e negativo/*fail-closed* (`exit 1`); `Dockerfile` multi-stage validado (`root:root 444` em `/app/app.jar`, usuário `uid=100(tratocerto)`); primeiro run real do GitHub Actions verde (`52409676803` em `714ef16`, 2m 41s) |

## 3. O que Está Pronto e Provado

- **Fase 0** concluída em `fase-0/fundacao` (`369ce77`, `docs/revisoes/fase-0.md`).
- **Fase 1 (Domínio Matemático Puro)** concluída em `fase-1/dominio-matematico` (`1f43fe7`, `docs/revisoes/fase-1.md`).
- **Fase 2 (Persistência, Segurança e LGPD)** concluída em `fase-2/persistencia` (`f7df8bc` / `4770767`, `docs/revisoes/fase-2.md`).
- **Fase 3 (A Tela do Vendedor)** concluída em `fase-3/tela-vendedor` (`7674885`, PR #1 aberto e revisado, `docs/revisoes/fase-3.md`).
- **Fase 4 (A Visão do Produtor)** concluída em `fase-4/visao-produtor` (`2055b61`, PR #2 aberto e revisado, `docs/revisoes/fase-4.md`).
- **Fase 5 (Avisos Internos no Aplicativo)** concluída em `fase-5/avisos-internos` (`ae7e2aa`, PR #3 aberto e revisado, `docs/revisoes/fase-5.md`).
- **Fase 6 (Histórico e Relatório Comparativo)** concluída em `fase-6/historico-relatorio` (`1d43afa`, PR #4 aberto e revisado, `docs/revisoes/fase-6.md`).
- **Fase 7 (Endurecimento)** concluída em `fase-7/endurecimento` (`ee41e89`, PR #5 aberto e revisado, `docs/ROADMAP.md`, `docs/revisoes/fase-7.md`).
- **Endurecimento Pós-Fase 7 e Empacotamento de Produção (`endurecimento/pos-fase-7-producao`, PR #6):**
  - **Fechamento de `F7-08` (`ef3b7d6`):** todos os 37 atributos `style="..."` inline migrados dos 12 templates para `tratocerto.css`; CSP endurecida para `style-src 'self'` sem `'unsafe-inline'`; `AccessibilityAndHardeningIntegrationTest` reforçado com regex case-insensitive `(?:<style\b|\bstyle\s*=)`.
  - **Fechamento de `F7-22` (`21b0aa6`):** `FixedBusinessClockTestConfig` compartilhada entre as suítes de integração (redução de 9 para **4 `HikariPool`s**).
  - **Fechamento de `F6-16` (`c9e866d`):** extração de `DomainMathSupport` puro no `domain` (zero dependências externas) e reforço dos testes unitários de borda/overflow (`Math.addExact`/`Math.subtractExact`, `PhysicalCheckReconcilerTest`, `HerdTimelineTest`, `InAppAlertEvaluatorTest`, `ConsumptionHistoryReportEngineTest`).
  - **Pilha VPS Linux Docker + Caddy HTTPS (`ADR-010`) e CI (`714ef16`):** `Dockerfile` multi-stage não-root (`/app/app.jar` `root:root 444`), `deploy/docker-compose.yml` (`postgres` interno, `app` `read_only` + `tmpfs: /tmp:nosuid,nodev,size=64m` + `cap_drop: ALL`, `caddy` HTTPS automático, rotação de logs `json-file`), `deploy/Caddyfile.example`, `deploy/.env.example` *fail-closed*, `.github/workflows/ci.yml` (`persist-credentials: false`, `sh -n`, `docker compose config -q`, portão verde completo) e `docs/DEPLOY_VPS.md` (rollback com tag imutável, `cron` + `age`, provisionamento BCrypt respeitando `chk_app_users_role_producer`).
  - **Documentação e revisão adversarial (`docs/revisoes/pos-fase-7.md`):** criação de `README.md` na raiz, `spring.web.locale=pt_BR` (`fixed`), revisão 3 lentes + cético sobre `fase-7/endurecimento..HEAD` (0 Críticos, 0 Altos, 3 Médios corrigidos, 18 Baixos corrigidos e 7 Baixos/Residuais aceitos com justificativa).

## 4. Acompanhamento no Jira (`TRATO` / `TRATO-1`)

- **`TRATO-2`** (`Testes`, High): acompanha a revisão e decisão de integração dos PRs cumulativos abertos (#1–#5 já revisados formalmente com comentários técnicos; PR #6 em atualização final; merge aguarda autorização explícita do usuário).
- **`TRATO-4`** (`Testes`, Medium): Fase 6 concluída com PR #4 aberto e evidências registradas.
- **`TRATO-3`** (`Testes`, Low): Fase 7 — Endurecimento concluída na branch `fase-7/endurecimento` com PR #5 aberto e evidências registradas.
- **Endurecimento pós-Fase 7 / Docker / CI / README (PR #6):** sincronizado em `TRATO` (pai `TRATO-1`, rótulo `tratocerto`) após confirmação do CI verde no GitHub Actions.

## 5. Próximos Passos e Pontos em Aberto

- **Conclusão do roadmap inicial e endurecimento de produção:** Fases 0–7 e preparação Docker/CI/README estão implementadas, revisadas e validadas local e remotamente.
- **Decisão pendente com o usuário (não executar sem autorização):** revisão, aprovação e merge dos PRs abertos (#1 a #6) para `main` (cumulativos em cadeia até `endurecimento/pos-fase-7-producao`).
- **Calibrações futuras fora do escopo automático (`docs/PRODUCT_SPEC.md` §7):** catálogo inicial de produtos da loja, prazos padrão de entrega e folga de segurança (requer definição do usuário/parceiro antes de eventual seed sem segredos).
- **Pendências fora do escopo inicial (exigem ADR aprovado):** canais externos de aviso (WhatsApp/SMS/e-mail), endpoint dedicado `/healthz` de *readiness* sem Actuator e provisão/publicação real em VPS Linux Docker (`ADR-010`).

## 6. Decisões da Conversa Incorporadas

- Nome definitivo **`TratoCerto`** (ADR-007), *single-store* com isolamento HTTP 404, entrada dupla vendedor/produtor com papéis e consentimento LGPD revogável (ADR-009 e ADR-011), exibição exata de embalagens (ADR-008), VPS Linux Docker alvo (ADR-010), adendos datados em ADR-004 (piso PITest em **95%**) e ADR-006 (sobrescrita no cliente e precedência temporal).
- Repositório público `thiagojosetj/tratocerto` no GitHub com push contínuo em branches de fase e abertura de PRs para `main`.
