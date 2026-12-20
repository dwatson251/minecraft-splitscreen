#!/bin/bash
# Downloads the third-party mods every splitscreen client runs (Fabric) from Modrinth into dist/mods/,
# checking each file's SHA-1, and copies the Controlify jar the glue compiles against into .tools/.
#   scripts/fetch-mods.sh            latest Fabric release of each for the pinned Minecraft
# Override the game version with MC=26.4.1. A patch release (26.4.1) with no build of its own takes the 26.4 one:
# mods that cover the patch say so in their fabric.mod.json, and the smoke test fails if they don't.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
MC=${MC:-$(sed -n 's/^minecraft_version=//p' "$ROOT/glue-mod/gradle.properties")}
BASE=$(echo "$MC" | sed -E 's/^([0-9]+\.[0-9]+)\.[0-9]+$/\1/')
OUT=$ROOT/dist/mods
mkdir -p "$OUT" "$ROOT/.tools"
rm -f "$OUT"/*.jar
# fabric-api: required by the glue; controlify + yacl: controller input; sodium: frame rate with 4 clients
for slug in fabric-api controlify yacl sodium; do
	list=[]
	for v in "$MC" "$BASE"; do
		list=$(curl -fsS "https://api.modrinth.com/v2/project/$slug/version?game_versions=%5B%22$v%22%5D&loaders=%5B%22fabric%22%5D")
		[ "$list" = "[]" ] || break
	done
	read -r url sha file < <(echo "$list" |
		python3 -c 'import json,sys
v=json.load(sys.stdin)
if not v: sys.exit("no %s build for this version" % sys.argv[1])
# a stable release when there is one (betas have broken controller support before), else the newest build
pick=next((x for x in v if x["version_type"]=="release"), v[0])
f=[x for x in pick["files"] if x["primary"]][0]
print(f["url"], f["hashes"]["sha1"], f["filename"])' "$slug")
	curl -fsSL -o "$OUT/$file" "$url"
	echo "$sha  $OUT/$file" | sha1sum -c --quiet
	echo "$slug: $file"
	if [ "$slug" = controlify ]; then
		cp "$OUT/$file" "$ROOT/.tools/controlify-$(sed -n 's/^controlify_version=//p' "$ROOT/glue-mod/gradle.properties").jar"
	fi
done
