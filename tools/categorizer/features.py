"""Feature extraction for the merchant classifier.

MUST stay byte-for-byte identical to app/src/main/java/com/kharcha/app/parse/MerchantModel.kt
(`MerchantFeatures`). The JUnit parity test checks a few known hashes.
"""
import re

BITS = 20
MASK = (1 << BITS) - 1

_split_alnum = re.compile(r"(?<=[a-z])(?=[0-9])|(?<=[0-9])(?=[a-z])")
_non_alnum = re.compile(r"[^a-z0-9]+")


def fnv1a(s: str) -> int:
    h = 0x811C9DC5
    for b in s.encode("utf-8"):
        h ^= b
        h = (h * 0x01000193) & 0xFFFFFFFF
    return h


def tokens(name: str, vpa: str | None = None) -> list[str]:
    parts = []
    for raw in (name or "", vpa or ""):
        s = raw.lower()
        if "@" in s:
            s = s.split("@", 1)[0]  # the handle's bank part says nothing about the payee
        s = _split_alnum.sub(" ", s)
        s = _non_alnum.sub(" ", s)
        for t in s.split():
            if t.isdigit():
                t = "#long" if len(t) >= 8 else "#num"
            parts.append(t)
    # Drop a vpa that only repeats the name.
    seen, out = set(), []
    for t in parts:
        if t not in seen:
            seen.add(t)
            out.append(t)
    return out


def features(name: str, vpa: str | None = None) -> list[str]:
    toks = tokens(name, vpa)
    feats = []
    for i, t in enumerate(toks):
        feats.append("w:" + t)
        if not t.startswith("#"):
            w = "<" + t + ">"
            for n in (3, 4, 5):
                for j in range(0, len(w) - n + 1):
                    feats.append("c:" + w[j:j + n])
        if i + 1 < len(toks):
            feats.append("b:" + t + "_" + toks[i + 1])
    if len(toks) == 0:
        feats.append("empty")
    return feats


def hashed(name: str, vpa: str | None = None) -> list[int]:
    return [fnv1a(f) & MASK for f in features(name, vpa)]
