# Revisão Completa de LGPD, Privacidade e Endurecimento de Segurança — TratoCerto

Este documento consolida a auditoria de privacidade (LGPD — Lei nº 13.709/2018) e segurança da informação realizada na **Fase 7 — Endurecimento**, cobrindo o modelo de dados, o ciclo de vida do consentimento, o isolamento entre produtores, o encerramento do achado residual `F2-18` e os controles operacionais requeridos antes de operação com dados reais.

---

## 1. Inventário e Minimização de Dados (V1–V3)

O esquema relacional (`V1__init_foundation.sql`, `V2__core_persistence_schema.sql`, `V3__in_app_alerts.sql`) foi auditado campo a campo quanto ao princípio da necessidade/minimização:

| Tabela | Dados Armazenados | Dados Sensíveis / PII Direta | Proteção / Observações |
|---|---|---|---|
| `producers` | `id` opaco, `operational_label` (rótulo operacional), `created_at` | **Ausente** (sem CPF/CNPJ, telefone, endereço, e-mail ou nome civil obrigatório) | Identificador opaco usado em URLs, logs e projeções. |
| `app_users` | `id`, `username`, `password_hash` (BCrypt), `role`, `producer_id`, `enabled`, `created_at` | Credencial apenas como hash BCrypt (`PasswordEncoder`) | Restrição relacional garante `producer_id NOT NULL` para `PRODUCER` e `NULL` para `SELLER`; `F2-18` invalida sessão imediatamente se `enabled = false`. |
| `products` | `id`, `name`, `packaging_label`, `packaging_type`, `packaging_unit_grams` | Nenhum | Dados comerciais da loja (massa inteira em `BIGINT`). |
| `stock_accounts` | `id`, `producer_id`, `product_id`, `trough_id`, prazos e calendário sazonal | Nenhum | Chave única `(producer_id, product_id, trough_id)` garante isolamento de cochos. |
| `stock_events` | `event_id`, `stock_account_id`, `event_type`, datas, `mass_grams`, embalagem, `author`, `recorded_at` | Nenhum | Tabela `append-only` protegida por triggers contra `UPDATE`/`DELETE`/`TRUNCATE`. |
| `herd_events` | `event_id`, `producer_id`, lote, cabeças, `average_weight_grams`, `daily_weight_gain_grams`, `reason` | Nenhum | FK composta `(stock_account_id, producer_id)` impede referência cruzada entre produtores no banco. |
| `consumption_metric_profiles` / `consumption_metric_brackets` | `profile_id`, `version`, `scope_type`, origem, descrição, faixas | Nenhum | `chk_metric_scope` impede gravar `CLIENT_OVERRIDE` ou `MEASURED_CHECK` no escopo global da loja. |
| `lgpd_consent_events` | `id`, `producer_id`, `status` (`GRANTED`/`REVOKED`), `author` (`PRODUCER`), `note`, `recorded_at` | Nenhum (apenas decisão e observação higienizada) | Tabela `append-only` com bloqueio de `UPDATE`/`DELETE`/`TRUNCATE`; decisão mais recente por `id DESC` sob lock pessimista do produtor. |
| `alert_acknowledgements` | `stock_account_id`, `recipient_role`, `acknowledged_by_user_id`, categoria, fingerprint, `note` | Nenhum | FK composta `(acknowledged_by_user_id, recipient_role)` impede ciência forjada com papel divergente. |

---

## 2. Consentimento LGPD Explícito, Fail-Closed e Revogável

Conforme o **ADR-011** e implementado em `LgpdConsentService` + controladores `/produtor/**` e `/vendedor/**`:

1. **Padrão fechado (*fail-closed*):** produtor sem registro em `lgpd_consent_events` possui visibilidade **negada** para o vendedor (`isSellerVisibilityGranted` retorna `false`).
2. **Autonomia exclusiva do titular:** apenas usuário autenticado com `ROLE_PRODUCER` acessa `GET/POST /produtor/consentimento` (`ProducerStockController` escopado por `AuthenticatedUser.requireProducerId()`). Não existe endpoint pelo qual `ROLE_SELLER` conceda ou altere consentimento.
3. **Efeito imediato da revogação em todas as superfícies do vendedor:**
   - `GET /vendedor/fila` (`StockProjectionApplicationService`): exibe apenas contas de produtores com consentimento vigente `GRANTED`.
   - `GET /vendedor/avisos` e `POST /vendedor/avisos/{id}/ciente` (`InAppAlertService` / `SellerAlertController`): omite contas sem consentimento e retorna **HTTP 404** ao tentar reconhecer aviso de produtor não consentido.
   - `GET /vendedor/relatorios` e `GET /vendedor/relatorios/{id}` (`ConsumptionHistoryApplicationService`): omite contas sem consentimento na listagem e retorna **HTTP 404** no detalhe.
   - `GET/POST /vendedor/estoques/**` e `/vendedor/estoques/{id}/metricas` (`SellerStockController`): retornam **HTTP 404** quando o produtor está sem consentimento vigente (`SellerMetricsController` gerencia apenas `/vendedor/metricas/**`, de escopo global da loja).
4. **Trilha imutável:** concessões e revogações geram novas linhas em `lgpd_consent_events`, exibidas ao produtor com horário explícito em `America/Sao_Paulo` e sanitização de caracteres de controle + escape HTML automático do Thymeleaf contra XSS.

---

## 3. Matriz de Isolamento entre Produtores e Papéis

| Cenário | Comportamento Verificado em Teste | Prova Automatizada |
|---|---|---|
| Acesso anônimo a `/produtor/**` ou `/vendedor/**` | Redireciona para `/login` (`302`) | `SecurityIsolationAndLgpdIntegrationTest` |
| Produtor A acessando recurso de Produtor B (estoque, relatório, aviso, comando POST) | **HTTP 404** (`error-404.html`, sem vazar rótulo/cocho de B) | `SecurityIsolationAndLgpdIntegrationTest`, `InAppAlertsIntegrationTest`, `ConsumptionHistoryReportIntegrationTest` |
| Vendedor acessando detalhe/aviso/relatório/métrica de cliente sem consentimento LGPD | **HTTP 404** (sem confirmar existência do cadastro) | `SecurityIsolationAndLgpdIntegrationTest`, `InAppAlertsIntegrationTest`, `ConsumptionHistoryReportIntegrationTest`, `SellerPortalIntegrationTest` |
| Cruzamento de papel (`ROLE_PRODUCER` em `/vendedor/**` ou `ROLE_SELLER` em `/produtor/**`) | **HTTP 403** pelo filtro Spring Security antes dos controladores | `SecurityIsolationAndLgpdIntegrationTest`, `ConsumptionHistoryReportIntegrationTest` |
| `POST` autenticado sem token CSRF | **HTTP 403** | `SecurityIsolationAndLgpdIntegrationTest` |
| Conta desabilitada (`enabled = false`) tentando login ou com sessão já aberta (`F2-18`) | Login bloqueado (`/login?error`); sessão já ativa **invalidada imediatamente** e redirecionada para `/login?disabled` | `SecurityIsolationAndLgpdIntegrationTest` |
| Parâmetro inválido (`400`), método inválido (`405`), rota inexistente (`404`) | `GlobalExceptionHandler` devolve páginas genéricas em PT-BR sem stack trace/Whitelabel (`include-message=never`, `include-stacktrace=never`) | `SecurityIsolationAndLgpdIntegrationTest` |

---

## 4. Endurecimento Implementado na Fase 7

1. **Encerramento do achado `F2-18` (revogação em tempo real de sessão ativa):**
   - Adicionado `AppUserRepository.existsByIdAndEnabledTrue(String id)`.
   - Criado `ActiveUserSessionEnforcementFilter` (registrado exclusivamente na cadeia do Spring Security via `SecurityConfig`, após `HeaderWriterFilter`, mantendo resposta `302 /login?disabled` com todos os cabeçalhos defensivos).
   - Se `app_users.enabled` mudar para `false`, a próxima requisição autenticada limpa `SecurityContextHolder`, chama `HttpSession.invalidate()` e redireciona para `/login?disabled` com alerta acessível em `login.html`.
2. **Cabeçalhos HTTP defensivos (`SecurityConfig`):**
   - `Content-Security-Policy`: `default-src 'self'; script-src 'none'; style-src 'self' 'unsafe-inline'; img-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'` — bloqueia execução de scripts no navegador (compatível com SSR zero-JS) e previne *clickjacking* (mantendo `'unsafe-inline'` em `style-src` como risco residual aceito de baixa severidade até eventual remoção de `style="..."` estáticos pré-existentes).
   - `Referrer-Policy`: `no-referrer` — evita vazamento de `stockAccountId` em cabeçalhos `Referer`.
   - Defaults preservados do Spring Security: `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY` e `Cache-Control: no-cache, no-store, max-age=0, must-revalidate` em rotas autenticadas.
3. **Sessão e cookies (`application.properties`):**
   - Timeout explícito de inatividade (`server.servlet.session.timeout=30m`).
   - Cookie de sessão `HttpOnly=true` e `SameSite=lax`.
   - `server.servlet.session.cookie.secure=${TRATOCERTO_COOKIE_SECURE:false}` e `server.forward-headers-strategy=${TRATOCERTO_FORWARD_HEADERS_STRATEGY:none}` configuráveis por variável de ambiente para deploy atrás de proxy HTTPS (ADR-010).

---

## 5. Checklist Operacional Antes de Produção com Dados Reais

1. Ativar TLS/HTTPS no proxy reverso (ex.: Caddy em VPS Linux) com `TRATOCERTO_COOKIE_SECURE=true`, escutar a JVM apenas em `127.0.0.1` atrás do proxy e configurar `TRATOCERTO_FORWARD_HEADERS_STRATEGY=native` (Tomcat `RemoteIpValve` com *proxies* internos confiáveis; evitar `framework` exposto a clientes diretos, pois não aplica lista de `internal-proxies`).
2. Manter `TRATOCERTO_DB_PASSWORD` exclusivamente em variáveis de ambiente fora do controle de versão e cifrar backups em repouso conforme `docs/BACKUP_RESTORE.md`.
3. Definir política de retenção/anonimização e canal de atendimento ao titular antes de qualquer cadastro que passe a incluir dados pessoais identificáveis além de rótulo operacional opaco.
4. Qualquer envio externo de avisos (WhatsApp/SMS/e-mail) permanece **proibido** sem aprovação de ADR específico tratando base legal, minimização e controle de envio.
