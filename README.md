# TratoCerto

Calcula por quanto tempo o estoque de suplemento ou ração entregue ao produtor rural vai durar — considerando crescimento diário do rebanho (GMD), transição sazonal águas × seca, faixas de consumo livre (`ad libitum`) e métricas configuráveis pela loja — e alerta vendedor e produtor no ponto de reposição (`dias_restantes <= prazo_entrega + folga_seguranca`).

> **Escopo fechado:** o TratoCerto **não** emite nota fiscal/boleto/cobrança, **não** formula dietas nutricionais, **não** faz rastreabilidade individual/sanitária de animais e **não** é marketplace.

---

## Princípios de Honestidade dos Números

1. **Projeção sempre rotulada como projeção**, nunca como fato.
2. **Nenhum número sem sua base:** lote/cabeças, regra/taxa aplicada, origem, versão e última conferência física ficam visíveis ou a um toque.
3. **Nunca inventar taxa de consumo:** padrões de referência exigem aceitação explícita; toda projeção informa sua origem (`Medido`, `Declarado/Sobrescrito no cliente`, `Métrica da loja`, `Padrão de referência (aceito)`).
4. **Conferência física vence projeção** e exibe explicitamente a divergência; saldo contado acima do projetado sem entrega gera **inconsistência visível** (nunca descarte silencioso).
5. **Histórico `append-only`:** compras/entregas, conferências, eventos de rebanho, versões de métricas, decisões LGPD e ciências de avisos são imutáveis (protegidos por triggers PostgreSQL contra `UPDATE`, `DELETE` e `TRUNCATE`).
6. **Consumo livre (`ad libitum`) sempre em faixa (`mín–máx`)** em cálculo, tela, relatório e aviso.
7. **Precisão inteira:** massa armazenada e calculada exclusivamente em gramas inteiros (`long`), fuso horário explícito `America/Sao_Paulo` e decomposição exata de embalagens (`ADR-008`, ex.: `12 sacos e 12 kg`).

---

## Arquitetura

- **`domain`** — Java 21 (LTS) puro, **zero dependências externas** (verificado por `checkDomainPurity`). Contém toda a matemática de projeção dia a dia, reconciliação física, linha do tempo de rebanho, métricas por faixa de peso, avaliação de avisos internos e comparação histórica (`projetado × declarado × medido`).
- **`app`** — Spring Boot `4.0.10`, Spring MVC, Thymeleaf (SSR leve, zero JavaScript, payload mobile `< 32 KB`), Spring Security, Spring Data JPA (`ddl-auto=validate`), PostgreSQL 17 e Flyway (`V1`–`V3`).
- **Segurança e LGPD (`ADR-011`):**
  - Isolamento estrito entre produtores: acesso cruzado ou sem consentimento LGPD vigente retorna **HTTP 404** (nunca 403).
  - Consentimento LGPD `append-only`, *fail-closed* e revogável pelo próprio produtor.
  - Revogação imediata de sessão ativa quando `app_users.enabled = false` (`ActiveUserSessionEnforcementFilter`).
  - CSP estrita (`script-src 'none'`, `style-src 'self'`, `frame-ancestors 'none'`), `Referrer-Policy: no-referrer`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, cookies `HttpOnly`, `SameSite=Lax` e `Secure` configurável por ambiente.
- **Acessibilidade:** WCAG 2.1 AA (foco `:focus-visible`, *skip links*, `aria-current`, `scope="col"`, contraste ≥ 4,5:1 texto / ≥ 3:1 controles, alvos mobile ≥ 44px).

---

## Requisitos e Execução Local

- **Java 21 (LTS)** (sem `--enable-preview`)
- **Docker** (obrigatório para os testes de integração PostgreSQL real via Testcontainers e para os ensaios de backup/container)

### Portão verde obrigatório (build, testes, lint, pureza, mutação e `bootJar`)

Linux/macOS:
```sh
./gradlew clean check pitest bootJar
```

Windows (PowerShell):
```powershell
.\gradlew.bat clean check pitest bootJar
```

O comando executa:
1. Pureza do módulo `domain` (`checkDomainPurity`) e testes unitários.
2. Testes de integração do `app` contra PostgreSQL 17 real (Testcontainers + Flyway), incluindo ensaio automatizado de `pg_dump`/`pg_restore`, segurança/LGPD (`404`/`403`/`405`/CSP/`F2-18`) e acessibilidade estrutural.
3. **Spotless** + **Checkstyle** (`maxWarnings = 0`, `maxErrors = 0`).
4. **PITest** (`STRONGER`) no `domain` com piso mínimo `mutationThreshold = 95%`.
5. Empacotamento executável via `:app:bootJar`.

### Execução com PostgreSQL local

Configure as variáveis de ambiente (nunca grave senhas reais em arquivos versionados):
- `TRATOCERTO_DB_URL` (padrão: `jdbc:postgresql://localhost:5432/tratocerto`)
- `TRATOCERTO_DB_USER` (padrão: `tratocerto`)
- `TRATOCERTO_DB_PASSWORD`
- `TRATOCERTO_COOKIE_SECURE` (`false` em HTTP local; `true` atrás de HTTPS)
- `TRATOCERTO_FORWARD_HEADERS_STRATEGY` (`none` sem proxy; `native` atrás de proxy reverso)

---

## Operação, Deploy e Documentação Canônica

- **Especificação e planejamento:** [`docs/PRODUCT_SPEC.md`](docs/PRODUCT_SPEC.md) · [`docs/ROADMAP.md`](docs/ROADMAP.md) · [`docs/ESTADO.md`](docs/ESTADO.md)
- **Decisões arquiteturais (ADRs):** [`docs/DECISIONS.md`](docs/DECISIONS.md) (ADR-001 a ADR-011)
- **Runbooks operacionais:**
  - Implantação em VPS Linux com Docker + Caddy HTTPS: [`docs/DEPLOY_VPS.md`](docs/DEPLOY_VPS.md) (`Dockerfile`, `deploy/docker-compose.yml`, `deploy/Caddyfile.example`, `deploy/.env.example`)
  - Backup e restauração testados na prática: [`docs/BACKUP_RESTORE.md`](docs/BACKUP_RESTORE.md) (`scripts/backup-postgres.sh`, `scripts/restore-postgres.sh`)
- **Auditorias de qualidade:**
  - LGPD e segurança: [`docs/LGPD_REVISAO.md`](docs/LGPD_REVISAO.md)
  - Acessibilidade WCAG 2.1 AA: [`docs/ACESSIBILIDADE_REVISAO.md`](docs/ACESSIBILIDADE_REVISAO.md)
  - Revisões adversariais por fase: `docs/revisoes/fase-0.md` a `docs/revisoes/fase-7.md` e `docs/revisoes/pos-fase-7.md`
- **CI:** [`.github/workflows/ci.yml`](.github/workflows/ci.yml) executa o portão verde completo, validação `sh -n` dos scripts de backup/restauração e validação `docker compose config -q` em `push` para `main`, `fase-*` e `endurecimento/*`, além de `pull_request` para `main`.

---

## Limites e Pendências Fora do Escopo Inicial

- **Canais externos de aviso (WhatsApp, SMS, e-mail):** exigem ADR dedicado aprovado antes de implementação.
- **Catálogo inicial e prazos padrão de entrega/folga:** permanecem sem *seed* opinado até calibração operacional (`docs/PRODUCT_SPEC.md` §7).
