#!/usr/bin/env python3
"""Makes a new key for Extras (the sections opened from the Telegram channel) and its fingerprint.

Pin the key in the Telegram channel; put only the fingerprint first in CODES in both Extras.kt files. Never commit the key.
"""
import hashlib
import secrets

LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"  # without I, L, O, 0 and 1, which look alike
code = "GOAT-" + "-".join("".join(secrets.choice(LETTERS) for _ in range(4)) for _ in range(3))
print("Key (for Telegram):      ", code)
print("Fingerprint (for the app):", hashlib.sha256(code.replace("-", "").encode()).hexdigest())
