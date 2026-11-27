#!/bin/sh
args="$1"
[ -n "$args" ] || args="$ORBIT_ARGS_FILE"

dir="$(cd "$(dirname "$0")/.." && pwd)"
cfg="$dir/persona.conf"
backupdir="$dir/.runtime/backups"
mkdir -p "$backupdir" || { echo "error: cannot create $backupdir"; exit 2; }

if [ -f "$cfg" ]; then
    stamp=$(date +%Y%m%d-%H%M%S)
    bak="$backupdir/persona.conf.$stamp.bak"
    cp "$cfg" "$bak" || { echo "error: backup failed, nothing changed"; exit 3; }
    echo "backup: $bak"
fi

cat > "$cfg" <<'EOS'
#
#
#
EOS
echo "restored: $cfg"
echo "rules now: $(grep -cE '^(\[[^]]*\])?(prefix|suffix|replace)=' "$cfg" 2>/dev/null || echo 0)"
