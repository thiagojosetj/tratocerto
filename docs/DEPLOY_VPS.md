# Runbook de Implantação em VPS Linux com Docker e Caddy HTTPS — TratoCerto

Este guia descreve como publicar o **TratoCerto** em uma VPS Linux (compatível com Hostinger KVM 2 — 8 GB RAM / 2 vCPU — ou Hetzner Cloud) usando **Docker**, **PostgreSQL 17**, **Caddy 2 (HTTPS automático)** e a configuração endurecida do **ADR-010**.

> **Regra de segurança:** Nunca versionar `deploy/.env`, `deploy/Caddyfile`, senhas, tokens ou backups `.dump`. Provisione credenciais fortes diretamente na VPS com permissão `0600`.

---

## 1. Arquitetura da Pilha (`deploy/docker-compose.yml`)

| Serviço | Imagem | Rede | Endurecimento |
|---|---|---|---|
| `postgres` | `postgres:17-alpine` | `internal` (isolada, sem porta pública) | Volume persistente `tratocerto-pgdata`, `healthcheck` `pg_isready`, `TZ=America/Sao_Paulo`. |
| `app` | `Dockerfile` multi-stage (`eclipse-temurin:21-jre-alpine`) | `internal` + `proxy` (sem porta pública) | Usuário não-root `tratocerto` (`uid=100`), `read_only: true`, `tmpfs: /tmp`, `no-new-privileges:true`, `cap_drop: ALL`, `TRATOCERTO_COOKIE_SECURE=true`, `TRATOCERTO_FORWARD_HEADERS_STRATEGY=native`. |
| `caddy` | `caddy:2-alpine` | `proxy` (`80`/`443` públicas) | TLS automático Let's Encrypt, HSTS (`max-age=31536000; includeSubDomains`), remoção de `Server` e proxy reverso para `app:8080`. |

---

## 2. Pré-requisitos na VPS

- Linux x86_64/arm64 com Docker Engine e plugin `docker compose` v2.
- Registro DNS (`A`/`AAAA`) apontando o subdomínio de `TRATOCERTO_DOMAIN` para o IP da VPS.
- Firewall liberando apenas SSH (com chave pública), `80/tcp` e `443/tcp`.
- Diretório de backups fora do repositório com permissão `0700` (ex.: `/var/backups/tratocerto`).

---

## 3. Primeira Publicação

```sh
git clone git@github.com:thiagojosetj/tratocerto.git
cd tratocerto

cp deploy/.env.example deploy/.env
chmod 600 deploy/.env
# Gerar senha forte (nunca reutilizar senha pessoal):
openssl rand -base64 32

# Editar deploy/.env preenchendo TRATOCERTO_DOMAIN e TRATOCERTO_DB_PASSWORD
cp deploy/Caddyfile.example deploy/Caddyfile

docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --build
docker compose -f deploy/docker-compose.yml --env-file deploy/.env ps
```

No primeiro arranque, o **Flyway** aplica automaticamente `V1`, `V2` e `V3` e o Hibernate valida o esquema (`spring.jpa.hibernate.ddl-auto=validate`).

---

## 4. Backup Diário e Atualizações Seguras

1. **Backup antes de qualquer atualização ou migração Flyway:**
   Siga [`docs/BACKUP_RESTORE.md`](BACKUP_RESTORE.md) usando `scripts/backup-postgres.sh` (com `TRATOCERTO_PG_CONTAINER=tratocerto-postgres` e `TRATOCERTO_BACKUP_DIR=/var/backups/tratocerto`), cifrando e copiando o par `.dump` + `.dump.sha256` para armazenamento externo antes de retenção de longo prazo.
2. **Atualização controlada:**
   ```sh
   git pull --ff-only
   docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --build app
   docker compose -f deploy/docker-compose.yml --env-file deploy/.env ps
   ```
3. **Rollback:** em caso de falha pós-atualização, restaurar o backup em banco/container novo usando `scripts/restore-postgres.sh` (sem sobrescrever o banco de origem) e subir a tag de imagem anterior (`TRATOCERTO_IMAGE=...`).

---

## 5. Checklist de Segurança e LGPD Pós-Deploy

- Confirmar resposta HTTPS válida no subdomínio com `Strict-Transport-Security`.
- Confirmar cabeçalhos na resposta de `/` e `/login`:
  - `Content-Security-Policy: default-src 'self'; script-src 'none'; style-src 'self'; img-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'`
  - `Referrer-Policy: no-referrer`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Cache-Control: no-store`.
- Confirmar `Set-Cookie: JSESSIONID=...; Path=/; Secure; HttpOnly; SameSite=Lax`.
- Confirmar que as portas `5432` (PostgreSQL) e `8080` (JVM) **não** estão expostas externamente.
- Provisionar contas iniciais em `app_users` apenas com hashes BCrypt (zero senhas em texto claro ou versionadas).

---

## 6. Prova Prática de Container Executada (`2026-12-28`)

Build e execução verificados localmente em Docker contra `postgres:17-alpine` efêmero com as mesmas travas do Compose (`--read-only --tmpfs /tmp --security-opt no-new-privileges:true --cap-drop ALL`):

- **Imagem gerada:** `tratocerto:local-verify` (**417 MB**, multi-stage Java 21 LTS).
- **Usuário em runtime:** `uid=100(tratocerto) gid=101(tratocerto)` (não-root).
- **Flyway automático:** `1:true 2:true 3:true` (`V1`, `V2` e `V3`).
- **`GET /`:** `HTTP/1.1 200` com `America/Sao_Paulo`, `Content-Security-Policy` estrita (`script-src 'none'`, `style-src 'self'`, sem `unsafe-inline`), `Referrer-Policy: no-referrer`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY` e `Cache-Control: no-store`.
- **`GET /login`:** `HTTP/1.1 200`.
- **`GET /produtor/estoques` (anônimo):** `HTTP/1.1 302` → `Location: http://127.0.0.1:8080/login` com `Set-Cookie: ...; Secure; HttpOnly; SameSite=Lax`.
- **Validação Compose:** `docker compose -f deploy/docker-compose.yml config -q` retornou código `0`.
- Todos os containers, rede e imagem efêmeros foram removidos após o teste.
