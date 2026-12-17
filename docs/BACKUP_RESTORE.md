# Runbook de Backup e Restauração PostgreSQL — TratoCerto

Este documento define o procedimento repetível de backup lógico e restauração do banco PostgreSQL do **TratoCerto** (alinhado ao **ADR-010**, ao cartão Jira `TRATO-3` e às regras de segurança/LGPD do `AGENTS.md`).

> **Regra de segurança:** Nunca versionar senhas, tokens, chaves, dumps `.dump` ou dados reais de produtores neste repositório. Credenciais devem ser fornecidas exclusivamente por variáveis de ambiente (`PGPASSWORD` no modo container ou host; `~/.pgpass` com permissão `0600` apenas no modo host direto) e backups armazenados fora do repositório com criptografia em repouso.

---

## 1. Política Operacional Recomendada (VPS Linux com Docker — ADR-010)

- **Ferramenta nativa:** `pg_dump` em formato binário compacto (`--format=custom --no-owner --no-privileges --compress=6`) + checksum SHA-256 obrigatório (`.sha256`).
- **Compatibilidade garantida:** preserva tabelas, chaves estrangeiras, `CHECK` constraints, índices, sequências `GENERATED ALWAYS AS IDENTITY`, histórico `flyway_schema_history` e as **12 triggers `append-only` / `NO TRUNCATE`** (`reject_append_only_mutation`).
- **Objetivos sugeridos para operação:**
  - **RPO:** 24 horas (backup diário automatizado fora do horário de pico, antes de cada manutenção ou migração Flyway).
  - **RTO:** 30 minutos para restauração completa em banco limpo/container novo.
- **Proteção do backup:**
  - Diretório de destino com permissão `0700` e arquivos `0600` (`umask 077` no script; o script falha caso `chmod 700` não possa ser aplicado).
  - Em produção com dados reais, cifrar e replicar o par `.dump` + `.dump.sha256` para armazenamento externo antes de retenção de longo prazo (ex.: `age` ou `gpg` com chave gerenciada fora da VPS).

---

## 2. Pré-requisitos e Variáveis dos Scripts

### Pré-requisitos do operador
- **Modo container (recomendado em VPS Linux):** `docker` acessível pelo operador (ou grupo `docker`), `sha256sum` (ou `shasum`) e `awk` no host, além de permissão de escrita e criação no diretório `TRATOCERTO_BACKUP_DIR` (criar a pasta antes caso esteja sob `/var/backups`).
- **Modo host direto (sem container):** ferramentas cliente `pg_dump`, `pg_restore` e `psql` instaladas no host, além de `sha256sum` (ou `shasum`) e `awk`.

### Tabela de variáveis de ambiente

| Script | Variável | Obrigatória? | Padrão | Finalidade |
|---|---|---|---|---|
| Ambos | `TRATOCERTO_PG_CONTAINER` | Não (usa modo host se vazia) | vazio | Nome do container Docker do PostgreSQL. |
| Ambos | `PGPASSWORD` | Conforme auth | — | Senha via ambiente (nunca na linha de comando); `~/.pgpass` do host só funciona sem `TRATOCERTO_PG_CONTAINER`. |
| Ambos (host) | `PGHOST` / `PGPORT` | No modo host | defaults libpq | Endereço e porta quando `TRATOCERTO_PG_CONTAINER` não for usado. |
| `backup-postgres.sh` | `TRATOCERTO_DB_NAME` / `TRATOCERTO_DB_USER` | Não | `tratocerto` / `tratocerto` | Banco e usuário de origem. |
| `backup-postgres.sh` | `TRATOCERTO_BACKUP_DIR` | Não | `./backups` | Pasta de saída com permissão `0700`. |
| `restore-postgres.sh` | `TRATOCERTO_TARGET_DB_NAME` / `TRATOCERTO_TARGET_DB_USER` | **Sim** | sem padrão | Banco e usuário do destino descartável (nunca assume produção por padrão). |
| `restore-postgres.sh` | `TRATOCERTO_RESTORE_TARGET_CONFIRMED` | **Sim (`yes`)** | — | Trava explícita contra execução acidental. |
| `restore-postgres.sh` | `TRATOCERTO_BACKUP_FILE` (ou arg `$1`) | **Sim** | — | Caminho do `.dump` a restaurar (exige `.dump.sha256` ao lado). |
| `restore-postgres.sh` | `TRATOCERTO_ALLOW_UNSIGNED_DUMP` | Não | `no` | Só usar `yes` em exceção explícita sem `.sha256`. |
| `restore-postgres.sh` | `TRATOCERTO_ALLOW_NO_FLYWAY_HISTORY` | Não | `no` | Só usar `yes` em ensaios cujo banco de origem foi criado via `psql` sem Flyway. |

---

## 3. Passo a Passo Repetível — Backup (`scripts/backup-postgres.sh`)

### Antes do backup: capturar contagens de referência na origem (somente leitura)

```sh
export PGPASSWORD='<DEFINIR_NO_AMBIENTE>'
docker exec -i -e PGPASSWORD tratocerto-postgres \
  psql -U tratocerto -d tratocerto -At -v ON_ERROR_STOP=1 -c "
SELECT 'flyway_ok=' || COUNT(*) FROM flyway_schema_history WHERE success = TRUE;
SELECT 'producers=' || COUNT(*) FROM producers;
SELECT 'app_users=' || COUNT(*) FROM app_users;
SELECT 'products=' || COUNT(*) FROM products;
SELECT 'stock_accounts=' || COUNT(*) FROM stock_accounts;
SELECT 'stock_events=' || COUNT(*) FROM stock_events;
SELECT 'herd_events=' || COUNT(*) FROM herd_events;
SELECT 'consumption_metric_profiles=' || COUNT(*) FROM consumption_metric_profiles;
SELECT 'consumption_metric_brackets=' || COUNT(*) FROM consumption_metric_brackets;
SELECT 'lgpd_consent_events=' || COUNT(*) FROM lgpd_consent_events;
SELECT 'alert_acknowledgements=' || COUNT(*) FROM alert_acknowledgements;
SELECT 'foundation_heartbeat=' || COUNT(*) FROM foundation_heartbeat;
"
```

### Execução do backup em VPS Linux (via container Docker)

```sh
export TRATOCERTO_PG_CONTAINER='tratocerto-postgres'
export TRATOCERTO_DB_NAME='tratocerto'
export TRATOCERTO_DB_USER='tratocerto'
export TRATOCERTO_BACKUP_DIR='/var/backups/tratocerto'

sh scripts/backup-postgres.sh
unset PGPASSWORD
```

### O que o script garante
1. Verifica antecipadamente disponibilidade de `sha256sum`/`shasum`, aplica `umask 077` e garante permissão `0700` no diretório de backup.
2. Recusa sobrescrever qualquer backup ou `.sha256` existente no mesmo segundo.
3. Executa `pg_dump --format=custom --no-owner --no-privileges --compress=6` para arquivo temporário com PID e valida o índice com `pg_restore --list`.
4. Calcula SHA-256 em arquivo temporário e só então promove o par `.dump` + `.dump.sha256`.

---

## 4. Passo a Passo Repetível — Restauração em Base Descartável (`scripts/restore-postgres.sh`)

> **Proteção contra sobrescrita:** O script exige `TRATOCERTO_RESTORE_TARGET_CONFIRMED=yes`, exige `.sha256` válido e **aborta automaticamente** caso o destino possua qualquer tabela em schemas de usuário ou objeto/função no schema `public`. Assim, o banco de origem nunca é tocado durante ensaios ou recuperações.

### Execução em ambiente descartável (VPS Linux ou local com Docker)

1. Subir um container PostgreSQL descartável (`postgres:17-alpine`) com credenciais temporárias de ensaio:

```sh
docker run -d --name tratocerto-restore-test \
  -e POSTGRES_DB=tratocerto_restore \
  -e POSTGRES_USER=tratocerto_restore \
  -e POSTGRES_PASSWORD='<SENHA_TEMPORARIA_ENSAIO>' \
  postgres:17-alpine
```

2. Aguardar prontidão (`docker exec tratocerto-restore-test pg_isready -U tratocerto_restore -d tratocerto_restore`).
3. Executar a restauração e as checagens automáticas de integridade (o script aborta com erro caso falte `.sha256`, haja migração Flyway com falha ou `triggers_append_only != 12`):

```sh
export PGPASSWORD='<SENHA_TEMPORARIA_ENSAIO>'
export TRATOCERTO_PG_CONTAINER='tratocerto-restore-test'
export TRATOCERTO_TARGET_DB_NAME='tratocerto_restore'
export TRATOCERTO_TARGET_DB_USER='tratocerto_restore'
export TRATOCERTO_RESTORE_TARGET_CONFIRMED='yes'

sh scripts/restore-postgres.sh /var/backups/tratocerto/tratocerto-YYYYMMDDTHHMMSSZ.dump
```

4. Validar o bloqueio `append-only` / `NO TRUNCATE` no destino restaurado (usando `TRUNCATE TABLE`, cuja trigger é `FOR EACH STATEMENT` e dispara mesmo se a tabela estiver vazia — ao contrário de `DELETE` sem linhas correspondentes — mantendo `PGPASSWORD` no ambiente caso o container exija senha) e descartar o container temporário após o ensaio:

```sh
# Deve falhar com ERROR: Tabela stock_events é append-only; TRUNCATE não é permitido.
docker exec -i -e PGPASSWORD tratocerto-restore-test \
  psql -U tratocerto_restore -d tratocerto_restore -v ON_ERROR_STOP=1 \
  -c "TRUNCATE TABLE stock_events;"

unset PGPASSWORD

# Limpeza do ambiente descartável (origem permanece intacta):
docker rm -f tratocerto-restore-test
```

5. Conferir na origem (repetindo a consulta da seção 3) que as contagens e dados originais permaneceram idênticos após o término do ensaio.

---

## 5. Checklist Obrigatório de Integridade Pós-Restauração

Um segundo operador confirma que a restauração foi bem-sucedida quando **todos** os itens abaixo forem verdadeiros:

1. **Checksum SHA-256 validado:** `(cd /var/backups/tratocerto && sha256sum -c <arquivo>.dump.sha256)` retorna `OK` (também executado automaticamente por `restore-postgres.sh`).
2. **Esquema e histórico Flyway válidos:** `restore-postgres.sh` confirma `flyway_ok >= 3` e `flyway_failed = 0` (`V1`, `V2`, `V3`), e a validação de checksums do Flyway (`Flyway.validate()`) passa sem divergências (coberta continuamente em `BackupAndRestoreIntegrationTest` ou via `flyway validate` ao apontar a aplicação).
3. **Contagens idênticas à origem** nas 11 tabelas da aplicação (`foundation_heartbeat`, `producers`, `app_users`, `products`, `stock_accounts`, `stock_events`, `herd_events`, `consumption_metric_profiles`, `consumption_metric_brackets`, `lgpd_consent_events`, `alert_acknowledgements`) comparadas com a saída da seção 3.
4. **Integridade de massa e consentimento:** colunas `mass_grams` preservadas como inteiros (`BIGINT`) e eventos de `lgpd_consent_events` / `app_users.enabled` idênticos à origem.
5. **Triggers `append-only` ativas (`12` triggers):** `restore-postgres.sh` confirma `triggers_append_only=12`, e o comando `TRUNCATE TABLE stock_events;` no destino restaurado é rejeitado por `reject_append_only_mutation()`.
6. **Ambiente de origem preservado:** a consulta pós-ensaio na origem confirma as mesmas contagens sem escrita, limpeza ou parada.

---

## 6. Registro de Ensaios Executados (Massa 100% Sintética)

### Ensaio 1 — Roteiro CLI com scripts POSIX endurecidos e containers Docker efêmeros (`postgres:17-alpine`)
- **Data do ensaio:** `2026-12-17` (`UTC` `20261217T234420Z`)
- **Massa utilizada:** estritamente sintética (`cli-prod-1` `"Fazenda Ensaio CLI"`, `cli-sup-1` `"Suplemento CLI"`, `cli-sa-1`, `cli-ev-1` de `300000 g`, consentimento `GRANTED`). Nenhuma credencial real nem dado de produtor real.
- **Resultado do backup (`scripts/backup-postgres.sh`):** arquivo `.dump` validado via `pg_restore --list`, checksum SHA-256 gravado atomicamente via arquivo temporário (`fe0913b9...`).
- **Resultado da restauração (`scripts/restore-postgres.sh`):**
  - Sem `.sha256`: abortou com código `1` conforme política estrita.
  - Com `.sha256` em destino vazio `tc-ensaio2-destino` (`TRATOCERTO_ALLOW_NO_FLYWAY_HISTORY=yes` pelo schema ter sido aplicado via `psql` neste ensaio CLI): restauração atômica concluída e checagens aprovadas (`triggers_append_only=12`, `producers=1`, `products=1`, `stock_accounts=1`, `stock_events=1`, `lgpd_consent_events=1`, `foundation_heartbeat=1`).
  - Guarda contra sobrescrita: segunda execução no mesmo destino abortou com código `1` detectando `27 objeto(s) de usuário (tabelas/funções/visões)`.
  - Bloqueio `NO TRUNCATE`: comando `TRUNCATE TABLE stock_events;` do passo 4 falhou com `ERROR: Tabela stock_events é append-only; TRUNCATE não é permitido.`
  - Origem preservada e containers efêmeros removidos ao término.

### Ensaio 2 — Prova Automatizada Contínua no Portão (`BackupAndRestoreIntegrationTest`)
- Executado em todo `./gradlew clean check pitest bootJar` via `app/src/test/java/com/tratocerto/app/BackupAndRestoreIntegrationTest.java`.
- Realiza `pg_dump` do container PostgreSQL gerenciado pelo Spring (com `V1`–`V3` aplicados pelo Flyway e massa sintética nas 11 tabelas, incluindo histórico multi-evento `GRANTED` + `REVOKED`), confronta o digest SHA-256 dentro do container `postgres:17-alpine` descartável antes do `pg_restore`, executa `pg_restore --exit-on-error --single-transaction --no-owner --no-privileges`, roda `Flyway.validate()`, compara linha a linha as **12 tabelas** (incluindo `flyway_schema_history`) e valores-chave restaurados, confirma rejeição (`"append-only"`) de `UPDATE`/`DELETE`/`TRUNCATE` em todas as **6 tabelas append-only** no destino e comprova que o banco de origem permaneceu intocado.
