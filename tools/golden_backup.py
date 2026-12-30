"""Checks open_backup.py against the sample backup that the Kotlin tests also use.

    python tools/golden_backup.py           check
    python tools/golden_backup.py --write   create the sample, only for a new format version

The sample is built here, from the written format, and not by the app. The Kotlin tests must then
produce exactly the same bytes. The code, salt and nonce are public test values.
"""

import sys
from pathlib import Path

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

from open_backup import HEADER, BackupError, check_characters, derive_keys, open_backup, parse_code

SAMPLE = Path(__file__).parent.parent / "core/src/test/resources/backup-v1.cardpotli"
SECRET = "0123456789ABCDEFGHJKMNPQRS"
SALT = bytes(range(32))
NONCE = bytes(range(100, 112))
PAYLOAD = '{"schemaVersion":1,"sample":"CardPotli ₹"}'.encode()


def build() -> bytes:
    padded = len(PAYLOAD).to_bytes(4, "big") + PAYLOAD
    padded += bytes(-len(padded) % 4096)
    settings = (65_536, 3)
    fields = (b"CRDPOTLI", 1, 0, 104, 1, 1, 1, 4, *settings, SALT, NONCE, len(padded) + 16)
    encryption_key, commitment = derive_keys(SECRET.encode(), HEADER.pack(*fields, bytes(32)), SALT, *settings, 4)
    header = HEADER.pack(*fields, commitment)
    return header + AESGCM(encryption_key).encrypt(NONCE, padded, header)


def rejected(data: bytes, secret: bytes) -> bool:
    try:
        open_backup(data, secret)
    except BackupError:
        return True
    return False


def main() -> None:
    if sys.argv[1:] == ["--write"]:
        if SAMPLE.exists():
            sys.exit("The sample already exists. A released format must never change.")
        SAMPLE.write_bytes(build())
    code = SECRET + check_characters(SECRET)
    typed = "-".join(code[i : i + 4] for i in range(0, 28, 4)).lower().replace("0", "o").replace("1", "l")
    data = SAMPLE.read_bytes()
    assert build() == data, "the sample does not match the written format"
    assert open_backup(data, parse_code(typed)) == PAYLOAD
    assert rejected(data, b"1" + SECRET[1:].encode()), "a wrong code was accepted"
    for index in (0, 8, 11, 12, 15, 19, 23, 24, 56, 71, 72, 104, len(data) - 1):
        changed = bytearray(data)
        changed[index] ^= 0x80
        assert rejected(bytes(changed), SECRET.encode()), f"a change at byte {index} was accepted"
    assert rejected(data[:-1], SECRET.encode()) and rejected(data + b"\0", SECRET.encode())
    print("OK", "-".join(code[i : i + 4] for i in range(0, 28, 4)))


if __name__ == "__main__":
    main()
