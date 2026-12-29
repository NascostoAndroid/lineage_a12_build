#!/usr/bin/env python3
"""Acrescenta (ou troca) propriedades num arquivo de um cpio newc, sem extrair o ramdisk.

Mantem dono, permissoes e a ordem das entradas (extrair como usuario comum trocaria o dono root).
Uso: cpio_set_prop.py <entrada.cpio> <saida.cpio> <arquivo no cpio> chave=valor [chave=valor ...]
"""
import sys

HDR = 110


def entries(data):
    off = 0
    while True:
        h = data[off:off + HDR]
        assert h[:6] in (b'070701', b'070702'), 'nao e cpio newc'
        f = [int(h[6 + 8 * i:14 + 8 * i], 16) for i in range(13)]
        namesize, filesize = f[11], f[6]
        name_end = off + HDR + namesize
        name = data[off + HDR:name_end - 1].decode()
        data_off = (name_end + 3) & ~3
        data_end = data_off + filesize
        nxt = (data_end + 3) & ~3
        yield off, h, name, data_off, filesize, nxt
        if name == 'TRAILER!!!':
            return
        off = nxt


def main():
    src, dst, target, *props = sys.argv[1:]
    data = open(src, 'rb').read()
    out = bytearray()
    done = False
    for off, h, name, doff, size, nxt in entries(data):
        if name != target:
            out += data[off:nxt]
            continue
        body = data[doff:doff + size].decode()
        lines = [l for l in body.splitlines()
                 if l.split('=', 1)[0] not in {p.split('=', 1)[0] for p in props}]
        body = ('\n'.join(lines) + '\n' + '\n'.join(props) + '\n').encode()
        hdr = h[:54] + b'%08X' % len(body) + h[62:]
        rec = bytearray(hdr) + data[off + HDR:doff]  # nome + alinhamento originais
        rec += body
        rec += b'\0' * ((-len(rec)) % 4)
        out += rec
        done = True
    if not done:
        sys.exit(f'{target} nao encontrado no cpio')
    out += b'\0' * ((-len(out)) % 512)
    open(dst, 'wb').write(out)


if __name__ == '__main__':
    main()
