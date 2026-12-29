#!/usr/bin/env python3
"""Lista as dependencias (NEEDED) de blobs do firmware que o build do LineageOS ainda nao fornece.

Uso: scripts/blob-deps.py <dump> <out_produto> <blob>...
  dump         firmware desmontado (com vendor/)
  out_produto  out/target/product/<device> do ultimo build
  blob         caminho relativo ao dump, ex.: vendor/lib64/sensors.sensorhub.so

Imprime, um por linha, os blobs que faltam (incluindo os pedidos), prontos para uma lista de
proprietary-files. Bibliotecas que nao estao nem no build nem no vendor de fabrica vao para stderr.
Roda no container (usa readelf).
"""
import os
import subprocess
import sys


def needed(path):
    out = subprocess.run(["readelf", "-dW", path], capture_output=True, text=True).stdout
    return [line.split("[", 1)[1].rstrip("]") for line in out.splitlines() if "(NEEDED)" in line]


def main():
    dump, prod, roots = sys.argv[1], sys.argv[2], sys.argv[3:]
    parts = ["vendor", "odm", "system", "system_ext", "product", "apex"]

    def built(libdir, name):
        if any(os.path.exists(os.path.join(prod, p, libdir, name)) for p in parts):
            return True
        # bibliotecas de APEX (libc, libm, libdl, libc++ ...) vem do runtime
        return name in {"libc.so", "libm.so", "libdl.so", "libc++.so", "liblog.so"}

    result, missing, seen = [], set(), set()
    queue = list(roots)
    while queue:
        rel = queue.pop()
        if rel in seen:
            continue
        seen.add(rel)
        src = os.path.join(dump, rel)
        if not os.path.exists(src):
            missing.add(rel)
            continue
        if not os.path.exists(os.path.join(prod, rel)):
            result.append(rel)
        if rel.startswith(("vendor/etc/", "vendor/firmware/")):
            continue
        libdir = "lib64" if "/lib64/" in rel or "/bin/" in rel else "lib"
        for name in needed(src):
            if built(libdir, name):
                continue
            cand = f"vendor/{libdir}/{name}"
            if os.path.exists(os.path.join(dump, cand)):
                queue.append(cand)
            else:
                missing.add(f"{cand} (pedido por {rel})")
    for rel in sorted(result):
        print(rel)
    for m in sorted(missing):
        print("NAO ENCONTRADO:", m, file=sys.stderr)


if __name__ == "__main__":
    main()
