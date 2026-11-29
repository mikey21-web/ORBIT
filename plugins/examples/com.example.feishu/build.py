#!/usr/bin/env python3
"""\u628a\u793a\u4f8b\u63d2\u4ef6\u6253\u6210\u4e24\u4e2a zip\uff1a

- dist/com.example.feishu-skill-0.1.0.zip\uff1aP1a \u80fd\u76f4\u63a5\u5b89\u88c5\u7684\u6280\u80fd\u7248\uff08manifest.json\uff09
- dist/com.example.feishu-full-0.2.0.zip\uff1a\u7b49 P1b \u5408\u5165\u540e\u4f7f\u7528\u7684\u5de5\u5177\u7248\uff08manifest.full.json \u6539\u540d\u6210 manifest.json\uff09

\u53ea\u7528\u6807\u51c6\u5e93\uff1bzip \u6761\u76ee\u7edf\u4e00\u7528 `/`\uff0c\u4e0d\u6253\u5305 README\u3001build.py\u3001manifest.full.json \u7b49\u975e\u63d2\u4ef6\u5185\u5bb9\u3002
"""

import argparse
import pathlib
import sys
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent


def add(zf, source, arcname):
    if not source.is_file():
        raise SystemExit("missing file: {}".format(source))
    zf.write(source, arcname)


def files_under(folder):
    """\u63d2\u4ef6\u5185\u5bb9:\u8df3\u8fc7 __pycache__ \u548c .pyc,\u5b83\u4eec\u4e0d\u662f\u5b89\u88c5\u5305\u7684\u4e00\u90e8\u5206\u3002"""
    for f in sorted((ROOT / folder).rglob("*")):
        if f.is_file() and "__pycache__" not in f.parts and f.suffix != ".pyc":
            yield f


def build_skill(out_dir):
    out = out_dir / "com.example.feishu-skill-0.1.0.zip"
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zf:
        add(zf, ROOT / "manifest.json", "manifest.json")
        for f in files_under("skills"):
            add(zf, f, f.relative_to(ROOT).as_posix())
    return out


def build_full(out_dir):
    out = out_dir / "com.example.feishu-full-0.2.0.zip"
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zf:
        add(zf, ROOT / "manifest.full.json", "manifest.json")
        for folder in ("skills", "scripts"):
            for f in files_under(folder):
                add(zf, f, f.relative_to(ROOT).as_posix())
    return out


def main():
    parser = argparse.ArgumentParser(description="build Feishu plugin zips")
    parser.add_argument("--out", default=str(ROOT / "dist"), help="output directory")
    parser.add_argument("--only", choices=["skill", "full"], help="build just one variant")
    args = parser.parse_args()
    out_dir = pathlib.Path(args.out).resolve()
    out_dir.mkdir(parents=True, exist_ok=True)
    built = []
    if args.only in (None, "skill"):
        built.append(build_skill(out_dir))
    if args.only in (None, "full"):
        built.append(build_full(out_dir))
    for path in built:
        print(path)
    return 0


if __name__ == "__main__":
    sys.exit(main())
