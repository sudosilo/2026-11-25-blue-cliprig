#!/usr/bin/env bash
# BLUE PHONE EDIT: links a YouTube channel to the ClipRig uploader. The keys go straight from this phone
# into the repo's GitHub secrets. Nothing is printed and nothing is written to a file.
set -uo pipefail
REPO="${CLIPRIG_REPO:-sudosilo/2026-11-25-blue-cliprig}"
AUTH="${CLIPRIG_AUTH:-https://oauth2.googleapis.com}"; YT="${CLIPRIG_YT:-https://www.googleapis.com/youtube/v3}"
stop(){ printf '\n%s\n' "$1"; exit 1; }
clean(){ printf '%s' "$1" | tr -d '[:space:]'; }
if command -v pkg >/dev/null && [ -n "${PREFIX:-}" ]; then for p in gh jq curl; do command -v $p >/dev/null || pkg install -y $p; done; fi
for p in gh jq curl; do command -v $p >/dev/null || stop "This needs $p, and it would not install."; done
gh auth status >/dev/null 2>&1 || gh auth login -h github.com -p https -w || stop "GitHub sign in did not finish."
printf '\nPaste the client ID, then press Enter.\n'; read -r ID; ID=$(clean "$ID")
case "$ID" in *.apps.googleusercontent.com) ;; *) stop "That is not a client ID. It ends in apps.googleusercontent.com. Run the command again.";; esac
printf '\nPaste the client secret, then press Enter. It stays hidden, so the line looks empty.\n'; read -rs SECRET; SECRET=$(clean "$SECRET"); echo
[ -n "$SECRET" ] || stop "No secret was pasted. Run the command again."
post(){ local u="$1"; shift; printf '%s' "$BODY" | curl -sS --max-time 30 --data-binary @- "$u"; }
enc(){ jq -rn --arg v "$1" '$v|@uri'; }
BODY="client_id=$(enc "$ID")&scope=$(enc https://www.googleapis.com/auth/youtube)"; R=$(post "$AUTH/device/code")
CODE=$(jq -r '.user_code // empty' <<<"$R"); DEV=$(jq -r '.device_code // empty' <<<"$R"); URL=$(jq -r '.verification_url // .verification_uri // empty' <<<"$R"); WAIT=$(jq -r '.interval // 5' <<<"$R")
[ -n "$CODE" ] || stop "Google said no: $(jq -r '.error_description // .error // "no answer"' <<<"$R")"
printf '\n*****************************\n\n   YOUR CODE:  %s\n\n*****************************\n\nOpen this page and type the code:\n%s\n\nPick the account that owns your YouTube channel. Waiting for you...\n' "$CODE" "$URL"
command -v termux-open-url >/dev/null && { sleep 4; termux-open-url "$URL"; }
END=$((SECONDS+$(jq -r '.expires_in // 1800' <<<"$R")))
while :; do
  [ $SECONDS -lt $END ] || stop "The code ran out. Run the command again."
  sleep "$WAIT"
  BODY="client_id=$(enc "$ID")&client_secret=$(enc "$SECRET")&device_code=$(enc "$DEV")&grant_type=$(enc urn:ietf:params:oauth:grant-type:device_code)"; R=$(post "$AUTH/token") || continue
  E=$(jq -r '.error // empty' <<<"$R")
  case "$E" in
    "") break;; authorization_pending) ;; slow_down) WAIT=$((WAIT+5));;
    access_denied) stop "Google says the approval was turned down.";;
    *) stop "Google said no: $(jq -r '.error_description // .error' <<<"$R")";;
  esac
done
REFRESH=$(jq -r '.refresh_token // empty' <<<"$R"); ACCESS=$(jq -r '.access_token // empty' <<<"$R")
[ -n "$REFRESH" ] || stop "Google did not send a lasting key. Run the command again."
C=$(printf 'header = "Authorization: Bearer %s"\n' "$ACCESS" | curl -sS --max-time 30 -K - "$YT/channels?part=snippet&mine=true")
NAME=$(jq -r '.items[0].snippet.title // empty' <<<"$C")
if [ -z "$NAME" ]; then
  case "$C" in *accessNotConfigured*|*SERVICE_DISABLED*) stop "One switch is still off in Google. Turn on YouTube Data API here, then run the command again:
https://console.cloud.google.com/apis/library/youtube.googleapis.com";; esac
  stop "That Google account has no YouTube channel on it. Run the command again and pick the other account."
fi
put(){ printf '%s' "$2" | gh secret set "$1" --repo "$REPO" >/dev/null || stop "GitHub would not store $1."; }
put YT_CLIENT_ID "$ID"; put YT_CLIENT_SECRET "$SECRET"; put YT_REFRESH_TOKEN "$REFRESH"
printf '\nDONE. ClipRig is linked to the channel: %s\n' "$NAME"
