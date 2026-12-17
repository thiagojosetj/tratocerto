#!/usr/bin/env sh
# Restauração controlada e verificação de integridade em banco PostgreSQL descartável.
# Uso via container Docker:
#   TRATOCERTO_PG_CONTAINER=tratocerto-postgres-restore \
#   TRATOCERTO_TARGET_DB_NAME=tratocerto_restore \
#   TRATOCERTO_TARGET_DB_USER=tratocerto \
#   TRATOCERTO_RESTORE_TARGET_CONFIRMED=yes \
#   sh scripts/restore-postgres.sh ./backups/tratocerto-20261217T120000Z.dump
#
# Guardas de segurança:
#   - Exige TRATOCERTO_RESTORE_TARGET_CONFIRMED=yes.
#   - Exige banco de destino vazio (zero tabelas no schema public) para proteger o ambiente de origem.
#   - Valida checksum .sha256 (quando presente) e pg_restore --list antes de restaurar.

set -eu

DUMP_FILE="${1:-${TRATOCERTO_BACKUP_FILE:-}}"
TARGET_DB="${TRATOCERTO_TARGET_DB_NAME:-}"
TARGET_USER="${TRATOCERTO_TARGET_DB_USER:-}"
PG_CONTAINER="${TRATOCERTO_PG_CONTAINER:-}"
CONFIRMED="${TRATOCERTO_RESTORE_TARGET_CONFIRMED:-}"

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
        echo "AVISO: Arquivo ${sha_path} não encontrado; prosseguindo apenas com validação pg_restore --list."
        return 0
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

EXISTING_TABLES="$(run_psql_query "SELECT COUNT(*) FROM pg_tables WHERE schemaname = 'public';")"
if [ "${EXISTING_TABLES}" != "0" ]; then
    echo "ERRO: O banco de destino '${TARGET_DB}' já possui ${EXISTING_TABLES} tabela(s) no schema public. Utilize uma base vazia/descartável para preservar dados existentes." >&2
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
    run_psql_query "SELECT 'flyway_ok=' || COUNT(*) FROM flyway_schema_history WHERE success = TRUE;"
else
    echo "flyway_schema_history=ABSENT (esquema aplicado sem metadados do Flyway)"
fi
run_psql_query "
SELECT 'triggers_append_only=' || COUNT(*) FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid
 WHERE NOT t.tgisinternal
   AND c.relname IN ('stock_events','herd_events','consumption_metric_profiles','consumption_metric_brackets','lgpd_consent_events','alert_acknowledgements');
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
