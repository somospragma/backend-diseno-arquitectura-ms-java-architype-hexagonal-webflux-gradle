#!/usr/bin/env python3
"""Aplica el perfil BIAN v14 sobre una COPIA del arquetipo (renombre a nombres BIAN).

Renombra el dominio con un mapa EXPLICITO de identificadores (nunca un replace ciego de "Account"):
contexto Accounts -> CurrentAccount, agregado Account -> CurrentAccountFacility, casos de uso a las
operaciones BIAN (Initiate/Update/Control/Retrieve). Deja activo el entry point BIAN
(bian.enabled=true) y quita el entry point REST simple (usar --keep-rest para conservarlo).

Uso:
  python3 scripts/apply-bian-profile.py --dry-run [--check]      # lista los cambios, no escribe
  python3 scripts/apply-bian-profile.py --target DIR [--keep-rest]  # aplica sobre la copia DIR

Es idempotente (marca .bian-profile-applied) y falla con mensaje claro si no encuentra lo esperado.
Solo usa la libreria estandar de Python 3.
"""
import argparse
import os
import re
import shutil
import sys

MARKER = ".bian-profile-applied"
SKIP_DIRS = {"build", "bin", ".gradle", ".git", "target", ".idea", "node_modules"}

# Identificadores EXACTOS (token completo) -> nombre BIAN.
TOKEN_MAP = {
    "Account": "CurrentAccountFacility",
    "AccountId": "CurrentAccountFacilityId",
    "AccountData": "CurrentAccountFacilityData",
    "AccountStatus": "CurrentAccountFacilityStatus",
    "AccountOpened": "CurrentAccountFacilityInitiated",
    "AccountUpdated": "CurrentAccountFacilityUpdated",
    "AccountDeleted": "CurrentAccountFacilityDeleted",
    "AccountSearchCriteria": "CurrentAccountFacilitySearchCriteria",
    "AccountNotFoundException": "CurrentAccountFacilityNotFoundException",
    "IAccountRepository": "ICurrentAccountFacilityRepository",
    "CreateAccountUseCase": "InitiateCurrentAccountFacilityUseCase",
    "UpdateAccountUseCase": "UpdateCurrentAccountFacilityUseCase",
    "PatchAccountUseCase": "ControlCurrentAccountFacilityUseCase",
    "GetAccountUseCase": "RetrieveCurrentAccountFacilityUseCase",
    "DeleteAccountUseCase": "DeleteCurrentAccountFacilityUseCase",
    "SearchAccountsUseCase": "SearchCurrentAccountFacilitiesUseCase",
}

# Subpaquetes de contexto/agregado (solo estos; el paquete base co.com.pragma.accounts NO cambia).
PACKAGE_MAP = [
    ("co.com.pragma.accounts.model.accounts.account", "co.com.pragma.accounts.model.currentaccount.currentaccountfacility"),
    ("co.com.pragma.accounts.model.accounts", "co.com.pragma.accounts.model.currentaccount"),
    ("co.com.pragma.accounts.ports.accounts", "co.com.pragma.accounts.ports.currentaccount"),
    ("co.com.pragma.accounts.usecase.accounts", "co.com.pragma.accounts.usecase.currentaccount"),
]

# Directorios de paquete a mover (relativos a cada raiz src/<main|test>/java).
DIR_MOVES = [
    ("co/com/pragma/accounts/model/accounts/account", "co/com/pragma/accounts/model/currentaccount/currentaccountfacility"),
    ("co/com/pragma/accounts/model/accounts", "co/com/pragma/accounts/model/currentaccount"),
    ("co/com/pragma/accounts/ports/accounts", "co/com/pragma/accounts/ports/currentaccount"),
    ("co/com/pragma/accounts/usecase/accounts", "co/com/pragma/accounts/usecase/currentaccount"),
]

# Archivos del entry point REST simple que se eliminan sin --keep-rest.
REST_FILES = [
    "infrastructure/entry-points/reactive-web/src/main/java/co/com/pragma/accounts/infrastructure/entrypoint/AccountRouter.java",
    "infrastructure/entry-points/reactive-web/src/main/java/co/com/pragma/accounts/infrastructure/entrypoint/AccountHandler.java",
    "infrastructure/entry-points/reactive-web/src/main/java/co/com/pragma/accounts/infrastructure/entrypoint/AccountRestMapper.java",
    "infrastructure/entry-points/reactive-web/src/main/java/co/com/pragma/accounts/infrastructure/entrypoint/AccountRequest.java",
    "infrastructure/entry-points/reactive-web/src/main/java/co/com/pragma/accounts/infrastructure/entrypoint/AccountPatchRequest.java",
    "infrastructure/entry-points/reactive-web/src/main/java/co/com/pragma/accounts/infrastructure/entrypoint/AccountResponse.java",
    "infrastructure/entry-points/reactive-web/src/main/java/co/com/pragma/accounts/infrastructure/entrypoint/AccountSearchRequest.java",
    "application/app-service/src/test/java/co/com/pragma/accounts/entrypoint/AccountHandlerIntegrationTest.java",
]

# Archivos que DEBEN existir para considerar valido el arquetipo base.
EXPECTED = [
    "domain/model/src/main/java/co/com/pragma/accounts/model/accounts/account/Account.java",
    "domain/ports/src/main/java/co/com/pragma/accounts/ports/accounts/IAccountRepository.java",
    "domain/usecases/src/main/java/co/com/pragma/accounts/usecase/accounts/CreateAccountUseCase.java",
    "infrastructure/entry-points/bian-api",
    "contracts/bian/SOURCE",
]


def archetype_root():
    return os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def walk_files(root, suffixes):
    for base, dirs, files in os.walk(root):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        for name in files:
            if name.endswith(suffixes):
                yield os.path.join(base, name)



# Literales de cadena (bloques de texto y "..."): su contenido no se renombra. Ahi viven los
# nombres oficiales del contrato BIAN (@JsonProperty("AccountStatus"), jsonPath("$.AccountStatus"))
# y los textos de los mensajes.
STRING_LITERAL_RE = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"')


def outside_strings(text, fn):
    """Aplica fn solo a los tramos fuera de literales de cadena."""
    out, last = [], 0
    for m in STRING_LITERAL_RE.finditer(text):
        out.append(fn(text[last:m.start()]))
        out.append(m.group(0))
        last = m.end()
    out.append(fn(text[last:]))
    return "".join(out)

def rename_text(text):
    for old, new in PACKAGE_MAP:
        text = text.replace(old, new)
    tokens = dict(TOKEN_MAP)
    tokens.update({old + "Test": new + "Test" for old, new in TOKEN_MAP.items()})
    for old, new in sorted(tokens.items(), key=lambda kv: -len(kv[0])):
        pattern = r"(?<![A-Za-z0-9_])" + re.escape(old) + r"(?![A-Za-z0-9_])"
        text = outside_strings(text, lambda part, pattern=pattern, new=new: re.sub(pattern, new, part))
    return text


def plan(root, keep_rest):
    """Devuelve (lista de acciones legibles, funcion que las aplica)."""
    actions = []
    java_files = list(walk_files(root, (".java",)))
    modified = [p for p in java_files if rename_text(read(p)) != read(p)]
    actions.append("modificar %d archivos .java (paquetes e identificadores)" % len(modified))
    for src, dst in DIR_MOVES:
        for java_root in find_java_roots(root):
            if os.path.isdir(os.path.join(java_root, src)):
                actions.append("mover paquete %s -> %s en %s" % (src, dst, os.path.relpath(java_root, root)))
    renames = [p for p in java_files
               if os.path.splitext(os.path.basename(p))[0] in TOKEN_MAP
               or os.path.splitext(os.path.basename(p))[0].removesuffix("Test") in TOKEN_MAP]
    actions.append("renombrar %d archivos de clase al nombre BIAN" % len(renames))
    if not keep_rest:
        present = [f for f in REST_FILES if os.path.exists(os.path.join(root, f))]
        actions.append("eliminar %d archivos del entry point REST simple" % len(present))
    actions.append("activar bian.enabled=true en application.yml")
    actions.append("agregar docs/bian-rename-map.md y terminos BIAN al glosario")
    return actions, modified


def read(path):
    with open(path, encoding="utf-8") as handle:
        return handle.read()


def write(path, text):
    with open(path, "w", encoding="utf-8") as handle:
        handle.write(text)


def find_java_roots(root):
    for base, dirs, _files in os.walk(root):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        if base.endswith(os.path.join("src", "main", "java")) or base.endswith(os.path.join("src", "test", "java")):
            yield base
            dirs[:] = []


def merge_move(src, dst):
    """Mueve src dentro de dst fusionando directorios (dst puede existir ya)."""
    os.makedirs(dst, exist_ok=True)
    for name in os.listdir(src):
        source = os.path.join(src, name)
        target = os.path.join(dst, name)
        if os.path.isdir(source):
            merge_move(source, target)
        else:
            shutil.move(source, target)
    os.rmdir(src)


def check_expected(root):
    missing = [f for f in EXPECTED if not os.path.exists(os.path.join(root, f))]
    if missing:
        sys.stderr.write("ERROR: no se encontro lo esperado en %s:\n  %s\n" % (root, "\n  ".join(missing)))
        sys.stderr.write("El script espera el arquetipo base con DDD y el modulo bian-api (sin perfil aplicado).\n")
        sys.exit(2)


def apply(root, keep_rest):
    # 1) contenido de los .java (paquetes + identificadores)
    for path in walk_files(root, (".java",)):
        text = read(path)
        new_text = rename_text(text)
        if new_text != text:
            write(path, new_text)
    # 2) mover directorios de paquete
    for java_root in list(find_java_roots(root)):
        for src, dst in DIR_MOVES:
            src_dir = os.path.join(java_root, src)
            dst_dir = os.path.join(java_root, dst)
            if os.path.isdir(src_dir):
                merge_move(src_dir, dst_dir)
    # 3) renombrar archivos de clase (y sus tests *Test)
    for path in list(walk_files(root, (".java",))):
        stem, ext = os.path.splitext(os.path.basename(path))
        base = stem[: -len("Test")] if stem.endswith("Test") else stem
        if base in TOKEN_MAP:
            new_stem = TOKEN_MAP[base] + ("Test" if stem.endswith("Test") else "")
            os.replace(path, os.path.join(os.path.dirname(path), new_stem + ext))
    # 4) entry point REST simple
    if not keep_rest:
        for rel in REST_FILES:
            target = os.path.join(root, rel)
            if os.path.exists(target):
                os.remove(target)
    # 5) BIAN como entry point principal
    app_yml = os.path.join(root, "application/app-service/src/main/resources/application.yml")
    if os.path.exists(app_yml):
        text = read(app_yml)
        if "\nbian:" not in text:
            write(app_yml, text.rstrip("\n") + "\n\n# profile:bian — entry point BIAN como principal\nbian:\n  enabled: true\n")
    # 6) docs
    docs = os.path.join(root, "docs")
    os.makedirs(docs, exist_ok=True)
    mapping = "\n".join("| `%s` | `%s` |" % (old, new) for old, new in TOKEN_MAP.items())
    write(os.path.join(docs, "bian-rename-map.md"),
          "# Mapa de renombre BIAN aplicado\n\n| Base | BIAN |\n|------|------|\n%s\n" % mapping)
    glossary = os.path.join(docs, "glosario.md")
    if os.path.exists(glossary):
        write(glossary, read(glossary).rstrip("\n") + "\n| CurrentAccountFacility | (BIAN) Control Record del Service Domain CurrentAccount: la cuenta corriente. |\n")
    write(os.path.join(root, MARKER), "bian-v14\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--target", help="directorio de la COPIA del arquetipo sobre la que se aplica")
    parser.add_argument("--dry-run", action="store_true", help="lista los cambios sin escribir")
    parser.add_argument("--check", action="store_true", help="falla (exit 2) si no encuentra los archivos esperados")
    parser.add_argument("--keep-rest", action="store_true", help="conserva el entry point REST simple")
    args = parser.parse_args()

    root = os.path.abspath(args.target) if args.target else archetype_root()
    if not os.path.isdir(root):
        sys.stderr.write("ERROR: el directorio %s no existe\n" % root)
        return 2
    if os.path.exists(os.path.join(root, MARKER)):
        print("El perfil BIAN ya esta aplicado en %s (idempotente: nada que hacer)." % root)
        return 0
    if not args.dry_run and not args.target:
        sys.stderr.write("ERROR: para aplicar indique --target DIR con una COPIA del arquetipo (o use --dry-run).\n")
        return 2
    if args.check or not args.dry_run:
        check_expected(root)
    actions, _modified = plan(root, args.keep_rest)
    print("Cambios del perfil BIAN en %s:" % root)
    for action in actions:
        print(" - " + action)
    if args.dry_run:
        print("(dry-run: no se escribio nada)")
        return 0
    apply(root, args.keep_rest)
    print("Perfil BIAN aplicado. Compile con ./gradlew compileJava compileTestJava")
    return 0


if __name__ == "__main__":
    sys.exit(main())
