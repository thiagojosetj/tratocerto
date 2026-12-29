#!/usr/bin/env sh
# Restauração controlada e verificação de integridade em banco PostgreSQL descartável.
# Uso via container Docker:
#   TRATOCERTO_PG_CONTAINER=tratocerto-postgres-restore \
#   TRATOCERTO_TARGET_DB_NAME=tratocerto_restore \
#   TRATOCERTO_TARGET_DB_USER=tratocerto \
#   TRATOCERTO_RESTORE_TARGET_CONFIRMED=yes \
#   sh scripts/restore-postgres.sh /var/backups/tratocerto/tratocerto-20261217T120000Z.dump
#
# Guardas de segurança:
#   - Exige TRATOCERTO_RESTORE_TARGET_CONFIRMED=yes.
#   - Exige arquivo .sha256 válido (salvo opt-in explícito TRATOCERTO_ALLOW_UNSIGNED_DUMP=yes).
#   - Exige banco de destino vazio (zero tabelas/objetos de usuário) para proteger o ambiente de origem.
#   - Falha caso faltem triggers append-only (< 12) ou existam migrações Flyway com falha.

set -eu

DUMP_FILE="${1:-${TRATOCERTO_BACKUP_FILE:-}}"
TARGET_DB="${TRATOCERTO_TARGET_DB_NAME:-}"
TARGET_USER="${TRATOCERTO_TARGET_DB_USER:-}"
PG_CONTAINER="${TRATOCERTO_PG_CONTAINER:-}"
CONFIRMED="${TRATOCERTO_RESTORE_TARGET_CONFIRMED:-}"
ALLOW_UNSIGNED="${TRATOCERTO_ALLOW_UNSIGNED_DUMP:-no}"
ALLOW_NO_FLYWAY="${TRATOCERTO_ALLOW_NO_FLYWAY_HISTORY:-no}"

if [ -z "${DUMP_FILE}" ] || [ ! -f "${DUMP_FILE}" ]; then
    echo "ERRO: Informe o caminho válido do arquivo .dump como argumento ou via TRATOCERTO_BACKUP_FILE." >&2
    exit 1
fi

if [ -z "${TARGET_DB}" ] || [ -z "${TARGET_USER}" ]; then
    echo "ERRO: Defina TRATOCERTO_TARGET_DB_NAME e TRATOCERTO_TARGET_DB_USER explicitamente." >&2
    exit 1
fi

if [ "${CONFIRMED}" != "yes" ]; then
    echo "ERRO: Defina TRATOCERTO_RESTORE_TARGET_CONFIRMED=yes para confirmar a restauração no banco de destino '${TARGET_DB}'." >&2
    exit 1
fi

verify_sha256() {
    dump_path="$1"
    sha_path="${dump_path}.sha256"
    if [ ! -f "${sha_path}" ]; then
        if [ "${ALLOW_UNSIGNED}" = "yes" ]; then
            echo "AVISO: Arquivo ${sha_path} ausente (permitido por TRATOCERTO_ALLOW_UNSIGNED_DUMP=yes)."
            return 0
        fi
        echo "ERRO: Arquivo de checksum obrigatório não encontrado: ${sha_path}. Defina TRATOCERTO_ALLOW_UNSIGNED_DUMP=yes apenas em exceções explícitas." >&2
        exit 1
    fi
    dump_dir="$(dirname "${dump_path}")"
    if command -v sha256sum >/dev/null 2>&1; then
        (cd "${dump_dir}" && sha256sum -c "$(basename "${sha_path}")")
    elif command -v shasum >/dev/null 2>&1; then
        (cd "${dump_dir}" && shasum -a 256 -c "$(basename "${sha_path}")")
    else
        echo "ERRO: Nem sha256sum nem shasum estão disponíveis para validar ${sha_path}." >&2
        exit 1
    fi
}

run_psql_query() {
    sql="$1"
    if [ -n "${PG_CONTAINER}" ]; then
        if [ -n "${PGPASSWORD:-}" ]; then
            docker exec -i -e PGPASSWORD "${PG_CONTAINER}" \
                psql -U "${TARGET_USER}" -d "${TARGET_DB}" -At -v ON_ERROR_STOP=1 -c "${sql}"
        else
            docker exec -i "${PG_CONTAINER}" \
                psql -U "${TARGET_USER}" -d "${TARGET_DB}" -At -v ON_ERROR_STOP=1 -c "${sql}"
        fi
    else
        psql -U "${TARGET_USER}" -d "${TARGET_DB}" -At -v ON_ERROR_STOP=1 -c "${sql}"
    fi
}

verify_sha256 "${DUMP_FILE}"

if [ -n "${PG_CONTAINER}" ]; then
    if ! command -v docker >/dev/null 2>&1; then
        echo "ERRO: docker não encontrado no PATH." >&2
        exit 1
    fi
    docker exec -i "${PG_CONTAINER}" pg_restore --list < "${DUMP_FILE}" >/dev/null
else
    if ! command -v pg_restore >/dev/null 2>&1 || ! command -v psql >/dev/null 2>&1; then
        echo "ERRO: pg_restore/psql não encontrados; informe TRATOCERTO_PG_CONTAINER ou instale o cliente PostgreSQL." >&2
        exit 1
    fi
    pg_restore --list "${DUMP_FILE}" >/dev/null
fi

EXISTING_OBJECTS="$(run_psql_query "
SELECT
    (SELECT COUNT(*) FROM pg_tables WHERE schemaname NOT IN ('pg_catalog', 'information_schema'))
    + (SELECT COUNT(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
       WHERE n.nspname = 'public' AND c.relkind IN ('r','p','v','m','S','f'))
    + (SELECT COUNT(*) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
       WHERE n.nspname = 'public');
")"
if [ "${EXISTING_OBJECTS}" != "0" ]; then
    echo "ERRO: O banco de destino '${TARGET_DB}' já possui ${EXISTING_OBJECTS} objeto(s) de usuário (tabelas/funções/visões). Utilize uma base vazia/descartável para preservar dados existentes." >&2
    exit 1
fi

if [ -n "${PG_CONTAINER}" ]; then
    if [ -n "${PGPASSWORD:-}" ]; then
        docker exec -i -e PGPASSWORD "${PG_CONTAINER}" \
            pg_restore -U "${TARGET_USER}" -d "${TARGET_DB}" \
            --exit-on-error --single-transaction --no-owner --no-privileges < "${DUMP_FILE}"
    else
        docker exec -i "${PG_CONTAINER}" \
            pg_restore -U "${TARGET_USER}" -d "${TARGET_DB}" \
            --exit-on-error --single-transaction --no-owner --no-privileges < "${DUMP_FILE}"
    fi
else
    pg_restore -U "${TARGET_USER}" -d "${TARGET_DB}" \
        --exit-on-error --single-transaction --no-owner --no-privileges "${DUMP_FILE}"
fi

echo "=== Verificação pós-restauração (${TARGET_DB}) ==="
HAS_FLYWAY="$(run_psql_query "SELECT CASE WHEN to_regclass('public.flyway_schema_history') IS NULL THEN '0' ELSE '1' END;")"
if [ "${HAS_FLYWAY}" = "1" ]; then
    FLYWAY_OK="$(run_psql_query "SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE;")"
    FLYWAY_FAILED="$(run_psql_query "SELECT COUNT(*) FROM flyway_schema_history WHERE success = FALSE;")"
    echo "flyway_ok=${FLYWAY_OK}"
    echo "flyway_failed=${FLYWAY_FAILED}"
    if [ "${FLYWAY_OK}" = "0" ] || [ "${FLYWAY_FAILED}" != "0" ]; then
        echo "ERRO: Histórico Flyway inválido pós-restauração (ok=${FLYWAY_OK}, failed=${FLYWAY_FAILED})." >&2
        exit 1
    fi
elif [ "${ALLOW_NO_FLYWAY}" = "yes" ]; then
    echo "flyway_schema_history=ABSENT (permitido por TRATOCERTO_ALLOW_NO_FLYWAY_HISTORY=yes)"
else
    echo "ERRO: Tabela flyway_schema_history ausente após restauração. Defina TRATOCERTO_ALLOW_NO_FLYWAY_HISTORY=yes apenas se o dump não foi originado de instância gerenciada pelo Flyway." >&2
    exit 1
fi

TRIGGER_COUNT="$(run_psql_query "
SELECT COUNT(*) FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid
 WHERE NOT t.tgisinternal
   AND c.relname IN ('stock_events','herd_events','consumption_metric_profiles','consumption_metric_brackets','lgpd_consent_events','alert_acknowledgements');
")"
echo "triggers_append_only=${TRIGGER_COUNT}"
if [ "${TRIGGER_COUNT}" != "12" ]; then
    echo "ERRO: Esperadas 12 triggers append-only após restauração, encontradas ${TRIGGER_COUNT}." >&2
    exit 1
fi

run_psql_query "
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
echo "Restauração e checagens de integridade concluídas com sucesso."
