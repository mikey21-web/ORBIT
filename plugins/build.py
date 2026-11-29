#!/usr/bin/env python3
"""\u628a plugins/ \u4e0b\u7684\u6bcf\u4e2a\u63d2\u4ef6\u6253\u6210\u53ef\u5b89\u88c5\u7684 zip(manifest.json \u5728 zip \u6839,skills/scripts/docs \u539f\u6837\u5e26\u5165)\u3002"""
import json
import os
import sys
import zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
DIST = os.path.join(ROOT, "dist")

SKIP_DIRS = ("__pycache__",)
SKIP_FILES = (".DS_Store",)


def entry_name(rel: str) -> str:
    """\u76f8\u5bf9\u8def\u5f84\u8f6c\u6210 zip \u6761\u76ee\u540d,\u4e00\u5f8b `/`\u3002

    Windows \u4e0a os.path.relpath \u8fd4\u56de\u53cd\u659c\u6760,\u800c App \u7684\u5b89\u88c5\u5668\u628a\u542b\u53cd\u659c\u6760(\u6216\u5192\u53f7)\u7684\u6761\u76ee\u5224\u6210
    \u4e0d\u5b89\u5168\u8def\u5f84\u3001\u6574\u4e2a\u5305\u62d2\u88c5(PluginInstaller.checkName),\u6240\u4ee5\u5728\u5199 zip \u4e4b\u524d\u5c31\u6362\u6389\u3002
    """
    return rel.replace("\\", "/")


def plugin_entries(src: str):
    """\u9010\u4e2a\u7ed9\u51fa (zip \u6761\u76ee\u540d, \u78c1\u76d8\u8def\u5f84);__pycache__\u3001.pyc \u548c .DS_Store \u4e0d\u8fdb\u53bb\u3002"""
    for dirpath, dirnames, filenames in os.walk(src):
        dirnames[:] = sorted(d for d in dirnames if d not in SKIP_DIRS)
        for fn in sorted(filenames):
            if fn.endswith(".pyc") or fn in SKIP_FILES:
                continue
            full = os.path.join(dirpath, fn)
            yield entry_name(os.path.relpath(full, src)), full


def build() -> int:
    os.makedirs(DIST, exist_ok=True)
    plugins = [d for d in os.listdir(ROOT)
               if os.path.isdir(os.path.join(ROOT, d)) and not d.startswith(".") and d not in ("dist", "examples")]
    for p in sorted(plugins):
        src = os.path.join(ROOT, p)
        manifest_path = os.path.join(src, "manifest.json")
        if not os.path.isfile(manifest_path):
            print(f"skip {p}: no manifest.json", file=sys.stderr)
            continue
        with open(manifest_path, encoding="utf-8") as f:
            m = json.load(f)
        out = os.path.join(DIST, f"{m['id']}-{m['version']}.zip")
        with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zf:
            for arcname, full in plugin_entries(src):
                zf.write(full, arcname)
        print(f"built {os.path.relpath(out, ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(build())
