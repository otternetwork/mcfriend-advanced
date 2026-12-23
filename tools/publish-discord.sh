#!/usr/bin/env bash
# Уведомление в Discord о уже вышедшем GitHub-релизе.
# Не создаёт и не изменяет релизы на GitHub.
#
# Обязательные переменные:
#   TAG  — тег релиза, например v1.0.9
#
# Необязательные:
#   DISCORD_WEBHOOK_URL     если пусто — предупреждение и выход 0
#   GH_TOKEN                токен GitHub API (для gh / curl)
#   GH_REPO                 по умолчанию Sollarix-Software/mcfriend-advanced
#   MODRINTH_PROJECT_ID     по умолчанию xRYHBcAy
#   CURSEFORGE_PROJECT_URL  если пусто — известная страница проекта
#   RELEASE_JSON            готовый JSON релиза GitHub; иначе запрос к API
#   DRY_RUN=1               только показать JSON-пейлоад, без отправки
#
# Зависимости: bash, jq, curl, python3, gh (если нет RELEASE_JSON).
set -euo pipefail

# Никогда не включаем xtrace: в env может быть DISCORD_WEBHOOK_URL.
set +x

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=tools/publish-common.sh
source "${SCRIPT_DIR}/publish-common.sh"

REPO="${GH_REPO:-Sollarix-Software/mcfriend-advanced}"
MODRINTH_ID="${MODRINTH_PROJECT_ID:-xRYHBcAy}"
CURSEFORGE_URL="${CURSEFORGE_PROJECT_URL:-https://www.curseforge.com/minecraft/mc-mods/mcfriend-advanced}"
DRY_RUN="${DRY_RUN:-0}"
USER_AGENT="${DISCORD_USER_AGENT:-Sollarix-Software/mcfriend-advanced (https://github.com/Sollarix-Software/mcfriend-advanced)}"
DESC_LIMIT=3800

# Цвета embed: зелёный для стабильной версии, янтарный для пререлиза.
COLOR_STABLE=5763719
COLOR_PRERELEASE=15965202

redact_secrets() {
  local text="$1"
  if [ -n "${DISCORD_WEBHOOK_URL:-}" ]; then
    text="${text//${DISCORD_WEBHOOK_URL}/[скрыто]}"
  fi
  printf '%s' "$text"
}

is_prerelease() {
  local tag="$1"
  local flag="${2:-}"
  local ver="${tag#v}"
  if [ "$flag" = "true" ]; then
    return 0
  fi
  if [[ "$ver" == *-* ]]; then
    return 0
  fi
  return 1
}

# Срезает хвостовую таблицу SHA-256 / раздел Builds из тела GitHub-релиза.
strip_sha_table() {
  python3 -c '
import re, sys
text = sys.stdin.read().replace("\r\n", "\n")
patterns = [
    r"\n## Builds\n",
    r"\n\| File \| SHA-256 \| Size \|\n",
    r"\n\| Файл \| SHA-256 \|",
]
cut = len(text)
for pat in patterns:
    m = re.search(pat, text)
    if m and m.start() < cut:
        cut = m.start()
print(text[:cut].rstrip())
'
}

# Обрезает описание до лимита Discord, не ломая UTF-8.
truncate_description() {
  local url="$1"
  python3 -c '
import sys
text = sys.stdin.read()
url = sys.argv[1]
limit = int(sys.argv[2])
suffix = "\n\n…\n\nПолный список изменений — на GitHub"
if url:
    suffix += f": {url}"
if len(text) <= limit:
    sys.stdout.write(text)
    raise SystemExit(0)
keep = max(0, limit - len(suffix))
cut = text[:keep].rstrip()
sys.stdout.write(cut + suffix)
' "$url" "$DESC_LIMIT"
}

# Компактный список сборок из имён jar: mcfriend-<ver>-<mc>-<loader>.jar
format_builds() {
  local ver="$1"
  python3 -c '
import json, sys
ver = sys.argv[1]
assets = json.load(sys.stdin)
prefix = f"mcfriend-{ver}-"
lines = []
for asset in assets:
    name = asset.get("name") or ""
    if not name.endswith(".jar"):
        continue
    label = name
    key = name
    if name.startswith(prefix):
        key = name[len(prefix):-4]
        # 1.21.1-fabric -> 1.21.1 Fabric
        if "-" in key:
            mc, loader = key.rsplit("-", 1)
            pretty = {"fabric": "Fabric", "forge": "Forge", "neoforge": "NeoForge"}.get(loader, loader)
            label = f"{mc} {pretty}"
    lines.append((key, label))
order = [
    "1.21.1-fabric",
    "1.21.1-forge",
    "1.21.1-neoforge",
    "1.20.1-forge",
    "1.20.1-neoforge",
    "1.16.5-fabric",
    "1.16.5-forge",
]
rank = {key: i for i, key in enumerate(order)}
lines.sort(key=lambda item: (rank.get(item[0], len(order)), item[1]))
print(" · ".join(label for _, label in lines) if lines else "список jar в релизе пуст")
' "$ver"
}

github_api_get() {
  local path="$1"
  local out="$2"
  if command -v gh >/dev/null 2>&1; then
    if gh api "$path" > "$out"; then
      return 0
    fi
  fi
  local url="https://api.github.com/${path}"
  local args=(-sS -A "$USER_AGENT" -H "Accept: application/vnd.github+json" -o "$out" -w '%{http_code}')
  if [ -n "${GH_TOKEN:-}" ]; then
    args+=(-H "Authorization: Bearer ${GH_TOKEN}")
  fi
  local code
  if ! code="$(curl "${args[@]}" "$url")"; then
    echo "curl не смог обратиться к GitHub API." >&2
    return 1
  fi
  if [ "$code" != "200" ]; then
    echo "GitHub API ответил HTTP $code для $path." >&2
    return 1
  fi
}

load_release_json() {
  local tag="$1"
  local out="$2"
  if [ -n "${RELEASE_JSON:-}" ]; then
    if [ ! -f "$RELEASE_JSON" ]; then
      echo "RELEASE_JSON не найден: $RELEASE_JSON" >&2
      return 1
    fi
    cp "$RELEASE_JSON" "$out"
    return 0
  fi
  github_api_get "repos/${REPO}/releases/tags/${tag}" "$out"
}

build_payload() {
  local release_file="$1"
  local tag="$2"

  local draft prerelease_flag html_url body_raw assets_json
  draft="$(jq -r '.draft // .isDraft // false' "$release_file")"
  if [ "$draft" = "true" ]; then
    echo "Релиз $tag ещё черновик, в Discord не анонсируем." >&2
    return 1
  fi

  prerelease_flag="$(jq -r '.prerelease // .isPrerelease // false' "$release_file")"
  html_url="$(jq -r '.html_url // .url // empty' "$release_file")"
  if [ -z "$html_url" ]; then
    html_url="https://github.com/${REPO}/releases/tag/${tag}"
  fi
  body_raw="$(jq -r '.body // ""' "$release_file")"
  assets_json="$(jq -c '.assets // []' "$release_file")"

  local pre=false
  if is_prerelease "$tag" "$prerelease_flag"; then
    pre=true
  fi

  local title color
  if [ "$pre" = "true" ]; then
    title="Пререлиз ${tag}"
    color="$COLOR_PRERELEASE"
  else
    title="Боря (MCFriend Advanced) ${tag}"
    color="$COLOR_STABLE"
  fi

  local changelog
  changelog="$(printf '%s' "$body_raw" | strip_sha_table)"
  if [ -z "${changelog//[[:space:]]/}" ]; then
    if [ "$pre" = "true" ]; then
      changelog="Вышел пререлиз ${tag}."
    else
      changelog="Вышла новая версия ${tag}."
    fi
  fi
  changelog="$(printf '%s' "$changelog" | truncate_description "$html_url")"

  local builds
  builds="$(printf '%s' "$assets_json" | format_builds "${tag#v}")"

  local links
  links="[GitHub Release](${html_url})"
  if [ -n "$MODRINTH_ID" ]; then
    links="${links} · [Modrinth](https://modrinth.com/project/${MODRINTH_ID})"
  fi
  if [ -n "$CURSEFORGE_URL" ]; then
    links="${links} · [CurseForge](${CURSEFORGE_URL})"
  fi

  jq -n \
    --arg title "$title" \
    --arg url "$html_url" \
    --arg description "$changelog" \
    --argjson color "$color" \
    --arg links "$links" \
    --arg builds "$builds" \
    --arg footer "Sollarix-Software/mcfriend-advanced · ${tag}" \
    '{
      embeds: [
        {
          title: $title,
          url: $url,
          description: $description,
          color: $color,
          fields: [
            {name: "Ссылки", value: $links, inline: false},
            {name: "Сборки", value: $builds, inline: false}
          ],
          footer: {text: $footer}
        }
      ]
    }'
}

post_discord() {
  local payload_file="$1"
  local body status err
  body="$(mktemp)"
  err="$(mktemp)"
  # URL вебхука не передаём в argv логов: curl пишет его только при ошибке сети,
  # поэтому stderr чистим redact_secrets.
  if ! status="$(curl -sS -A "$USER_AGENT" -o "$body" -w '%{http_code}' \
      -H "Content-Type: application/json" \
      -X POST \
      --data-binary @"$payload_file" \
      "$DISCORD_WEBHOOK_URL" 2>"$err")"; then
    echo "curl не смог отправить уведомление в Discord." >&2
    redact_secrets "$(cat "$err")" >&2
    echo >&2
    rm -f "$body" "$err"
    return 1
  fi
  rm -f "$err"
  case "$status" in
    2??)
      echo "Уведомление в Discord отправлено (HTTP $status)."
      rm -f "$body"
      return 0
      ;;
    *)
      echo "Discord отклонил уведомление (HTTP $status)." >&2
      redact_secrets "$(cat "$body")" >&2
      echo >&2
      rm -f "$body"
      return 1
      ;;
  esac
}

self_test() {
  local failed=0
  expect_pre() {
    local tag="$1"
    local flag="$2"
    local want="$3"
    local got=false
    if is_prerelease "$tag" "$flag"; then
      got=true
    fi
    if [ "$got" != "$want" ]; then
      echo "FAIL prerelease $tag flag=$flag: ожидалось $want, получили $got" >&2
      failed=1
    else
      echo "ok prerelease $tag flag=$flag -> $got"
    fi
  }
  expect_pre v1.0.9 false false
  expect_pre v1.0.9-rc.1 false true
  expect_pre v1.0.9-beta.1 false true
  expect_pre v1.0.9-alpha.1 false true
  expect_pre v1.0.9 true true

  local stripped
  stripped="$(printf '%s\n' $'- Fix (#1)\n\n## Builds\n\n| File | SHA-256 | Size |\n|---|---|---|\n| `a.jar` | `00` | 1 MB |\n' | strip_sha_table)"
  if [ "$stripped" != "- Fix (#1)" ]; then
    echo "FAIL strip_sha_table: [$stripped]" >&2
    failed=1
  else
    echo "ok strip_sha_table"
  fi

  local long truncated
  long="$(python3 -c 'print("я"*4000)')"
  truncated="$(printf '%s' "$long" | truncate_description "https://example.test/release")"
  local tlen
  tlen="$(printf '%s' "$truncated" | python3 -c 'import sys; print(len(sys.stdin.read()))')"
  if [ "$tlen" -gt "$DESC_LIMIT" ]; then
    echo "FAIL truncate length ${tlen}" >&2
    failed=1
  elif [[ "$truncated" != *"Полный список изменений — на GitHub"* ]]; then
    echo "FAIL truncate missing suffix" >&2
    failed=1
  else
    echo "ok truncate -> ${tlen} chars"
  fi

  local builds
  builds="$(printf '%s' '[{"name":"mcfriend-1.0.9-1.21.1-fabric.jar"},{"name":"notes.txt"}]' | format_builds "1.0.9")"
  if [ "$builds" != "1.21.1 Fabric" ]; then
    echo "FAIL format_builds: $builds" >&2
    failed=1
  else
    echo "ok format_builds"
  fi

  local fixture payload
  fixture="$(mktemp)"
  jq -n '{
    tag_name: "v1.0.9-rc.1",
    draft: false,
    prerelease: true,
    html_url: "https://github.com/Sollarix-Software/mcfriend-advanced/releases/tag/v1.0.9-rc.1",
    body: "- Prepare rc (#1)\n\n## Builds\n\n| File | SHA-256 | Size |\n|---|---|---|\n| `mcfriend-1.0.9-rc.1-1.21.1-fabric.jar` | `AA` | 1 MB |\n",
    assets: [{name: "mcfriend-1.0.9-rc.1-1.21.1-fabric.jar"}]
  }' > "$fixture"
  payload="$(build_payload "$fixture" "v1.0.9-rc.1")"
  rm -f "$fixture"
  if [ "$(printf '%s' "$payload" | jq -r '.embeds[0].title')" != "Пререлиз v1.0.9-rc.1" ]; then
    echo "FAIL payload title" >&2
    failed=1
  elif [ "$(printf '%s' "$payload" | jq -r '.embeds[0].color')" != "$COLOR_PRERELEASE" ]; then
    echo "FAIL payload color" >&2
    failed=1
  elif printf '%s' "$payload" | jq -r '.embeds[0].description' | grep -q 'SHA-256'; then
    echo "FAIL payload still has SHA-256 table" >&2
    failed=1
  else
    echo "ok payload prerelease"
  fi

  if [ "$failed" -ne 0 ]; then
    echo "self-test: есть ошибки" >&2
    return 1
  fi
  echo "self-test: ок"
}

publish_discord() {
  local tag="$1"
  validate_tag "$tag"

  echo "Тег: $tag  dry_run: $DRY_RUN"

  if [ -z "${DISCORD_WEBHOOK_URL:-}" ] && [ "$DRY_RUN" != "1" ]; then
    echo "::warning::DISCORD_WEBHOOK_URL не задан — публикация в Discord пропущена"
    return 0
  fi

  local release_file payload_file
  release_file="$(mktemp)"
  payload_file="$(mktemp)"
  if ! load_release_json "$tag" "$release_file"; then
    rm -f "$release_file" "$payload_file"
    return 1
  fi
  if ! jq -e 'type=="object" and ((.html_url // .url // "") != "" or (.tag_name // .tagName // "") != "")' "$release_file" >/dev/null 2>&1; then
    echo "GitHub вернул неожиданный JSON релиза $tag." >&2
    rm -f "$release_file" "$payload_file"
    return 1
  fi

  if ! build_payload "$release_file" "$tag" > "$payload_file"; then
    rm -f "$release_file" "$payload_file"
    return 1
  fi
  rm -f "$release_file"

  if [ "$DRY_RUN" = "1" ]; then
    echo "dry-run: пейлоад Discord (отправки нет)"
    jq . "$payload_file"
    rm -f "$payload_file"
    return 0
  fi

  local rc=0
  post_discord "$payload_file" || rc=$?
  rm -f "$payload_file"
  return "$rc"
}

if [[ "${1:-}" == "--self-test" ]]; then
  self_test
  exit
fi

if [ -z "${TAG:-}" ]; then
  echo "Задайте TAG, например TAG=v1.0.9" >&2
  exit 1
fi
publish_discord "$TAG"
