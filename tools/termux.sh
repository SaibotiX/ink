# Claude Code for Canvas, on the device itself. In Termux: sh /sdcard/canvas.sh
# It gets a small Ubuntu of its own (~/canvas-ubuntu) and is installed there as Anthropic publishes it; you sign in with your own account.
# Termux gets `proot`, which runs that Ubuntu, and one command, `canvas`; nothing in it is upgraded. (proot-distro would upgrade openssl, and the llama.cpp server here needs its own.)
# To be rid of it all: rm -rf ~/canvas-ubuntu $PREFIX/bin/canvas
set -e
R=$(cd ~ && pwd -P)/canvas-ubuntu; U=https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release
command -v proot > /dev/null || { echo '== proot'; apt-get update; apt-get install -y --no-install-recommends proot; }

cat > "$PREFIX/bin/canvas" <<'END'
#!/data/data/com.termux/files/usr/bin/sh
# made by /sdcard/canvas.sh
#   canvas            Claude Code, to talk to, to sign in, to see to it
#   canvas PORT:KEY   the app calls: a page was handed over. ./ink comes out of the app, so the two always fit
#   canvas sh -c ...  anything else in that Ubuntu
R=$(cd ~ && pwd -P)/canvas-ubuntu; unset LD_PRELOAD # the real path: proot leaves links behind that begin with it
f=; for n in stat version uptime loadavg; do cat /proc/$n > /dev/null 2>&1 || f="$f -b $R/.proc/$n:/proc/$n"; done # Android hides these
[ -r /sdcard ] && f="$f -b /sdcard"
u() { proot --kill-on-exit --link2symlink --sysvipc -L -0 -r "$R" -w /root/canvas -b /dev -b /dev/urandom:/dev/random -b /proc -b /proc/self/fd:/dev/fd -b /sys -b "$R/tmp:/dev/shm" $f \
  /usr/bin/env -i HOME=/root USER=root LANG=C.UTF-8 TZ="$(getprop persist.sys.timezone 2> /dev/null)" TERM="${TERM:-xterm-256color}" BROWSER=/usr/local/bin/xdg-open PATH=/root/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin "$@"; }
if [ $# = 1 ]; then
  u sh -c 'umask 077; printf %s "$1" > .door; curl -sf -H "Authorization: Bearer ${1#*:}" "http://127.0.0.1:${1%:*}/project.tgz" | tar xz && exec ./ink stay' canvas "$1"
elif [ $# -gt 1 ]; then u "$@"
else # a link that wants to be opened in there is left in .url, and opened out here
  (while sleep 1; do [ -s "$R/root/.url" ] && { l=$(cat "$R/root/.url"); rm "$R/root/.url"; termux-open-url "$l"; }; done) & w=$!
  u claude; kill $w
fi
END
chmod 700 "$PREFIX/bin/canvas"

if [ ! -x "$R/usr/bin/env" ]; then
  echo '== Ubuntu'; case $(uname -m) in aarch64) a=arm64;; x86_64) a=amd64;; *) echo "not for $(uname -m)"; exit 1;; esac
  rm -rf "$R"; mkdir -p "$R"; cd "$R"; l=$(curl -fsSL $U/SHA256SUMS | grep "base-$a.tar.gz" | tail -1); t=${l#*\*}
  curl -fL -# -O "$U/$t"; echo "$l" | sha256sum -c -; (unset LD_PRELOAD; proot --link2symlink -0 tar xzf "$t" --no-same-owner --exclude='dev/*'); rm "$t"
  mkdir -p .proc root/canvas; rm -f etc/resolv.conf; printf 'nameserver 1.1.1.1\nnameserver 9.9.9.9\n' > etc/resolv.conf; printf '127.0.0.1 localhost\n::1 localhost\n' > etc/hosts
  { echo 'cpu  1 0 1 1 0 0 0 0 0 0'; for i in 0 1 2 3 4 5 6 7; do echo "cpu$i 1 0 1 1 0 0 0 0 0 0"; done; echo 'btime 1700000000'; } > .proc/stat
  echo "Linux version $(uname -r) (canvas) #1 SMP" > .proc/version; echo '1000.00 1000.00' > .proc/uptime; echo '0.10 0.10 0.10 1/100 1000' > .proc/loadavg
  printf '#!/bin/sh\nprintf %%s "$1" > ~/.url\n' > usr/local/bin/xdg-open; chmod 755 usr/local/bin/xdg-open; cd
fi
canvas sh -c 'command -v curl > /dev/null && python3 -c "import PIL" 2> /dev/null' || { echo '== Python'
  canvas sh -c 'export DEBIAN_FRONTEND=noninteractive; apt-get -q update && apt-get -q install -y --no-install-recommends python3 python3-pil curl ca-certificates'; }
canvas sh -c 'command -v claude > /dev/null' || { echo '== Claude Code'; canvas bash -c 'set -o pipefail; curl -fsSL https://claude.ai/install.sh | bash'; }

# Termux starts something for another app only if this is set. The app needs the permission for it as well, and asks you
mkdir -p ~/.termux; f=~/.termux/termux.properties; grep -qs '^ *allow-external-apps *= *true' $f || { echo 'allow-external-apps = true' >> $f; termux-reload-settings || true; }

canvas sh -c 'claude auth status > /dev/null 2>&1' || { echo '== Sign in: the browser opens by itself'
  (while sleep 1; do [ -s "$R/root/.url" ] && { l=$(cat "$R/root/.url"); rm "$R/root/.url"; termux-open-url "$l"; }; done) & w=$!
  canvas claude auth login; kill $w; }
echo; echo 'Done. On the page: double tap, then "claude: ..." until it says termux.'
