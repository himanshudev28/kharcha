"""Train the offline merchant classifier and export it for the app.

    python3 -I tools/categorizer/train.py

Reads tools/categorizer/train.tsv (name<TAB>CATEGORY), tunes the smoothing and the confidence
threshold on a 15% validation split, retrains on everything and writes
app/src/main/assets/merchant_model.bin. Binary Naive Bayes over hashed word / char n-gram
features (see features.py). Stdlib only.

Binary format, little endian:
  b"KCM2", i32 nClasses, per class [u8 len, utf8 name, i32 docCount, i32 featTotal],
  f32 alpha, f32 threshold, f32 temperature, i32 vocab, i32 nFeatures, i32 hashes[nFeatures] (ascending),
  u8 entriesPerFeature[nFeatures], u8 classes[nEntries], u16 counts[nEntries]
"""
import math
import os
import random
import struct
import sys
from collections import Counter, defaultdict

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from features import hashed  # noqa: E402
import extra  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "merchant_model.bin")


def load(path):
    rows = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            parts = line.rstrip("\n").split("\t")
            if len(parts) >= 2 and parts[0].strip() and parts[1].strip():
                rows.append((parts[0].strip(), parts[1].strip()))
    return rows


class NB:
    def __init__(self, classes, alpha):
        self.classes = classes
        self.alpha = alpha
        self.doc = Counter()
        self.tot = Counter()
        self.cnt = defaultdict(Counter)  # feature -> class -> count

    def fit(self, rows):
        for name, cat in rows:
            c = self.classes.index(cat)
            self.doc[c] += 1
            for h in set(hashed(name)):
                self.cnt[h][c] += 1
                self.tot[c] += 1
        self._prep()
        return self

    def prune(self, min_total):
        for h in [h for h, cc in self.cnt.items() if sum(cc.values()) < min_total]:
            for c, n in self.cnt[h].items():
                self.tot[c] -= n
            del self.cnt[h]
        self._prep()

    def _prep(self):
        n = sum(self.doc.values())
        k = len(self.classes)
        self.vocab = len(self.cnt)
        self.prior = [math.log((self.doc[c] + 1) / (n + k)) for c in range(k)]
        self.den = [math.log(self.tot[c] + self.alpha * self.vocab) for c in range(k)]

    def scores(self, name):
        k = len(self.classes)
        s = list(self.prior)
        for h in set(hashed(name)):
            cc = self.cnt.get(h)
            if cc is None:
                continue
            for c in range(k):
                s[c] += math.log(cc.get(c, 0) + self.alpha) - self.den[c]
        return s

    def proba(self, name, temp=None):
        s = self.scores(name)
        t = temp if temp is not None else getattr(self, "temp", 1.0)
        s = [x / t for x in s]
        k = len(self.classes)
        m = max(s)
        e = [math.exp(x - m) for x in s]
        z = sum(e)
        best = max(range(k), key=lambda c: s[c])
        return best, e[best] / z


def evaluate(model, rows, threshold=0.0):
    """Precision of real-category answers, and coverage over rows that have a real category.
    Predicting OTHER, or being below threshold, counts as abstaining."""
    answered = correct = answerable = 0
    for name, cat in rows:
        c, p = model.proba(name)
        if cat != "OTHER":
            answerable += 1
        if p >= threshold and model.classes[c] != "OTHER":
            answered += 1
            correct += model.classes[c] == cat
    return correct / max(answered, 1), answered / max(answerable, 1)


def accuracy(model, rows):
    return sum(model.classes[model.proba(n)[0]] == c for n, c in rows) / len(rows)


def calibrate(model, rows):
    """Temperature that minimises log-loss on validation: NB is wildly overconfident."""
    cached = [(model.scores(n), model.classes.index(c)) for n, c in rows]
    best = (1e18, 1.0)
    for t in [1, 2, 3, 4, 5, 6, 8, 10, 12, 15, 20, 25, 30, 40]:
        nll = 0.0
        for s, y in cached:
            z = [x / t for x in s]
            m = max(z)
            nll -= z[y] - m - math.log(sum(math.exp(x - m) for x in z))
        if nll < best[0]:
            best = (nll, t)
    return best[1]


def main():
    rows = load(os.path.join(HERE, "train.tsv")) + extra.rows()
    labels = defaultdict(set)
    for n, c in rows:
        labels[n.lower()].add(c)
    rows = [(n, c) for n, c in rows if len(labels[n.lower()]) == 1]  # drop names with conflicting labels
    rows = list({n.lower(): (n, c) for n, c in rows}.values())
    classes = sorted({c for _, c in rows})
    rnd = random.Random(7)
    rnd.shuffle(rows)
    by = defaultdict(list)
    for r in rows:
        by[r[1]].append(r)
    train, val = [], []
    for c, rs in by.items():
        cut = max(1, int(len(rs) * 0.15))
        val += rs[:cut]
        train += rs[cut:]
    print(f"{len(rows)} rows, {len(classes)} classes; train {len(train)} / val {len(val)}")

    best = None
    for alpha in (0.05, 0.1, 0.3, 0.5, 1.0):
        for prune in (1, 2):
            m = NB(classes, alpha).fit(train)
            if prune > 1:
                m.prune(prune)
            acc = accuracy(m, val)
            print(f"  alpha={alpha:<4} prune<{prune}: val accuracy {acc:.3f}  features {len(m.cnt)}")
            if best is None or acc > best[0] + 0.002 or (abs(acc - best[0]) <= 0.002 and prune > best[2]):
                best = (acc, alpha, prune)
    _, alpha, prune = best
    m = NB(classes, alpha).fit(train)
    if prune > 1:
        m.prune(prune)

    m.temp = calibrate(m, val)
    print(f"temperature {m.temp}")
    # Lowest threshold that keeps validation precision >= 93%.
    threshold = 0.99
    for t in [x / 100 for x in range(20, 100)]:
        prec, cov = evaluate(m, val, t)
        if prec >= 0.93:
            threshold = t
            break
    prec, cov = evaluate(m, val, threshold)
    print(f"chosen alpha={alpha} prune<{prune} threshold={threshold}: val precision {prec:.3f} at coverage {cov:.3f}")

    final = NB(classes, alpha).fit(rows)
    if prune > 1:
        final.prune(prune)
    final.temp = m.temp
    write(final, threshold)


def write(m, threshold):
    hashes = sorted(m.cnt)
    per, cls, cnts = [], [], []
    for h in hashes:
        items = sorted(m.cnt[h].items())
        per.append(len(items))
        for c, n in items:
            cls.append(c)
            cnts.append(min(n, 65535))
    out = bytearray(b"KCM2")
    out += struct.pack("<i", len(m.classes))
    for i, c in enumerate(m.classes):
        b = c.encode()
        out += struct.pack("<B", len(b)) + b + struct.pack("<ii", m.doc[i], m.tot[i])
    out += struct.pack("<fffii", m.alpha, threshold, m.temp, m.vocab, len(hashes))
    out += struct.pack(f"<{len(hashes)}i", *[h if h < 2**31 else h - 2**32 for h in hashes])
    out += bytes(per)
    out += bytes(cls)
    out += struct.pack(f"<{len(cnts)}H", *cnts)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "wb") as f:
        f.write(out)
    print(f"wrote {OUT} ({len(out) / 1024:.0f} KB, {len(hashes)} features, {len(cls)} entries)")


if __name__ == "__main__":
    main()
