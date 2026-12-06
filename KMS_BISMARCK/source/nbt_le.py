"""Minimal little-endian NBT reader/writer for Bedrock .mcstructure files (no dependencies)."""
import struct

END, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARRAY, STRING, LIST, COMPOUND, INT_ARRAY, LONG_ARRAY = range(13)


class Tag:
    """Explicitly typed value: Tag(BYTE, 1), Tag(LIST, [...], INT)."""
    __slots__ = ("type", "value", "elem")

    def __init__(self, type_, value, elem=None):
        self.type, self.value, self.elem = type_, value, elem


def _infer(v):
    if isinstance(v, Tag):
        return v.type
    if isinstance(v, bool):
        return BYTE
    if isinstance(v, int):
        return INT
    if isinstance(v, float):
        return FLOAT
    if isinstance(v, str):
        return STRING
    if isinstance(v, dict):
        return COMPOUND
    raise TypeError(f"cannot infer NBT type for {v!r}")


def _w_str(out, s):
    b = s.encode("utf-8")
    out += struct.pack("<H", len(b)) + b


def _w_payload(out, t, v):
    if isinstance(v, Tag):
        t, elem, v = v.type, v.elem, v.value
    else:
        elem = None
    if t == BYTE:
        out += struct.pack("<b", int(v))
    elif t == SHORT:
        out += struct.pack("<h", v)
    elif t == INT:
        out += struct.pack("<i", v)
    elif t == LONG:
        out += struct.pack("<q", v)
    elif t == FLOAT:
        out += struct.pack("<f", v)
    elif t == DOUBLE:
        out += struct.pack("<d", v)
    elif t == STRING:
        _w_str(out, v)
    elif t == LIST:
        et = elem if elem is not None else (_infer(v[0]) if v else END)
        out += struct.pack("<bi", et, len(v))
        if et == INT and all(type(x) is int for x in v):
            out += struct.pack(f"<{len(v)}i", *v)  # fast path for block_indices
        else:
            for x in v:
                _w_payload(out, et, x)
    elif t == COMPOUND:
        for k, x in v.items():
            xt = _infer(x)
            out += struct.pack("<b", xt)
            _w_str(out, k)
            _w_payload(out, xt, x)
        out += b"\x00"
    elif t == INT_ARRAY:
        out += struct.pack(f"<i{len(v)}i", len(v), *v)
    else:
        raise ValueError(t)


def dumps(root: dict) -> bytes:
    out = bytearray(b"\x0a\x00\x00")  # unnamed root compound
    _w_payload(out, COMPOUND, root)
    return bytes(out)


def loads(data: bytes):
    pos = 0

    def rd(fmt):
        nonlocal pos
        r = struct.unpack_from(fmt, data, pos)
        pos += struct.calcsize(fmt)
        return r

    def rs():
        (n,) = rd("<H")
        return rd(f"<{n}s")[0].decode("utf-8")

    def payload(t):
        if t == BYTE: return rd("<b")[0]
        if t == SHORT: return rd("<h")[0]
        if t == INT: return rd("<i")[0]
        if t == LONG: return rd("<q")[0]
        if t == FLOAT: return rd("<f")[0]
        if t == DOUBLE: return rd("<d")[0]
        if t == STRING: return rs()
        if t == BYTE_ARRAY:
            (n,) = rd("<i"); return list(rd(f"<{n}b"))
        if t == INT_ARRAY:
            (n,) = rd("<i"); return list(rd(f"<{n}i"))
        if t == LONG_ARRAY:
            (n,) = rd("<i"); return list(rd(f"<{n}q"))
        if t == LIST:
            et, n = rd("<bi")
            if et == INT:
                return list(rd(f"<{n}i"))
            return [payload(et) for _ in range(n)]
        if t == COMPOUND:
            d = {}
            while True:
                (ct,) = rd("<b")
                if ct == END:
                    return d
                k = rs()  # must read the name before the payload
                d[k] = payload(ct)
        raise ValueError(f"bad tag {t} at {pos}")

    (t,) = rd("<b")
    assert t == COMPOUND, "root must be compound"
    rs()
    root = payload(COMPOUND)
    assert pos == len(data), f"trailing bytes: {len(data) - pos}"
    return root
