# Runbook de Backup e Restauração PostgreSQL — TratoCerto

Este documento define o procedimento repetível de backup lógico e restauração do banco PostgreSQL do **TratoCerto** (alinhado ao **ADR-010**, ao cartão Jira `TRATO-3` e às regras de segurança/LGPD do `AGENTS.md`).

> **Regra de segurança:** Nunca versionar senhas, tokens, chaves, dumps `.dump` ou dados reais de produtores neste repositório. Credenciais devem ser fornecidas exclusivamente por variáveis de ambiente (`PGPASSWORD`) ou arquivo `~/.pgpass` com permissão `0600`, e backups armazenados fora do repositório com criptografia em repouso.

---

## 1. Política Operacional Recomendada (VPS Linux com Docker — ADR-010)

- **Ferramenta nativa:** `pg_dump` em formato binário compacto (`--format=custom --no-owner --no-privileges --compress=6`) + checksum SHA-256 (`.sha256`).
- **Compatibilidade garantida:** preserva tabelas, chaves estrangeiras, `CHECK` constraints, índices, sequências `GENERATED ALWAYS AS IDENTITY`, histórico `flyway_schema_history` e as **12 triggers `append-only` / `NO TRUNCATE`** (`reject_append_only_mutation`).
- **Objetivos sugeridos para operação:**
  - **RPO:** 24 horas (backup diário automatizado fora do horário de pico, antes de cada manutenção ou migração Flyway).
  - **RTO:** 30 minutos para restauração completa em banco limpo/container novo.
- **Proteção do backup:**
  - Diretório de destino com permissão `0700` e arquivos `0600` (`umask 077` no script).
  - Em produção com dados reais, cifrar e replicar o arquivo `.dump` + `.sha256` para armazenamento externo antes de retenção de longo prazo (ex.: `age` ou `gpg` com chave gerenciada fora da VPS).

---

## 2. Passo a Passo Repetível — Backup (`scripts/backup-postgres.sh`)

### Pré-requisitos
- Acesso ao container PostgreSQL (`TRATOCERTO_PG_CONTAINER`) ou cliente `pg_dump`/`pg_restore` no host (`PGHOST`/`PGPORT`).
- `sha256sum` (ou `shasum`) disponível no ambiente do operador.
- Senha fornecida em `PGPASSWORD` no ambiente (nunca em argumento de linha de comando) ou via `~/.pgpass`.

### Execução em VPS Linux (via container Docker)

```sh
export PGPASSWORD='<DEFINIR_NO_AMBIENTE>'
export TRATOCERTO_PG_CONTAINER='tratocerto-postgres'
export TRATOCERTO_DB_NAME='tratocerto'
export TRATOCERTO_DB_USER='tratocerto'
export TRATOCERTO_BACKUP_DIR='/var/backups/tratocerto'

sh scripts/backup-postgres.sh
unset PGPASSWORD
```

### O que o script garante
1. Aplica `umask 077` e cria `TRATOCERTO_BACKUP_DIR` restrito ao usuário operador (`chmod 700`).
2. Executa `pg_dump --format=custom --no-owner --no-privileges --compress=6` para um arquivo temporário `.tmp`.
3. Valida o índice do backup com `pg_restore --list` antes de promovê-lo a `.dump`.
4. Gera `<arquivo>.dump.sha256` na mesma pasta para verificação futura de integridade.

---

## 3. Passo a Passo Repetível — Restauração em Base Descartável (`scripts/restore-postgres.sh`)

> **Proteção contra sobrescrita:** O script exige confirmação explícita (`TRATOCERTO_RESTORE_TARGET_CONFIRMED=yes`) e **aborta automaticamente** caso o schema `public` do banco de destino possua qualquer tabela existente. Assim, o banco de origem nunca é alterado durante ensaios ou recuperações.

### Execução em ambiente descartável (VPS Linux ou local com Docker)

1. Subir um container PostgreSQL descartável (mesma série de versão `postgres:17-alpine`) com credenciais temporárias de ensaio:

```sh
docker run -d --name tratocerto-restore-test \
  -e POSTGRES_DB=tratocerto_restore \
  -e POSTGRES_USER=tratocerto_restore \
  -e POSTGRES_PASSWORD='<SENHA_TEMPORARIA_ENSAIO>' \
  postgres:17-alpine
```

2. Aguardar prontidão (`docker exec tratocerto-restore-test pg_isready -U tratocerto_restore -d tratocerto_restore`).
3. Executar a restauração e as checagens automáticas de integridade:

```sh
export PGPASSWORD='<SENHA_TEMPORARIA_ENSAIO>'
export TRATOCERTO_PG_CONTAINER='tratocerto-restore-test'
export TRATOCERTO_TARGET_DB_NAME='tratocerto_restore'
export TRATOCERTO_TARGET_DB_USER='tratocerto_restore'
export TRATOCERTO_RESTORE_TARGET_CONFIRMED='yes'

sh scripts/restore-postgres.sh /var/backups/tratocerto/tratocerto-YYYYMMDDTHHMMSSZ.dump
unset PGPASSWORD
```

4. Validar manualmente (quando aplicável) o bloqueio de imutabilidade no destino restaurado e descartar o container temporário após o ensaio:

```sh
# Deve falhar com erro da trigger reject_append_only_mutation:
docker exec -i tratocerto-restore-test \
  psql -U tratocerto_restore -d tratocerto_restore \
  -c "DELETE FROM stock_events WHERE event_id = 'inexistente-teste';"

# Limpeza do ambiente descartável (origem permanece intacta):
docker rm -f tratocerto-restore-test
```

---

## 4. Checklist Obrigatório de Integridade Pós-Restauração

Um segundo operador confirma que a restauração foi bem-sucedida quando **todos** os itens abaixo forem verdadeiros:

1. **Checksum SHA-256 validado:** `sha256sum -c <arquivo>.dump.sha256` retorna `OK`.
2. **Esquema e histórico Flyway válidos:** `flyway_schema_history` contém as migrações aplicadas com `success = TRUE` (`V1`, `V2`, `V3`, total `3` nesta versão) e `Flyway.validate()` passa sem divergência.
3. **Contagens idênticas à origem** nas 11 tabelas da aplicação (`foundation_heartbeat`, `producers`, `app_users`, `products`, `stock_accounts`, `stock_events`, `herd_events`, `consumption_metric_profiles`, `consumption_metric_brackets`, `lgpd_consent_events`, `alert_acknowledgements`).
4. **Integridade de massa e consentimento:** colunas `mass_grams` preservadas como inteiros (`BIGINT`) e eventos de `lgpd_consent_events` / `app_users.enabled` idênticos à origem.
5. **Triggers `append-only` ativas (`12` triggers):** tentativa de `UPDATE`, `DELETE` ou `TRUNCATE` nas 6 tabelas históricas continua rejeitada no banco restaurado.
6. **Ambiente de origem preservado:** o banco de origem não sofreu escrita, limpeza ou parada durante o ensaio.

---

## 5. Registro de Ensaios Executados (Massa 100% Sintética)

### Ensaio 1 — Roteiro CLI com scripts POSIX e containers Docker efêmeros (`postgres:17-alpine`)
- **Data do ensaio:** `2026-12-17` (`UTC` `20261217T230007Z`)
- **Massa utilizada:** estritamente sintética (`cli-prod-1` `"Fazenda Ensaio CLI"`, `cli-sup-1` `"Suplemento CLI"`, `cli-sa-1`, `cli-ev-1` de `300000 g`, consentimento `GRANTED`). Nenhuma credencial real nem dado de produtor real.
- **Resultado do backup (`scripts/backup-postgres.sh`):** arquivo `.dump` gerado e validado via `pg_restore --list`, checksum SHA-256 gravado e verificado (`OK`).
- **Resultado da restauração (`scripts/restore-postgres.sh`):**
  - Destino descartável `tc-ensaio-destino` inicialmente vazio (`0` tabelas) aceitou restauração atômica (`--exit-on-error --single-transaction`).
  - Contagens conferidas após restauração: `triggers_append_only=12`, `producers=1`, `products=1`, `stock_accounts=1`, `stock_events=1`, `lgpd_consent_events=1`, `foundation_heartbeat=1`.
  - Guarda contra sobrescrita comprovada: segunda execução de `scripts/restore-postgres.sh` no mesmo destino já populado abortou com código de saída `1` (`11` tabelas existentes no schema `public`).
  - Bloqueio `append-only` comprovado após restauração: tentativa de `UPDATE stock_events` no destino restaurado falhou com `ERROR: Tabela stock_events é append-only; UPDATE não é permitido.`
  - Origem `tc-ensaio-origem` preservada sem alterações (`stock_events=1`), e containers efêmeros removidos ao término.

### Ensaio 2 — Prova Automatizada Contínua no Portão (`BackupAndRestoreIntegrationTest`)
- Executado em todo `./gradlew clean check pitest bootJar` via `app/src/test/java/com/tratocerto/app/BackupAndRestoreIntegrationTest.java`.
- Realiza `pg_dump` do container PostgreSQL gerenciado pelo Spring (com `V1`–`V3` via Flyway e massa sintética nas 11 tabelas da aplicação), calcula SHA-256, sobe um segundo container `postgres:17-alpine` descartável independente, executa `pg_restore --exit-on-error --single-transaction --no-owner --no-privileges`, roda `Flyway.validate()`, compara linha a linha as **12 tabelas** (incluindo `flyway_schema_history`), confirma as **12 triggers `append-only`** rejeitando `UPDATE`/`DELETE`/`TRUNCATE` no destino e comprova que o banco de origem permaneceu idêntico após o ensaio.
