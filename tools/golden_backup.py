"""Checks open_backup.py against the two sample backups that the Kotlin tests also use.

    python tools/golden_backup.py           check
    python tools/golden_backup.py --write   create a missing sample, only for a new format version

The samples are built here, from the written format, and not by the app. The Kotlin tests must then
produce exactly the bytes of the first one, and open the card in the second one, which has its own
lock. The code, PIN, salts and nonces are public test values, and the card number is a test number.
"""

import base64
import hashlib
import json
import sys
from pathlib import Path

from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.argon2 import Argon2id
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

from open_backup import (
    HEADER,
    LOCK_HEADER,
    BackupError,
    check_characters,
    derive_keys,
    open_backup,
    open_card,
    open_locked_cards,
    parse_code,
)

RESOURCES = Path(__file__).parent.parent / "core/src/test/resources"
SAMPLE = RESOURCES / "backup-v1.cardpotli"
LOCKED_SAMPLE = RESOURCES / "backup-locked-card.cardpotli"
CARD_PIN = "830264"
SECRET = "0123456789ABCDEFGHJKMNPQRS"
SALT = bytes(range(32))
NONCE = bytes(range(100, 112))
PAYLOAD = '{"schemaVersion":1,"sample":"CardPotli ₹"}'.encode()


def lock_card(details: dict) -> str:
    header = LOCK_HEADER.pack(0, 4, 0, 65_536, 3, bytes(range(200, 232)))
    key = Argon2id(salt=header[12:], length=32, iterations=3, lanes=4, memory_cost=65_536).derive(CARD_PIN.encode())
    salt, nonce = bytes(range(50, 82)), bytes(range(90, 102))

    def expand(use: bytes) -> bytes:
        label = b"cardpotli/vault/v1/card/" + use + b"\0" + hashlib.sha256(header).digest()
        return HKDF(hashes.SHA256(), 32, salt, label).derive(key)

    opening = salt + nonce + expand(b"commit")
    text = json.dumps(details, ensure_ascii=False).encode()
    return base64.b64encode(header + opening + AESGCM(expand(b"enc")).encrypt(nonce, text, opening)).decode()


DETAILS = {"number": "4242424242424242", "expiry": "08/29", "cvv": "123", "holder": "A TESTER", "notes": "₹"}


def locked_payload() -> bytes:
    card = {"nickname": "Gold", "bank": "Test Bank", "network": "VISA", "kind": "CREDIT", "colour": "TEAL", "pinned": False}
    card |= {"category": "Fuel", "lock": "PIN", "lastFour": "4242", "locked": lock_card(DETAILS)}
    own = [{"name": "Fuel"}]
    content = {"schemaVersion": 2, "createdAt": "2026-12-31T10:15:30Z", "cards": [card], "categories": own}
    return json.dumps(content, ensure_ascii=False).encode()


def build(payload: bytes) -> bytes:
    padded = len(payload).to_bytes(4, "big") + payload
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
    samples = {SAMPLE: PAYLOAD, LOCKED_SAMPLE: locked_payload()}
    if sys.argv[1:] == ["--write"]:
        missing = [(file, payload) for file, payload in samples.items() if not file.exists()]
        if not missing:
            sys.exit("The samples already exist. A released format must never change.")
        for file, payload in missing:
            file.write_bytes(build(payload))
    code = SECRET + check_characters(SECRET)
    typed = "-".join(code[i : i + 4] for i in range(0, 28, 4)).lower().replace("0", "o").replace("1", "l")
    data = SAMPLE.read_bytes()
    for file, payload in samples.items():
        assert file.read_bytes() == build(payload), f"{file.name} does not match the written format"
    assert open_backup(data, parse_code(typed)) == PAYLOAD
    assert rejected(data, b"1" + SECRET[1:].encode()), "a wrong code was accepted"
    for index in (0, 8, 11, 12, 15, 19, 23, 24, 56, 71, 72, 104, len(data) - 1):
        changed = bytearray(data)
        changed[index] ^= 0x80
        assert rejected(bytes(changed), SECRET.encode()), f"a change at byte {index} was accepted"
    assert rejected(data[:-1], SECRET.encode()) and rejected(data + b"\0", SECRET.encode())
    payload = open_backup(LOCKED_SAMPLE.read_bytes(), parse_code(typed))
    locked = json.loads(payload)["cards"][0]["locked"]
    assert b"4242424242424242" not in payload
    assert open_card(locked, "830265") is None, "a wrong PIN opened the card"
    tries = iter(["1", CARD_PIN])
    card = json.loads(open_locked_cards(payload, lambda _: next(tries)))["cards"][0]
    assert {name: card[name] for name in DETAILS} == DETAILS and "locked" not in card
    assert json.loads(open_locked_cards(payload, lambda _: "")) == json.loads(payload), "a skipped card changed"
    print("OK", "-".join(code[i : i + 4] for i in range(0, 28, 4)))


if __name__ == "__main__":
    main()
