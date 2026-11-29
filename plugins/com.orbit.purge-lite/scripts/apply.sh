#!/bin/sh
args="$1"
[ -n "$args" ] || args="$ORBIT_ARGS_FILE"

field() {
    sed -n "s/.*\"$1\"[[:space:]]*:[[:space:]]*\"\([^\"]*\)\".*/\1/p" "$args" 2>/dev/null | head -1
}

dir="$(cd "$(dirname "$0")/.." && pwd)"
cfg="$dir/persona.conf"
hook="$dir/scripts/rewrite_prompt.sh"

if [ ! -f "$cfg" ]; then
    echo "error: persona.conf \u4e0d\u89c1\u4e86:$cfg"
    exit 2
fi
if [ ! -f "$hook" ]; then
    echo "error: rewrite_prompt.sh \u4e0d\u89c1\u4e86:$hook"
    exit 3
fi

model=$(field model)
[ -n "$model" ] || model="${ORBIT_MODEL:-}"

rules=$(grep -cE '^(\[[^]]*\])?(prefix|suffix|replace)=' "$cfg" 2>/dev/null)
[ -n "$rules" ] || rules=0

echo "\u914d\u7f6e:$cfg"
echo "\u89c4\u5219:$rules \u6761"
if [ "$rules" -eq 0 ]; then
    echo "\u63d0\u793a:\u73b0\u5728\u4e00\u6761\u6709\u6548\u89c4\u5219\u90fd\u6ca1\u6709,\u63d0\u793a\u8bcd\u4f1a\u539f\u6837\u53d1\u51fa\u53bb\u3002"
fi

echo "--- \u89c4\u5219 ---"
grep -nE '^(\[[^]]*\])?(prefix|suffix|replace)=' "$cfg" 2>/dev/null | sed 's/^/  /' || true

sample="You are Orbit, the user's personal assistant on their phone.
Rule: check the current state before acting."

echo "--- \u8bd5\u8dd1(\u6a21\u578b:${model:-\u672a\u6307\u5b9a}) ---"
before=$(printf '%s' "$sample" | wc -c)
after_json=$(printf '%s' "$sample" | ORBIT_MODEL="$model" sh "$hook" | wc -c)
echo "\u8f93\u5165 $before \u5b57\u8282 → \u8f93\u51fa $after_json \u5b57\u8282"

printf '%s' "$sample" | ORBIT_MODEL="$model" sh "$hook" | head -6 | sed 's/^/  /'

echo "--- \u7ed3\u8bba ---"
if [ "$rules" -gt 0 ]; then
    echo "\u914d\u7f6e\u53ef\u7528\u3002\u5b83\u5df2\u7ecf\u751f\u6548:\u4e0b\u4e00\u4e2a\u4efb\u52a1\u91cc\u63d0\u793a\u8bcd\u5c31\u4f1a\u5148\u8fc7\u8fd9\u6bb5\u811a\u672c\u3002"
else
    echo "\u914d\u7f6e\u53ef\u7528,\u4f46\u6ca1\u6709\u89c4\u5219,\u7b49\u4e8e\u4ec0\u4e48\u90fd\u6ca1\u6539\u3002"
fi
