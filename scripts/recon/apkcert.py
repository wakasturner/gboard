"""Print SHA-256 digests of signer certificates in an APK's v2/v3 signing block. Usage: apkcert.py <apk>"""
import hashlib
import struct
import sys

data = open(sys.argv[1], "rb").read()
eocd = data.rfind(b"PK\x05\x06")
cd_offset = struct.unpack_from("<I", data, eocd + 16)[0]
assert data[cd_offset - 16:cd_offset] == b"APK Sig Block 42", "no APK signing block"
block_size = struct.unpack_from("<Q", data, cd_offset - 24)[0]
start = cd_offset - (block_size + 8)
p, end = start + 8, cd_offset - 24
SCHEMES = {0x7109871A: "v2", 0xF05368C0: "v3", 0x1B93AD61: "v3.1"}


def lp(buf, off):
    n = struct.unpack_from("<I", buf, off)[0]
    return buf[off + 4:off + 4 + n], off + 4 + n


while p < end:
    size, pid = struct.unpack_from("<QI", data, p)
    value = data[p + 12:p + 8 + size]
    p += 8 + size
    if pid not in SCHEMES:
        continue
    signers, _ = lp(value, 0)
    q = 0
    while q < len(signers):
        signer, q = lp(signers, q)
        signed_data, _ = lp(signer, 0)
        _digests, r = lp(signed_data, 0)
        certs, _ = lp(signed_data, r)
        c = 0
        while c < len(certs):
            cert, c = lp(certs, c)
            print(SCHEMES[pid], hashlib.sha256(cert).hexdigest())
