#!/usr/bin/env bash
# Projeyi GitHub'a gönderir: git init -> commit -> (repo oluştur) -> push
#
# Kullanım:
#   ./push_to_github.sh                       # özel (private) repo, adı = klasör adı
#   ./push_to_github.sh -n glass-launcher -p  # herkese açık (public) repo
#   ./push_to_github.sh -m "Yeni özellik"     # özel commit mesajı
#
# Kimlik doğrulama (hangisi varsa o kullanılır):
#   1) GitHub CLI:   gh auth login
#   2) Token:        export GITHUB_TOKEN=ghp_xxx   (repo yetkili token)
#   3) Hiçbiri yoksa boş bir repo oluşturup URL'sini girmeniz istenir.

set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")"

BRANCH="main"
VISIBILITY="private"
DESC="Glass Launcher - iOS'tan esinlenen Android launcher"
MSG=""
NAME="$(basename "$PWD")"

usage() {
  sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'
  cat <<'EOF'

Seçenekler:
  -n AD       GitHub repo adı (varsayılan: klasör adı)
  -d AÇIKLAMA repo açıklaması
  -b DAL      dal adı (varsayılan: main)
  -m MESAJ    commit mesajı
  -p          repoyu herkese açık (public) oluştur
  -h          bu yardımı göster
EOF
}

while getopts "n:d:b:m:ph" opt; do
  case "$opt" in
    n) NAME="$OPTARG" ;;
    d) DESC="$OPTARG" ;;
    b) BRANCH="$OPTARG" ;;
    m) MSG="$OPTARG" ;;
    p) VISIBILITY="public" ;;
    h) usage; exit 0 ;;
    *) usage; exit 1 ;;
  esac
done

# GitHub repo adlarında yalnızca harf, rakam, nokta, tire ve alt çizgi olabilir.
NAME="${NAME//[^A-Za-z0-9._-]/-}"

info() { printf '\033[1;34m==>\033[0m %s\n' "$*"; }
err()  { printf '\033[1;31mHata:\033[0m %s\n' "$*" >&2; }

command -v git >/dev/null 2>&1 || { err "git kurulu değil."; exit 1; }

if [[ -z "$(git config user.name || true)" || -z "$(git config user.email || true)" ]]; then
  err "git kimliği tanımlı değil. Önce şunları çalıştırın:"
  echo '  git config --global user.name  "Adınız"' >&2
  echo '  git config --global user.email "mail@ornek.com"' >&2
  exit 1
fi

# 1) Git deposu
if [[ ! -d .git ]]; then
  info "git deposu başlatılıyor ($BRANCH)"
  git init -q
  git symbolic-ref HEAD "refs/heads/$BRANCH"
fi

CURRENT_BRANCH="$(git symbolic-ref --short HEAD 2>/dev/null || echo "$BRANCH")"
if [[ "$CURRENT_BRANCH" != "$BRANCH" ]]; then
  info "dal '$CURRENT_BRANCH' -> '$BRANCH' olarak yeniden adlandırılıyor"
  git branch -M "$BRANCH"
fi

# 2) Commit
git add -A
if git diff --cached --quiet; then
  info "Commit edilecek değişiklik yok."
else
  if [[ -z "$MSG" ]]; then
    if git rev-parse --verify -q HEAD >/dev/null; then
      MSG="Update $(date '+%Y-%m-%d %H:%M')"
    else
      MSG="Initial commit: Glass Launcher"
    fi
  fi
  info "commit: $MSG"
  git commit -q -m "$MSG"
fi

if ! git rev-parse --verify -q HEAD >/dev/null; then
  err "Henüz hiç commit yok, gönderilecek bir şey bulunamadı."
  exit 1
fi

# Token varsa HTTPS push'u ayar dosyasına yazmadan, geçici header ile yap.
push_branch() {
  local url
  url="$(git remote get-url origin)"
  if [[ -n "${GITHUB_TOKEN:-}" && "$url" == https://github.com/* ]]; then
    local auth
    auth="$(printf 'x-access-token:%s' "$GITHUB_TOKEN" | base64 | tr -d '\n')"
    git -c "http.https://github.com/.extraheader=AUTHORIZATION: basic ${auth}" push -u origin "$BRANCH"
  else
    git push -u origin "$BRANCH"
  fi
}

# 3) Uzak depo + push
if git remote get-url origin >/dev/null 2>&1; then
  info "origin zaten tanımlı: $(git remote get-url origin)"
  push_branch

elif command -v gh >/dev/null 2>&1 && gh auth status >/dev/null 2>&1; then
  info "GitHub CLI ile '$NAME' reposu oluşturuluyor ($VISIBILITY)"
  gh repo create "$NAME" "--$VISIBILITY" --description "$DESC" --source=. --remote=origin --push

elif [[ -n "${GITHUB_TOKEN:-}" ]]; then
  command -v curl >/dev/null 2>&1 || { err "curl gerekli."; exit 1; }

  info "GitHub API ile kullanıcı bilgisi alınıyor"
  USER_JSON="$(curl -fsS -H "Authorization: Bearer $GITHUB_TOKEN" -H "Accept: application/vnd.github+json" https://api.github.com/user)"
  LOGIN="$(printf '%s' "$USER_JSON" | grep -o '"login": *"[^"]*"' | head -n1 | sed 's/.*: *"\(.*\)"/\1/')"
  [[ -n "$LOGIN" ]] || { err "Token ile kullanıcı adı okunamadı."; exit 1; }

  PRIVATE_JSON=true
  [[ "$VISIBILITY" == "public" ]] && PRIVATE_JSON=false
  DESC_ESC="${DESC//\\/\\\\}"
  DESC_ESC="${DESC_ESC//\"/\\\"}"

  info "'$LOGIN/$NAME' reposu oluşturuluyor ($VISIBILITY)"
  HTTP_CODE="$(curl -sS -o /tmp/gh_create_resp.$$ -w '%{http_code}' -X POST \
    -H "Authorization: Bearer $GITHUB_TOKEN" \
    -H "Accept: application/vnd.github+json" \
    https://api.github.com/user/repos \
    -d "{\"name\":\"$NAME\",\"description\":\"$DESC_ESC\",\"private\":$PRIVATE_JSON}")"

  if [[ "$HTTP_CODE" != "201" ]]; then
    err "Repo oluşturulamadı (HTTP $HTTP_CODE). Yanıt:"
    cat /tmp/gh_create_resp.$$ >&2 || true
    rm -f /tmp/gh_create_resp.$$
    exit 1
  fi
  rm -f /tmp/gh_create_resp.$$

  git remote add origin "https://github.com/$LOGIN/$NAME.git"
  push_branch

else
  echo "GitHub CLI (gh) veya GITHUB_TOKEN bulunamadı."
  echo "github.com üzerinde boş bir repo oluşturun (README eklemeden), sonra URL'sini girin."
  read -rp "Uzak depo URL'si (ör. git@github.com:kullanici/$NAME.git): " REMOTE_URL
  [[ -n "$REMOTE_URL" ]] || { err "URL girilmedi."; exit 1; }
  git remote add origin "$REMOTE_URL"
  push_branch
fi

info "Tamamlandı: $(git remote get-url origin)"
