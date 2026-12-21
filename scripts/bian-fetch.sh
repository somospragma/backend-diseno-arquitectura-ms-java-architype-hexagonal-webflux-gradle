#!/usr/bin/env bash
# Descarga los contratos BIAN v14 (CurrentAccount) de un commit del repo oficial y regenera
# contracts/bian/SOURCE con los sha256. Uso: scripts/bian-fetch.sh <commit-sha>
# Tras actualizar, corra los tests: el test de contrato valida checksum, rutas, schemas y eventos.
set -euo pipefail

COMMIT="${1:?uso: scripts/bian-fetch.sh <commit-sha>}"
if ! [[ "$COMMIT" =~ ^[0-9a-f]{40}$ ]]; then
  echo "ERROR: el commit debe ser un SHA completo de 40 caracteres hexadecimales" >&2
  exit 2
fi

RELEASE="release14.0.0"
BASE="https://raw.githubusercontent.com/bian-official/public/${COMMIT}/${RELEASE}/apis-iso20022_ext-ddd"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="${ROOT}/contracts/bian"

sha256() {
  if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi
}

mkdir -p "${DEST}/asyncapi"
curl --proto '=https' --tlsv1.2 -fsSL "${BASE}/oas3/yamls/CurrentAccount.yaml" -o "${DEST}/CurrentAccount.yaml"
curl --proto '=https' --tlsv1.2 -fsSL "${BASE}/asyncapi-3.x/yamls/CurrentAccount.yaml" -o "${DEST}/asyncapi/CurrentAccount.yaml"

cat > "${DEST}/SOURCE" <<EOF
repository: https://github.com/bian-official/public
license: Apache-2.0
release: 14.0.0
commit: ${COMMIT}
files:
  - path: ${RELEASE}/apis-iso20022_ext-ddd/oas3/yamls/CurrentAccount.yaml
    local: CurrentAccount.yaml
    sha256: $(sha256 "${DEST}/CurrentAccount.yaml")
  - path: ${RELEASE}/apis-iso20022_ext-ddd/asyncapi-3.x/yamls/CurrentAccount.yaml
    local: asyncapi/CurrentAccount.yaml
    sha256: $(sha256 "${DEST}/asyncapi/CurrentAccount.yaml")
EOF

echo "contracts/bian actualizado al commit ${COMMIT}. SOURCE regenerado."
