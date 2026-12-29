# Runbook de Implantação em VPS Linux com Docker e Caddy HTTPS — TratoCerto

Este guia descreve como publicar o **TratoCerto** em uma VPS Linux (compatível com Hostinger KVM 2 — 8 GB RAM / 2 vCPU — ou Hetzner Cloud) usando **Docker**, **PostgreSQL 17**, **Caddy 2 (HTTPS automático)** e a configuração endurecida do **ADR-010**.

> **Regra de segurança:** Nunca versionar `deploy/.env`, `deploy/Caddyfile`, senhas, tokens ou backups `.dump`. Provisione credenciais fortes diretamente na VPS com permissão `0600`.

---

## 1. Arquitetura da Pilha (`deploy/docker-compose.yml`)

| Serviço | Imagem | Rede | Endurecimento |
|---|---|---|---|
| `postgres` | `postgres:17-alpine` | `internal` (isolada, sem porta pública) | Volume persistente `tratocerto-pgdata`, `healthcheck` `pg_isready -U "$$POSTGRES_USER" -d "$$POSTGRES_DB"`, rotação de logs `json-file` (`10m` × `3`), `TZ=America/Sao_Paulo`. |
| `app` | `Dockerfile` multi-stage (`eclipse-temurin:21-jre-alpine`) | `internal` + `proxy` (sem porta pública) | Usuário não-root `tratocerto` (`uid=100`), `/app/app.jar` `root:root` `0444`, `read_only: true`, `tmpfs: /tmp:nosuid,nodev,size=64m`, `no-new-privileges:true`, `cap_drop: ALL`, rotação de logs `json-file`, `TRATOCERTO_COOKIE_SECURE=true`, `TRATOCERTO_FORWARD_HEADERS_STRATEGY=native`. |
| `caddy` | `caddy:2-alpine` | `proxy` (`80`/`443` públicas) | TLS automático Let's Encrypt, HSTS (`max-age=31536000; includeSubDomains`), remoção de `Server`, rotação de logs `json-file` e proxy reverso para `app:8080`. |

> **Observações operacionais:**
> - O `HEALTHCHECK` do container `app` (`GET /`) verifica apenas **liveness** da JVM/HTTP (não prontidão do PostgreSQL; um endpoint dedicado `/healthz` de *readiness* exigiria ADR sem depender do Actuator).
> - Se a rede Docker `proxy` passar a ser compartilhada com outros serviços não confiáveis, restrinja `server.tomcat.remoteip.internal-proxies` para aceitar cabeçalhos `X-Forwarded-*` apenas do IP/sub-rede do Caddy.

---

## 2. Pré-requisitos na VPS

- Linux x86_64/arm64 com Docker Engine e plugin `docker compose` v2.
- Registro DNS (`A`/`AAAA`) apontando o subdomínio de `TRATOCERTO_DOMAIN` para o IP da VPS.
- Firewall liberando apenas SSH (com chave pública), `80/tcp` e `443/tcp`.
- Diretório de backups fora do repositório com permissão `0700` (ex.: `/var/backups/tratocerto`).

---

## 3. Primeira Publicação

```sh
git clone https://github.com/thiagojosetj/tratocerto.git
cd tratocerto

cp deploy/.env.example deploy/.env
chmod 600 deploy/.env
# Gerar senha forte (nunca reutilizar senha pessoal):
openssl rand -base64 32

# Editar deploy/.env preenchendo OBRIGATORIAMENTE TRATOCERTO_DOMAIN e TRATOCERTO_DB_PASSWORD
# Atenção: crie o arquivo deploy/Caddyfile ANTES do primeiro "up"; caso contrário o Docker cria um diretório no bind-mount.
cp deploy/Caddyfile.example deploy/Caddyfile

docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --build
docker compose -f deploy/docker-compose.yml --env-file deploy/.env ps
```

No primeiro arranque, o **Flyway** aplica automaticamente `V1`, `V2` e `V3` e o Hibernate valida o esquema (`spring.jpa.hibernate.ddl-auto=validate`).

---

## 4. Backup Diário, Atualizações Seguras e Rollback

1. **Backup antes de qualquer atualização ou migração Flyway:**
   Siga [`docs/BACKUP_RESTORE.md`](BACKUP_RESTORE.md) usando `scripts/backup-postgres.sh` (com `TRATOCERTO_PG_CONTAINER=tratocerto-postgres` e `TRATOCERTO_BACKUP_DIR=/var/backups/tratocerto`), cifrando e copiando o par `.dump` + `.dump.sha256` para armazenamento externo antes de retenção de longo prazo.
   Exemplo mínimo de agendamento diário (`crontab -e`), cifragem com `age` (ou `gpg --symmetric --cipher-algo AES256`) e retenção local de 14 dias:
   ```cron
   0 3 * * * TRATOCERTO_PG_CONTAINER=tratocerto-postgres TRATOCERTO_BACKUP_DIR=/var/backups/tratocerto /opt/tratocerto/scripts/backup-postgres.sh && find /var/backups/tratocerto -type f -name '*.dump' -mtime -1 -exec age -r '<CHAVE_PUBLICA_AGE>' -o {}.age {} \; -exec shred -u {} \; && find /var/backups/tratocerto -type f \( -name '*.dump.age' -o -name '*.sha256' \) -mtime +14 -delete
   ```
   *(Substitua `<CHAVE_PUBLICA_AGE>` e o caminho `/opt/tratocerto` pelos valores reais da VPS; copie os arquivos cifrados para destino off-host antes da expiração.)*
2. **Atualização controlada com tag imutável:**
   Antes de reconstruir, preserve a imagem em execução ou use o SHA curto do commit em `TRATOCERTO_IMAGE` para evitar sobrescrever `tratocerto:latest`:
   ```sh
   git pull --ff-only
   RELEASE_TAG="tratocerto:$(git rev-parse --short HEAD)"
   docker tag tratocerto:latest "tratocerto:rollback-$(date +%Y%m%d%H%M)" 2>/dev/null || true
   TRATOCERTO_IMAGE="${RELEASE_TAG}" docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --build app
   docker compose -f deploy/docker-compose.yml --env-file deploy/.env ps
   ```
3. **Rollback de aplicação e banco:**
   - **Somente aplicação (sem migração incompatível):** suba a tag anterior **sem** `--build`:
     ```sh
     TRATOCERTO_IMAGE=tratocerto:<tag-anterior> docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --no-build app
     ```
   - **Com restauração de banco:** restaure o backup em um **banco novo** via `scripts/restore-postgres.sh` (sem sobrescrever a origem, ex.: `tratocerto_restore`), valide as contagens e triggers `append-only`, ajuste `TRATOCERTO_DB_NAME=tratocerto_restore` em `deploy/.env` (ou aponte para o volume restaurado) e execute `TRATOCERTO_IMAGE=tratocerto:<tag-anterior> docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --no-build app`.

---

## 5. Checklist de Segurança, LGPD e Provisionamento de Contas Pós-Deploy

- Confirmar resposta HTTPS válida no subdomínio com `Strict-Transport-Security`.
- Confirmar cabeçalhos na resposta de `/` e `/login`:
  - `Content-Security-Policy: default-src 'self'; script-src 'none'; style-src 'self'; img-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'`
  - `Referrer-Policy: no-referrer`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Cache-Control: no-store`.
- Confirmar `Set-Cookie: JSESSIONID=...; Path=/; Secure; HttpOnly; SameSite=Lax`.
- Confirmar que as portas `5432` (PostgreSQL) e `8080` (JVM) **não** estão expostas externamente.
- **Provisionamento inicial de contas em `app_users` (apenas hashes BCrypt, respeitando `chk_app_users_role_producer`):**
  - Gere o hash fora do Git (evite gravar senhas no histórico do shell; use `$` entre aspas simples no `psql` para não haver expansão de variável):
    ```sh
    # Opção 1 (apache2-utils): digite ou passe via stdin sem expor em argv
    htpasswd -nBC 10 "" | cut -d: -f2
    # Opção 2 (Python com pacote bcrypt):
    python3 -c 'import bcrypt, getpass; print(bcrypt.hashpw(getpass.getpass().encode(), bcrypt.gensalt(10)).decode())'
    ```
  - Insira os registros no banco (`PRODUCER` **exige** `producer_id NOT NULL` referenciando `producers.id`; `SELLER` **exige** `producer_id IS NULL`):
    ```sql
    INSERT INTO app_users (id, username, password_hash, role, producer_id, enabled, created_at)
    VALUES ('seller-1', 'vendedor.loja', '$2b$10$SUBSTITUA_PELO_HASH_BCRYPT', 'SELLER', NULL, TRUE, NOW());

    INSERT INTO producers (id, display_name, created_at)
    VALUES ('prod-1', 'Produtor Inicial', NOW());

    INSERT INTO app_users (id, username, password_hash, role, producer_id, enabled, created_at)
    VALUES ('user-prod-1', 'produtor.inicial', '$2b$10$SUBSTITUA_PELO_HASH_BCRYPT', 'PRODUCER', 'prod-1', TRUE, NOW());
    ```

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
