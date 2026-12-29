# Revisão Adversarial — Pós-Fase 7 (Endurecimento, Docker/VPS, CI e README)

**Escopo revisado:** diff cumulativo `fase-7/endurecimento..HEAD` (`ef3b7d6`, `21b0aa6`, `c9e866d`, `714ef16`) + `README.md` na branch `endurecimento/pos-fase-7-producao`.  
**Método:** 3 lentes independentes em paralelo (Segurança/Docker/CI, CSS/Docs/Deploy e Arquitetura/Domínio/Testes) seguidas de triagem adversarial por Cético para eliminar falsos positivos e confirmar severidade real.

## Resumo Consolidado

| Severidade pós-cético | Quantidade | Situação |
|---|---:|---|
| Crítico | 0 | — |
| Alto | 0 | — |
| Médio | 3 | Todos corrigidos (`PF7-01`..`PF7-03`) |
| Baixo / Residual | 25 | 18 corrigidos (`PF7-04`..`PF7-08`, `PF7-12`..`PF7-21`, `PF7-23`, `PF7-24`, `PF7-26`); 7 aceitos com justificativa explícita (`PF7-09`, `PF7-10`, `PF7-11`, `PF7-22`, `PF7-25`, `PF7-27`, `PF7-28`) |

## Tabela de Achados (`PF7-01`..`PF7-28`)

| ID | Severidade | Achado | Decisão / Ação Aplicada |
|---|---|---|---|
| `PF7-01` | Médio | `PhysicalCheckReconcilerTest.enforcesPositiveMinimumWidthWhenScalingNarrowAdLibitumRangeDownward` usava razão `0,5` (`50` vs `51`), sem acionar a guarda `if (maxScaled <= minScaled)` nem asserir `Season.DRY` (`ProportionalToWeight`). | **Corrigido:** contagem ajustada para `29.500 g` (razão `0,25`), colapsando `100`/`101` em `25` e forçando `26`; asserções exatas adicionadas para `FixedPerHead` (`WATERS`) e `ProportionalToWeight` (`DRY`). |
| `PF7-02` | Médio | `docs/DEPLOY_VPS.md` citava rollback por `TRATOCERTO_IMAGE=...`, mas `up -d --build app` sobrescreve `tratocerto:latest` e omitia o redirecionamento para banco/volume restaurado. | **Corrigido:** documentada tag imutável (`tratocerto:<sha>` + `docker tag` de rollback), subida com `--no-build` e atualização de `TRATOCERTO_DB_NAME` após restauração em banco novo. |
| `PF7-03` | Médio | `docs/DEPLOY_VPS.md` mencionava hashes BCrypt em `app_users` sem comando/SQL respeitando `chk_app_users_role_producer`. | **Corrigido:** incluídos comandos seguros de geração BCrypt (sem segredos) e `INSERT` SQL explícito para `SELLER` (`producer_id IS NULL`) e `PRODUCER` (`producers` + `producer_id NOT NULL`). |
| `PF7-04` | Baixo | `DomainMathSupport.computeDivergenceBasisPoints` somava/subtraía `half` sem `Math.addExact`/`Math.subtractExact`. | **Corrigido:** substituído por `Math.addExact(scaled, half)` e `Math.subtractExact(scaled, half)`. |
| `PF7-05` | Baixo | `deploy/Caddyfile.example` duplicava `header_up X-Forwarded-*` (já definidos pelo Caddy 2) e faltava nota sobre `internal-proxies`. | **Corrigido:** removidas linhas redundantes do Caddyfile e adicionada nota sobre `server.tomcat.remoteip.internal-proxies` em `docs/DEPLOY_VPS.md`. |
| `PF7-06` | Baixo | `healthcheck` do `postgres` interpolava variáveis no Compose em vez de expandir dentro do container. | **Corrigido:** alterado para `pg_isready -U "$$POSTGRES_USER" -d "$$POSTGRES_DB"`. |
| `PF7-07` | Baixo | Faltava relatório formal consolidado da revisão pós-Fase 7. | **Corrigido:** este documento (`docs/revisoes/pos-fase-7.md`). |
| `PF7-08` | Baixo | `README.md` omitia os gatilhos `fase-*` e `endurecimento/*` do CI. | **Corrigido:** seção de CI alinhada com `.github/workflows/ci.yml` (incluindo `docker compose config -q`). |
| `PF7-09` | Baixo | Endurecimento adicional do Compose (`tmpfs`, rotação de logs; `cap_drop: ALL` em `postgres`/`caddy` pode quebrar bootstrap/portas 80/443). | **Parcialmente corrigido + residual aceito:** aplicados `tmpfs: /tmp:nosuid,nodev,size=64m` no `app` e `logging` `json-file` (`10m` × `3`) nos 3 serviços; `cap_drop: ALL` em `postgres`/`caddy` mantido como residual aceito para não quebrar inicialização oficial. |
| `PF7-10` | Baixo | `HEALTHCHECK` do container `app` checa apenas *liveness* HTTP (`GET /`), não prontidão do banco. | **Residual aceito (documentado):** explícito em `docs/DEPLOY_VPS.md` §1; endpoint dedicado de *readiness* sem Actuator exigiria ADR separado. |
| `PF7-11` | Baixo | `actions/checkout@v4` sem `persist-credentials: false`; imagens e actions usam tags mutáveis (`@v4`, `21-jre-alpine`, `17-alpine`, `2-alpine`). | **Parcialmente corrigido + residual aceito:** adicionado `persist-credentials: false` em `ci.yml`; fixação por digest SHA-256 fica como endurecimento futuro de supply chain. |
| `PF7-12` | Baixo | Artefatos temporários de backup (`backups/`, `*.dump.*.tmp`, `deploy/Caddyfile.*`) não constavam explicitamente em `.gitignore`/`.dockerignore`. | **Corrigido:** regras adicionadas em ambos mantendo `!deploy/Caddyfile.example`. |
| `PF7-13` | Baixo | Locale padrão da JVM podia responder `Content-Language: en-US` em vez de `pt-BR`. | **Corrigido:** definidos `spring.web.locale=pt_BR` e `spring.web.locale-resolver=fixed` em `application.properties`. |
| `PF7-14` | Baixo | `/app/app.jar` pertencia ao usuário `tratocerto`, permitindo escrita teórica se houvesse execução arbitrária fora de `read_only`. | **Corrigido:** `COPY --chown=root:root` + `RUN chmod 0444 /app/app.jar` no `Dockerfile`. |
| `PF7-15` | Baixo | `deploy/.env.example` trazia valores placeholder preenchidos que impediriam falha imediata do Compose se copiado sem edição. | **Corrigido:** `TRATOCERTO_DOMAIN=` e `TRATOCERTO_DB_PASSWORD=` deixados vazios (*fail-closed*). |
| `PF7-16` | Baixo | Faltavam alertas em `deploy/Caddyfile.example` sobre impacto de HSTS `includeSubDomains` e retenção de logs (LGPD). | **Corrigido:** comentários objetivos adicionados diretamente no exemplo. |
| `PF7-17` | Baixo | `docs/DEPLOY_VPS.md` usava `git clone` via SSH e não avisava sobre criar o arquivo `deploy/Caddyfile` antes do primeiro `up`. | **Corrigido:** alterado para clone HTTPS e adicionado aviso explícito sobre bind-mount de arquivo. |
| `PF7-18` | Baixo | Teste SSR checava apenas `style="` (sensível a caixa e ignorando `<style>`), e o CI não validava `docker compose config -q`. | **Corrigido:** regex case-insensitive `(?:<style\b|\bstyle\s*=)` em `AccessibilityAndHardeningIntegrationTest` e etapa de validação do Compose em `.github/workflows/ci.yml`. |
| `PF7-19` | Baixo | `docs/ESTADO.md` ainda refletia o estado anterior ao endurecimento pós-Fase 7, Docker, CI, README e PR #6. | **Corrigido:** `docs/ESTADO.md` atualizado no mesmo commit com os números exatos do portão verde. |
| `PF7-20` | Baixo | Faltava exemplo mínimo de agendamento (`cron`), cifragem (`age`/`gpg`) e retenção em `docs/DEPLOY_VPS.md`. | **Corrigido:** adicionado trecho mínimo de `cron` + `age` + retenção em `docs/DEPLOY_VPS.md` §4. |
| `PF7-21` | Baixo | `.metric-fieldset` usava cor literal `#d7ddd1` em vez do token `var(--border)`. | **Corrigido:** substituído por `var(--border)` em `tratocerto.css`. |
| `PF7-22` | Baixo | Detalhes estéticos menores pré-existentes no CSS fora do escopo desta entrega. | **Residual aceito:** sem impacto em contraste, acessibilidade ou layout mobile. |
| `PF7-23` | Baixo | `HerdTimelineTest.enforcesDeterministicSameDayPriorityAndEmptyStateOnEarlierDate` não validava `averageWeight()`/`dailyWeightGain()` nem usava quantidades sensíveis à reordenação de eventos. | **Corrigido:** cenário ajustado (`4` cab -> `+6` -> transferir `7` -> remover `2`, que falha se reordenado) com asserções exatas de contagem, peso médio e GMD em `lote-s` e `lote-t`. |
| `PF7-24` | Baixo | `InAppAlertEvaluatorTest.breaksAlertSortTiesByCategoryReorderDateDaysRemainingAndStockKey` tinha variáveis mortas (`moreDays`/`fewerDays`) e não isolava desempate por `stockKey`. | **Corrigido:** variáveis mortas removidas e adicionado caso `sameReorder2dA` vs `sameReorder2dB` com mesma categoria, `reorderDate` e `minDaysRemaining`. |
| `PF7-25` | Baixo | `spring.main.allow-bean-definition-overriding=true` mantido apenas nos testes `@SpringBootTest` que importam `FixedBusinessClockTestConfig`; `PersistenceRoundTripIntegrationTest` não usa MockMvc. | **Residual aceito:** escopo restrito aos testes de integração, sem efeito no artefato de produção. |
| `PF7-26` | Baixo | Faltavam testes de borda em `DomainMathSupport` para `projected < 0`, empates meio-para-cima e overflow `ArithmeticException`. | **Corrigido:** asserções adicionadas em `ConsumptionHistoryReportEngineTest`. |
| `PF7-27` | Baixo | Wrappers privados finos delegando para `DomainMathSupport` em `PhysicalCheckReconciler`/`ConsumptionVariance`. | **Residual aceito:** mantidos por clareza local sem duplicar lógica. |
| `PF7-28` | Baixo | Container PostgreSQL compartilhado de forma estática nos testes de integração (`AbstractPostgresIntegrationTest`). | **Residual aceito:** reduz tempo do portão verde e isola fixtures por IDs únicos; cada classe já valida seu próprio recorte. |

## Verificação Pós-Correção

- Portão verde obrigatório (`.\gradlew.bat clean check pitest bootJar`): código de saída `0`, PITest ≥ `95%`, Spotless e Checkstyle com `0` erros e `0` avisos (números exatos consolidados em [`docs/ESTADO.md`](../ESTADO.md)).
- Validação positiva e negativa (*fail-closed*) do `deploy/docker-compose.yml` e permissão `root:root 444` de `/app/app.jar` verificadas via Docker CLI.
- Pipeline real GitHub Actions validado no PR #6 antes da revisão técnica final.
