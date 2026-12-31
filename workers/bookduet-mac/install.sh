#!/bin/bash
# BookDuet's English voices on a Mac with an Apple chip: installs them, or a newer version of them.
#   bash install.sh                       the voices, started now and whenever you log in
#   bash install.sh allow '<public key>'  lets the server with this key reach the voices, and nothing else on this Mac
#   bash install.sh allow '<public key>' <port>   and the language model that answers on this port of the Mac
#   bash install.sh remove                takes all of it away again
set -euo pipefail
cd "$(dirname "$0")"

name=org.bookduet.voices
port=8090
home="$HOME/Library/Application Support/BookDuet"
agent="$HOME/Library/LaunchAgents/$name.plist"
log="$HOME/Library/Logs/$name.log"
keys="$HOME/.ssh/authorized_keys"
uv_version=0.14.0
uv_sum=9f29a3f22aff771cb5695eb5e3f77e359177e6d09ea0278b0aa3928ec6b63fb1

fail() { echo "error: $1" >&2; exit 1; }

# Writes the keys that may log in here once more: all but ours, then $1.
write_keys() {
  local new="$keys.new"
  mkdir -p -m 700 "$(dirname "$keys")"
  (umask 077; { if [ -f "$keys" ]; then grep -vF " $name" "$keys" || true; fi; } > "$new")
  if [ -n "$1" ]; then echo "$1" >> "$new"; fi
  mv -f "$new" "$keys"
}

allow() {
  [[ "$1" =~ ^ssh-ed25519\ [A-Za-z0-9+/=]+(\ .*)?$ ]] || fail "that is no public key: it begins with ssh-ed25519"
  # With a wrong one the whole key would be refused.
  [[ -z "$2" || "$2" =~ ^[1-9][0-9]{0,4}$ && "$2" -le 65535 ]] || fail "that is no port: it is a number up to 65535"
  local kind key model=""
  if [ -n "$2" ]; then model=",permitopen=\"127.0.0.1:$2\""; fi
  read -r kind key _ <<< "$1"
  write_keys "restrict,port-forwarding,permitopen=\"127.0.0.1:$port\"$model,permitlisten=\"127.0.0.1:1\",command=\"/usr/bin/false\" $kind $key $name"
  echo "The server with this key can reach the voices now${2:+, and port $2}."
}

stop() {
  launchctl bootout "gui/$UID/$name" 2> /dev/null || return 0
  # It answers before the program is gone.
  while launchctl print "gui/$UID/$name" > /dev/null 2>&1; do sleep 1; done
}

remove() {
  stop
  rm -rf "$home" "$agent" "$log"
  if grep -qsF " $name" "$keys"; then write_keys ""; fi
  echo "The voices are gone from this Mac."
}

install() {
  [ "$(uname -sm)" = "Darwin arm64" ] || fail "this needs a Mac with an Apple chip"
  mkdir -p "$home/program" "$(dirname "$agent")" "$(dirname "$log")"
  export UV_PYTHON_INSTALL_DIR="$home/python" UV_CACHE_DIR="$home/cache" UV_PYTHON_PREFERENCE=only-managed
  export HF_HOME="$home/models" HF_HUB_DISABLE_TELEMETRY=1

  if [ "$("$home/uv" --version 2> /dev/null | cut -d' ' -f2)" != "$uv_version" ]; then
    curl -fsSL --retry 5 -o "$home/uv.tar.gz" \
      "https://github.com/astral-sh/uv/releases/download/$uv_version/uv-aarch64-apple-darwin.tar.gz"
    echo "$uv_sum  $home/uv.tar.gz" | shasum -a 256 -c - > /dev/null || fail "uv is not what it should be"
    tar -xzf "$home/uv.tar.gz" -C "$home" --strip-components 1 uv-aarch64-apple-darwin/uv
    rm "$home/uv.tar.gz"
  fi

  stop
  cp pyproject.toml uv.lock turns.py reader.py voices.py "$home/program/"
  "$home/uv" sync --frozen --project "$home/program"
  rm -rf "$home/cache"
  echo "Getting the model, 5 GB the first time"
  (cd "$home/program" && .venv/bin/python -c 'import reader; reader.fetch()')

  # Offline from here on: nothing that is read leaves the Mac, but back to the server.
  cat > "$agent" <<END
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>$name</string>
  <key>ProgramArguments</key><array><string>$home/program/.venv/bin/python</string><string>voices.py</string></array>
  <key>WorkingDirectory</key><string>$home/program</string>
  <key>EnvironmentVariables</key>
  <dict>
    <key>HF_HOME</key><string>$HF_HOME</string>
    <key>HF_HUB_OFFLINE</key><string>1</string>
    <key>VOICES_PORT</key><string>$port</string>
  </dict>
  <key>RunAtLoad</key><true/>
  <key>KeepAlive</key><true/>
  <key>ProcessType</key><string>Interactive</string>
  <key>StandardOutPath</key><string>$log</string>
  <key>StandardErrorPath</key><string>$log</string>
</dict>
</plist>
END
  launchctl bootstrap "gui/$UID" "$agent" || fail "log in to this Mac on its own screen first, then run this again"
  for _ in $(seq 30); do
    if curl -fs "http://127.0.0.1:$port/health" > /dev/null; then
      echo "The voices are ready. What goes wrong is in $log"
      return
    fi
    sleep 1
  done
  fail "the voices don't answer; see $log"
}

case "${1-}" in
  "") install ;;
  allow) allow "${2-}" "${3-}" ;;
  remove) remove ;;
  *) fail "there is only: install.sh, install.sh allow '<public key>' [port], install.sh remove" ;;
esac
