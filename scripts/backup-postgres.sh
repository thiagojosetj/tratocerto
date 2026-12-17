#!/usr/bin/env sh
# Backup lógico portátil do PostgreSQL do TratoCerto (formato custom + SHA-256).
# Uso via container Docker (VPS Linux):
#   TRATOCERTO_PG_CONTAINER=tratocerto-postgres TRATOCERTO_DB_NAME=tratocerto \
#   TRATOCERTO_DB_USER=tratocerto TRATOCERTO_BACKUP_DIR=./backups \
#   sh scripts/backup-postgres.sh
#
# Uso via rede/host local (sem container):
#   PGHOST=localhost PGPORT=5432 TRATOCERTO_DB_NAME=tratocerto \
#   TRATOCERTO_DB_USER=tratocerto TRATOCERTO_BACKUP_DIR=./backups \
#   sh scripts/backup-postgres.sh
#
# Credenciais: forneça PGPASSWORD no ambiente ou use ~/.pgpass.
# Nunca grave senhas em arquivos versionados ou argumentos de comando.

set -eu

umask 077

DB_NAME="${TRATOCERTO_DB_NAME:-tratocerto}"
DB_USER="${TRATOCERTO_DB_USER:-tratocerto}"
BACKUP_DIR="${TRATOCERTO_BACKUP_DIR:-./backups}"
PG_CONTAINER="${TRATOCERTO_PG_CONTAINER:-}"
TIMESTAMP_UTC="$(date -u +%Y%m%dT%H%M%SZ)"
DUMP_BASENAME="${DB_NAME}-${TIMESTAMP_UTC}.dump"
DUMP_PATH="${BACKUP_DIR}/${DUMP_BASENAME}"
TMP_PATH="${DUMP_PATH}.tmp"
SHA_PATH="${DUMP_PATH}.sha256"

mkdir -p "${BACKUP_DIR}"
chmod 700 "${BACKUP_DIR}" 2>/dev/null || true

cleanup() {
    rm -f "${TMP_PATH}"
}
trap cleanup EXIT

compute_sha256() {
    file_path="$1"
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "${file_path}"
    elif command -v shasum >/dev/null 2>&1; then
        shasum -a 256 "${file_path}"
    else
        echo "ERRO: Nem sha256sum nem shasum estão disponíveis para gerar o checksum." >&2
        exit 1
    fi
}

if [ -n "${PG_CONTAINER}" ]; then
    if ! command -v docker >/dev/null 2>&1; then
        echo "ERRO: docker não encontrado no PATH." >&2
        exit 1
    fi
    if [ -n "${PGPASSWORD:-}" ]; then
        docker exec -i -e PGPASSWORD "${PG_CONTAINER}" \
            pg_dump -U "${DB_USER}" -d "${DB_NAME}" \
            --format=custom --no-owner --no-privileges --compress=6 > "${TMP_PATH}"
    else
        docker exec -i "${PG_CONTAINER}" \
            pg_dump -U "${DB_USER}" -d "${DB_NAME}" \
            --format=custom --no-owner --no-privileges --compress=6 > "${TMP_PATH}"
    fi
    docker exec -i "${PG_CONTAINER}" pg_restore --list < "${TMP_PATH}" >/dev/null
else
    if ! command -v pg_dump >/dev/null 2>&1 || ! command -v pg_restore >/dev/null 2>&1; then
        echo "ERRO: pg_dump/pg_restore não encontrados; informe TRATOCERTO_PG_CONTAINER ou instale o cliente PostgreSQL." >&2
        exit 1
    fi
    pg_dump -U "${DB_USER}" -d "${DB_NAME}" \
        --format=custom --no-owner --no-privileges --compress=6 \
        -f "${TMP_PATH}"
    pg_restore --list "${TMP_PATH}" >/dev/null
fi

if [ ! -s "${TMP_PATH}" ]; then
    echo "ERRO: Arquivo de backup gerado está vazio." >&2
    exit 1
fi

mv "${TMP_PATH}" "${DUMP_PATH}"
(
    cd "${BACKUP_DIR}"
    compute_sha256 "${DUMP_BASENAME}" > "${DUMP_BASENAME}.sha256"
)

echo "Backup concluído e validado com pg_restore --list."
echo "Arquivo: ${DUMP_PATH}"
echo "Checksum: ${SHA_PATH}"
cat "${SHA_PATH}"
