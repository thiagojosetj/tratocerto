# Revisão Adversarial — Fase 7 (Endurecimento)

Revisão executada com três lentes independentes (**Lente 1**: Segurança, LGPD e Operação/Backup; **Lente 2**: Acessibilidade WCAG 2.1 AA, Honestidade dos Números e Clareza do Runbook; **Lente 3**: Arquitetura, Pureza do `domain` e Qualidade dos Testes) sobre `git diff fase-6/historico-relatorio..HEAD`, seguida de passagem cética sobre os 26 achados levantados.

- **Resumo consolidado (26 itens das 3 lentes consolidados pelo Cético em 22 grupos `F7-01`..`F7-22`):**
  - **0 Críticos**, **0 Altos**
  - **6 Médios sobreviventes** (`F7-02`, `F7-05`, `F7-12`, `F7-14`, `F7-19`, `F7-20`) → **todos corrigidos na Fase 7**
  - **11 Baixos sobreviventes** (`F7-03`, `F7-06`, `F7-09`, `F7-10`, `F7-11`, `F7-13`, `F7-15`, `F7-17`, `F7-18`, `F7-21`, mais `F7-08` residual aceito) → **10 corrigidos agora** e `F7-08` registrado como risco residual aceito
  - **5 Parcialmente Refutados** (`F7-01`, `F7-04`, `F7-07`, `F7-16`, `F7-22`) → ajustes pontuais aplicados nos 3 primeiros; orçamento HTML sem somar CSS (`32 KB` para ativo dinâmico) e contexto de `FixedClockConfig` documentados abaixo

---

## 1. Achados Corrigidos na Fase 7

| ID | Lente(s) | Severidade Final (Cético) | Origem | Achado e Evidência | Correção Aplicada |
|---|---|---|---|---|---|
| `F7-02` | L1, L2 | **Médio** | `introduzido pelo diff` | `scripts/restore-postgres.sh` apenas avisava caso `.sha256` faltasse e não retornava erro se `triggers_append_only != 12` ou se houvesse falha no histórico Flyway; `docs/BACKUP_RESTORE.md` omitia `(cd ...)` para `sha256sum -c` e comando de contagem na origem. | `restore-postgres.sh` passou a exigir `.sha256` e `flyway_schema_history` válidos (salvo opt-in explícito) além de `triggers_append_only = 12` sob falha (`exit 1`); `docs/BACKUP_RESTORE.md` recebeu o comando de contagem na origem e `(cd ... && sha256sum -c ...)`. |
| `F7-05` | L1, L3 | **Médio** | `introduzido pelo diff` | `ActiveUserSessionEnforcementFilter` estava registrado após `SecurityContextHolderFilter`, antes de `HeaderWriterFilter`; quando encerrava a sessão com `302 /login?disabled`, os cabeçalhos defensivos não eram emitidos na resposta `302`. | Registrado `ActiveUserSessionEnforcementFilter` após `HeaderWriterFilter.class` em `SecurityConfig` e validados todos os cabeçalhos defensivos também no `302 /login?disabled`, em `/` e em `/login`. |
| `F7-12` | L2 | **Médio** *(ajustado de Alto)* | `introduzido pelo diff` | Passo 4 de `docs/BACKUP_RESTORE.md` testava bloqueio `append-only` com `DELETE ... WHERE event_id = 'inexistente-teste'`, que casa 0 linhas e retorna sucesso sem acionar trigger `FOR EACH ROW`. | Substituído no runbook por `TRUNCATE TABLE stock_events;` (`FOR EACH STATEMENT`, rejeitado sempre por `reject_append_only_mutation()`) e revalidado no ensaio prático Docker CLI. |
| `F7-14` | L2 | **Médio** | `pré-existente` | Borda de `.filter-pill` em `tratocerto.css` usava `--border` (`#d7ddd1`) sobre `#ffffff` (**1,39:1**), abaixo de 3:1 (WCAG 2.1 SC 1.4.11). | Escurecida para `#6f7c68` (**4,41:1**) em `tratocerto.css` e registrada na matriz de `docs/ACESSIBILIDADE_REVISAO.md`. |
| `F7-19` | L3 | **Médio** | `introduzido pelo diff` | Teste de `F2-18` checava apenas 2 diretivas CSP e não testava reenvio da referência de sessão invalidada, `POST` com CSRF nem revogação ao vivo em `ROLE_SELLER`. | Ampliado `SecurityIsolationAndLgpdIntegrationTest` cobrindo todas as diretivas CSP restritivas, reenvio da sessão invalidada, `POST /produtor/consentimento` com sessão desativada e revogação ao vivo em `ROLE_SELLER`. |
| `F7-20` | L3 | **Médio** | `introduzido pelo diff` | `AccessibilityAndHardeningIntegrationTest` exercitava 17 de 18 páginas (faltava `error.html`), não testava `/vendedor/avisos?filtro=REPOSICAO`, estados de `login.html`, flashes nem validação genérica de `<label>`/`aria-label`. | Ampliado `AccessibilityAndHardeningIntegrationTest` cobrindo `error.html` (400), `/vendedor/avisos?filtro=REPOSICAO`, estados de `login.html`, flash pós-POST e asserção genérica para todos `<input>`/`<select>`/`<textarea>`. |
| `F7-01` | L1 | **Baixo** *(parcialmente refutado de Médio)* | `introduzido pelo diff` | `restore-postgres.sh` checava apenas `pg_tables` em `public`, ignorando objetos não-tabela em `public` ou tabelas fora de `public`. | Consulta de destino vazio ampliada para checar `pg_tables` em todos schemas não-sistema + objetos de usuário em `public` (`pg_class` / `pg_proc`). |
| `F7-03` | L1 | **Baixo** | `introduzido pelo diff` | `backup-postgres.sh` usava mesmo segundo sem checar colisão antes da escrita e escrevia `.sha256` diretamente no destino após `mv` do `.dump`. | Validado utilitário SHA-256 antes do dump, usados arquivos temporários com PID (`$$`), bloqueada sobrescrita por colisão e gravado checksum atômico antes de promover o par `.dump` + `.dump.sha256`. |
| `F7-04` | L1 | **Baixo** *(parcialmente refutado)* | `introduzido pelo diff` | `backup-postgres.sh` silenciava falha de `chmod 700` e `docs/BACKUP_RESTORE.md` fazia `unset PGPASSWORD` antes do passo manual seguinte. | `backup-postgres.sh` agora falha explicitamente se `chmod 700` falhar; `docs/BACKUP_RESTORE.md` passa `-e PGPASSWORD` antes do `unset`. |
| `F7-06` | L1, L3 | **Baixo** | `introduzido pelo diff` | `shouldNotFilter` comparava prefixo bruto com `getRequestURI().startsWith(...)`. | Substituído por `PathPatternRequestMatcher.withDefaults().matcher("/css/**")` em `ActiveUserSessionEnforcementFilter`. |
| `F7-07` | L1 | **Baixo** *(parcialmente refutado de Médio)* | `introduzido pelo diff` | `application.properties` falha fechado (`none` e `COOKIE_SECURE:false` em HTTP local), mas `docs/LGPD_REVISAO.md` recomendava `framework` sem alertar sobre ausência de `trustedProxies`. | Documentada em `docs/LGPD_REVISAO.md` a recomendação de `TRATOCERTO_FORWARD_HEADERS_STRATEGY=native` e isolamento em `127.0.0.1` atrás do proxy HTTPS. |
| `F7-09` | L1 | **Baixo** | `introduzido pelo diff` | `docs/LGPD_REVISAO.md` citava `InAppAlertApplicationService` em vez de `InAppAlertService`. | Corrigido para `InAppAlertService` / `SellerAlertController`. |
| `F7-10` | L1 | **Baixo** | `introduzido pelo diff` | `docs/LGPD_REVISAO.md` associava `/vendedor/estoques/{id}/metricas` também a `SellerMetricsController`. | Corrigido atribuindo exclusivamente a `SellerStockController`. |
| `F7-11` | L1 | **Baixo** *(ajustado de Médio)* | `introduzido pelo diff` | `docs/LGPD_REVISAO.md` citava prova automatizada de HTTP `405` sem haver teste de `405`. | Adicionado teste explícito de HTTP `405` (`DELETE /produtor/consentimento`) em `SecurityIsolationAndLgpdIntegrationTest`. |
| `F7-13` | L2 | **Baixo** *(ajustado de Médio)* | `introduzido pelo diff` | `docs/BACKUP_RESTORE.md` omitia limites de `~/.pgpass` em container, pré-requisitos (`docker`/`psql`/permissão) e tabela completa de variáveis. | Incluídas seção de pré-requisitos e tabela completa de variáveis de ambiente para modo container e modo host. |
| `F7-15` | L2 | **Baixo** | `introduzido pelo diff` | `.skip-link` em `producer-layout.html`/`seller-layout.html` ficava dentro de `<header class="topbar">`, sob `.topbar a:focus-visible`. | Movido `.skip-link` para antes de `<header class="topbar">` via `<th:block>` e ajustado seletor `.topbar a:not(.skip-link):focus-visible`. |
| `F7-17` | L2 | **Baixo** | `introduzido pelo diff` | Contador do menu concatenava `Avisos1 pendentes` sem espaço nem singular/plural. | Adicionado espaço antes de `.nav-badge` (mantendo `class="nav-badge">N<`) e singular/plural no `.sr-only`. |
| `F7-18` | L3 | **Baixo** *(ajustado de Médio)* | `introduzido pelo diff` | `BackupAndRestoreIntegrationTest` testava `UPDATE`/`DELETE`/`TRUNCATE` em 2 das 6 tabelas append-only sem checar `"append-only"` na `SQLException`. | Estendido para testar as **6 tabelas append-only** no banco restaurado e asserir `"append-only"` em cada `SQLException`. |
| `F7-21` | L3 | **Baixo** | `introduzido pelo diff` | `BackupAndRestoreIntegrationTest` não conferia o mesmo digest SHA-256 no destino nem valores nominais em todas as tabelas/histórico multi-evento LGPD. | Validado `sha256sum` no container destino, histórico `GRANTED` + `REVOKED` e valores restaurados em todas as tabelas de negócio. |

---

## 2. Itens Residuais Aceitos e Refutados pelo Cético

| ID | Lente(s) | Classificação do Cético | Severidade | Justificativa Factual |
|---|---|---|---|---|
| `F7-08` | L1, L3 | **Sobrevivente (Risco Residual Aceito)** | **Baixo** | `SecurityConfig` usa `style-src 'self' 'unsafe-inline'` devido a ~35 atributos `style="..."` estáticos pré-existentes em templates anteriores à Fase 7; com `script-src 'none'` e auto-escape do Thymeleaf, não há risco de script. Migração visual dedicada permanece como melhoria futura segura. |
| `F7-16` | L2 | **Parcialmente Refutado (Residual)** | **Baixo** | Rótulos curtos nos cards (`"Abrir estoque e premissas"`, `aria-label="Observação opcional da ciência"`, `"Registrar ciência"`) mantêm contexto do `<article>`/`<h3>` conforme WCAG SC 2.4.4 e preservam folga no orçamento de `32 KB` em 3G rural. |
| `F7-22` | L3 | **Parcialmente Refutado (Residual / Refutado)** | **Baixo** | A duplicação de `FixedClockConfig` ocorre em 7 classes de integração (5 pré-existentes) e pode ser centralizada em refatoração opcional futura de testes; a crítica ao orçamento de `32 KB` sem somar CSS foi **refutada**, pois `tratocerto.css` (~10 KB) é ativo estático cacheável à parte enquanto o limite de `32 KB` mede o HTML dinâmico por página. |

---

## 3. Parecer Final da Fase 7

**Aprovado** — Zero achados Críticos ou Altos; todos os 6 Médios sobreviventes e 10 dos 11 Baixos corrigidos e verificados em PostgreSQL real (Testcontainers), ensaio Docker CLI repetível, suíte de segurança/LGPD, suíte de acessibilidade WCAG 2.1 AA e portão verde `./gradlew clean check pitest bootJar`.
