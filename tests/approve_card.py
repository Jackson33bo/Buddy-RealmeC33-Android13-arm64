"""Where the "Approve" button of Vexa's approval card is, from a raw `screencap` on stdin: "x y", or nothing.
By its looks and not with uiautomator, which would switch Vexa's accessibility service off while it works."""
import struct, sys

d = sys.stdin.buffer.read()
if len(d) < 16:
    sys.exit()
w, h = struct.unpack("<II", d[:8])
base = len(d) - w * h * 4


def cyan(x, y):
    r, g, b = d[base + (y * w + x) * 4:][:3]
    return r < 150 and g > 185 and b > 205


def run(y):  # the widest cyan stretch in the right half of this row
    best = at = None
    for x in range(w * 55 // 100, w, 4):
        if cyan(x, y):
            at = x if at is None else at
            if best is None or x - at > best[1] - best[0]:
                best = (at, x)
        else:
            at = None
    if best and best[0] == w * 55 // 100:  # it starts further left: the bubble's hint, not the button
        return None
    return best if best and w * 15 // 100 < best[1] - best[0] < w * 45 // 100 else None


rows = 0
for y in range(h // 4, h * 97 // 100, 4):
    r = run(y)
    if not r:
        # (the button's own words cut a row in two: a few rows without a match are still the same button)
        gap = gap + 1 if rows else 0
        if gap > 8:
            rows = 0
        continue
    if not rows:
        top, side = y, r
    rows, gap = rows + 1, 0
    if y - top > 40 and rows >= 6:
        print((side[0] + side[1]) // 2, top + 34)
        break
