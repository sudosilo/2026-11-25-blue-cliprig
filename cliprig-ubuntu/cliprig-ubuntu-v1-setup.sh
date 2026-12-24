#!/usr/bin/env bash
# BLUE PHONE EDIT: puts ClipRig on a headless Ubuntu server, or updates it. Run it again any time to update.
# It lives in its own folder, opens no ports and touches nothing else on the server.
set -euo pipefail
HOME_DIR=/opt/2026-11-25-blue-cliprig; GRADLE=8.14.3
SUDO=""; [ "$(id -u)" = 0 ] || SUDO=sudo
say(){ printf '\n%s\n' "$1"; }
say "Installing what ClipRig needs"
export DEBIAN_FRONTEND=noninteractive
$SUDO apt-get update -qq
need="git curl unzip ffmpeg xvfb fonts-noto-color-emoji ca-certificates"
command -v npx >/dev/null || need="$need npm"
J=$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1); { [ "${J:-0}" -ge 17 ] && command -v javac >/dev/null; } || need="$need openjdk-21-jdk-headless"
$SUDO apt-get install -y -qq --no-install-recommends $need >/dev/null
$SUDO mkdir -p "$HOME_DIR"; $SUDO chown "$(id -u):$(id -g)" "$HOME_DIR"
cd "$HOME_DIR"
if [ -d app-code/.git ]; then git -C app-code fetch -q --depth 1 origin main && git -C app-code reset -q --hard origin/main
else git clone -q --depth 1 --filter=blob:none --sparse https://github.com/sudosilo/2026-11-25-blue-cliprig app-code; git -C app-code sparse-checkout set app ad-footer cliprig-ubuntu; fi
if [ ! -x "gradle-$GRADLE/bin/gradle" ]; then curl -fsSL -o gradle.zip "https://services.gradle.org/distributions/gradle-$GRADLE-bin.zip"; unzip -q gradle.zip; rm gradle.zip; fi
say "Installing the hidden browser"
export PLAYWRIGHT_BROWSERS_PATH="$HOME_DIR/browser"
npx --yes playwright@latest install --with-deps chromium >"$HOME_DIR/browser.log" 2>&1 || { tail -5 "$HOME_DIR/browser.log"; exit 1; }
CHROME=$(find "$HOME_DIR/browser" -type f -name chrome | sort -V | tail -1)
[ -x "$CHROME" ] || { say "The hidden browser did not install"; exit 1; }
say "Building ClipRig"
(cd app-code/cliprig-ubuntu && "$HOME_DIR/gradle-$GRADLE/bin/gradle" --no-daemon --console=plain -q installDist)
$SUDO tee /usr/local/bin/cliprig >/dev/null <<W
#!/bin/sh
export CLIPRIG_CHROME="\${CLIPRIG_CHROME:-$CHROME}"
exec $HOME_DIR/app-code/cliprig-ubuntu/build/install/cliprig/bin/cliprig "\$@"
W
$SUDO chmod 755 /usr/local/bin/cliprig
cliprig looks >/dev/null
say "ClipRig is ready on this server. Its videos go in ~/Videos/cliprig"
