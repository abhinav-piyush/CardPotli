"""Opens a CardPotli backup without the app.

This is an independent implementation of docs/research/01-encryption.md, section 8.1. It exists so
that a backup stays readable even if the app disappears, and so that tests can compare two
implementations.

    pip install "cryptography>=44"
    python tools/open_backup.py my-backup.cardpotli > cards.json

The output is NOT encrypted. Delete it as soon as you have what you need.
"""

import getpass
import hashlib
import hmac
import struct
import sys

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.argon2 import Argon2id
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
HEADER = struct.Struct(">8sBBHBBBBII32s12sI32s")


class BackupError(Exception):
    pass


def check_characters(secret: str) -> str:
    digest = hashlib.sha256(b"cardpotli/recovery-code/v1\0" + secret.encode()).digest()
    bits = int.from_bytes(digest[:2], "big") >> 6
    return ALPHABET[bits >> 5] + ALPHABET[bits & 31]


def parse_code(typed: str) -> bytes:
    code = "".join(typed.split()).replace("-", "").upper()
    code = code.replace("I", "1").replace("L", "1").replace("O", "0")
    if len(code) != 28 or check_characters(code[:26]) != code[26:]:
        raise BackupError("This recovery code has a typing mistake.")
    return code[:26].encode()


def derive_keys(secret: bytes, header: bytes, salt: bytes, memory: int, passes: int, lanes: int):
    master = Argon2id(salt=salt, length=32, iterations=passes, lanes=lanes, memory_cost=memory).derive(secret)

    def key(label: bytes) -> bytes:
        return HKDF(hashes.SHA256(), 32, salt, label + b"\0" + header[:72]).derive(master)

    return key(b"cardpotli/backup/v1/enc"), key(b"cardpotli/backup/v1/commit")


def open_backup(data: bytes, secret: bytes) -> bytes:
    if data[:8] != b"CRDPOTLI" or len(data) < HEADER.size:
        raise BackupError("This is not a CardPotli backup.")
    header = data[: HEADER.size]
    (_, major, _, header_length, kdf, suite, secret_type, lanes, memory, passes, salt, nonce, length,
     commitment) = HEADER.unpack(header)
    if major != 1 or (kdf, suite, secret_type) != (1, 1, 1):
        raise BackupError("This backup was made by a newer version of CardPotli.")
    within_limits = (
        header_length == HEADER.size
        and 65_536 <= memory <= 262_144
        and 3 <= passes <= 16
        and 1 <= lanes <= 8
        and 4_112 <= length <= 4 * 1024 * 1024
        and length == len(data) - HEADER.size
    )
    if not within_limits:
        raise BackupError("This backup is damaged.")
    encryption_key, expected = derive_keys(secret, header, salt, memory, passes, lanes)
    if not hmac.compare_digest(expected, commitment):
        raise BackupError("This code does not open this backup.")
    try:
        padded = AESGCM(encryption_key).decrypt(nonce, data[HEADER.size:], header)
    except InvalidTag:
        raise BackupError("This backup is damaged.") from None
    size = int.from_bytes(padded[:4], "big")
    if len(padded) % 4096 or size > len(padded) - 4 or any(padded[4 + size:]):
        raise BackupError("This backup is damaged.")
    return padded[4 : 4 + size]


def main() -> None:
    if len(sys.argv) != 2:
        sys.exit("Usage: python tools/open_backup.py FILE")
    with open(sys.argv[1], "rb") as file:
        data = file.read(4 * 1024 * 1024 + HEADER.size + 1)
    try:
        payload = open_backup(data, parse_code(getpass.getpass("Recovery code: ")))
    except BackupError as error:
        sys.exit(str(error))
    sys.stdout.buffer.write(payload)


if __name__ == "__main__":
    main()
