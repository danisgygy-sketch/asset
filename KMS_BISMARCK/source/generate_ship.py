"""KMS Bismarck (24 May 1941) - procedural 1:1 block model for Minecraft Bedrock (1 block = 1 m).

Run:  python3 generate_ship.py [block schema or minecraft-data blockStates.json]  (normally via build.py)
Reads source/data/bismarck_reference.json (measured lines and positions, see documentation/RESEARCH_BISMARCK.md).
Writes:
  behavior_pack/structures/bismarck/kms_bismarck_<n>.mcstructure   (segments of <= 64 blocks along X)
  behavior_pack/scripts/ship_data.js                                 (offsets used by the script)
  documentation/BLUEPRINT_MAPS.txt

Local frame (same as the structure files):
  +X = toward the bow (east when placed). X = metres from the stern tip; German frame F is at X = F + 2.5.
  +Z = starboard (south). The centreline lies between Z=17 and Z=18 (36 blocks = 36 m beam).
  Y = 0 keel. Water fills Y <= 8 (draught 9 m). Upper deck plate Y=14 amidships (15 m depth), rising to Y=18 at the stem.
"""
import json
import math
import os
import sys

import nbt_le
import redstone as rs
from nbt_le import Tag, BYTE, INT, STRING, LIST, COMPOUND
from redstone import B, N, S, W, E, DVEC, OPP, CARD, WIRE, TRAY

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
REF = json.load(open(os.path.join(ROOT, "source", "data", "bismarck_reference.json")))
LX, LY, LZ = 251, 60, 36
WATER_TOP = 8
SEG = 64                     # export segment length along X
BLOCK_VERSION = 18168865
FX = REF["frame_to_x_offset_m"]


def rnd(v):
    return int(math.floor(v + 0.5))


def fx(frame):
    return frame + FX


# ----------------------------------------------------------------------------- blocks
FACE_INT = {N: 2, S: 3, W: 4, E: 5}
STAIR_DIR = {E: 0, W: 1, S: 2, N: 3}

AIR = B("air")
HULL = B("light_gray_concrete")      # Hellgrau 50 (hull sides, superstructure)
SUP = HULL
DARK = B("gray_concrete")            # Dunkelgrau 51 (turret roofs, platforms, armour)
BOOT = B("black_concrete")           # boot-topping
RED = B("brown_terracotta")          # dark red-brown anti-fouling
TEAK = B("birch_planks")             # teak deck planking
STEEL = B("smooth_stone")            # steel deck areas fore and aft
INT_WALL = B("white_concrete")       # painted bulkheads
TBULK = B("gray_concrete")           # torpedo bulkhead / armour
FLOOR = B("polished_andesite")
LAMP = B("redstone_lamp")
GLASS = B("glass_pane")
PORTHOLE = B("black_stained_glass")
BARS = B("iron_bars")
IRON = B("iron_block")
BRONZE = B("waxed_copper")
BRONZE_CUT = B("waxed_cut_copper")
LANTERN = B("lantern", hanging=1)
BARREL_BLOCK = B("polished_deepslate_wall")
WHITE = B("white_concrete")


def slab(name="light_gray_concrete_slab", top=False):
    return B(name, **{"minecraft:vertical_half": "top" if top else "bottom"})


def stairs(name, back, upside=False):
    return B(name, weirdo_direction=STAIR_DIR[back], upside_down_bit=int(upside), **{"minecraft:corner": "none"})


def ladder(support):
    return B("ladder", facing_direction=FACE_INT[OPP[support]])


def button(support):
    return B("stone_button", facing_direction=FACE_INT[OPP[support]], button_pressed_bit=0)


def lever_wall(support):
    return B("lever", lever_direction=CARD[OPP[support]], open_bit=0)


def lever_floor(axis="east_west"):
    return B("lever", lever_direction="up_" + axis, open_bit=0)


def door(facing, upper, hinge=0, kind="iron_door"):
    return B(kind, door_hinge_bit=hinge, open_bit=0, upper_block_bit=int(upper),
             **{"minecraft:cardinal_direction": CARD[facing]})


def trapdoor(kind="spruce_trapdoor", open_=0, top=1, direction=0):
    return B(kind, direction=direction, open_bit=open_, upside_down_bit=top)


def wall_block(name="andesite_wall"):
    return B(name)      # connection states are filled in by connect_pass()


# ----------------------------------------------------------------------------- grid
class Grid:
    def __init__(self):
        self.g = {}

    def set(self, x, y, z, b):
        if 0 <= x < LX and 0 <= y < LY and 0 <= z < LZ:
            self.g[(x, y, z)] = b

    def get(self, x, y, z):
        return self.g.get((x, y, z))

    def box(self, x0, x1, y0, y1, z0, z1, b):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.set(x, y, z, b)


G = Grid()
SIGNS = []        # {x,y,z,facing,text}
NOTEBLOCKS = []   # {x,y,z,under, button?}
CONTROLS = {}     # named offsets for the script
CIRCUITS = []     # redstone circuit test cases: {name, inputs:[pos], expect_on:[pos], expect_off:[pos]}


def kz(z):
    """Lane index from the centreline: Z17/Z18 -> 0, Z16/Z19 -> 1 ... Z0/Z35 -> 17."""
    return int(math.floor(abs(z + 0.5 - 18)))


def zk(k, side):
    """Z of lane k on a side (-1 port, +1 starboard)."""
    return 17 - k if side < 0 else 18 + k


def zo(o):
    """Z of the cell containing offset o metres from the centreline (o < 0 = port)."""
    return int(math.floor(18 + o))


def mz(z):
    return LZ - 1 - z


def sign(x, y, z, support, text):
    SIGNS.append({"x": x, "y": y, "z": z, "facing": FACE_INT[OPP[support]], "text": text})
    G.set(x, y, z, AIR)


# ----------------------------------------------------------------------------- hull lines (measured)
HB = REF["half_beam_m"]
_SHEER = REF["hull_side_top_above_keel_m"]


def _deck_table():
    out = []
    for x in range(LX):
        win = sorted(_SHEER[max(0, x - 4):x + 5])
        out.append(rnd(win[len(win) // 2]) - 1)
    # the measured sheer rounds to 13 in two short stretches amidships, which left the battery deck 1 block high there;
    # the real upper deck runs level at 15 m depth through the citadel
    return [max(d, 14) if 40 <= x <= 200 else d for x, d in enumerate(out)]


DECK = _deck_table()


def deck_y(x):
    return DECK[max(0, min(LX - 1, x))]


_BOTTOM = [(0, 9), (6, 8), (11, 6), (13, 4), (19, 1), (30, 0), (251, 0)]


def bottom_y(x):
    for (x0, y0), (x1, y1) in zip(_BOTTOM, _BOTTOM[1:]):
        if x0 <= x <= x1:
            return rnd(y0 + (y1 - y0) * (x - x0) / (x1 - x0))
    return 0


def hb(x):
    return (HB[x] + HB[min(x + 1, LX - 1)]) / 2


def _hw(x, y):
    d = hb(x)
    phi = min(1.0, (d / 18.0) ** 2.2)
    yc = y + 0.5
    if yc < 9.0:
        w = d * (phi + (1 - phi) * (yc / 9.0) ** 0.6)
    else:
        w = d
    if phi > 0.85 and yc < 2.5:          # bilge radius amidships
        w -= 2.5 - math.sqrt(max(0.0, 2.5 ** 2 - (2.5 - yc) ** 2))
    return w


HW = [[_hw(x, y) for y in range(LY)] for x in range(LX)]


def in_hull(x, y, z):
    if not (0 <= x < LX and 0 <= z < LZ and 0 <= y < LY):
        return False
    if y < bottom_y(x) or y > DECK[x]:
        return False
    return abs(z + 0.5 - 18) <= HW[x][y]


def hull_k(x, y):
    """Largest lane index inside the plating at (x, y) (-1 if none)."""
    if y < bottom_y(x) or y > DECK[x]:
        return -1
    return int(math.floor(HW[x][y] - 0.5))


# ----------------------------------------------------------------------------- sections (frames -> X)
SEC_X = [fx(f) for f in REF["section_bulkheads_estimate_frames"]]
BULK = [rnd(v) for v in SEC_X[1:-1]]               # 21 internal transverse bulkheads
ROMAN = ["I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII", "XIII", "XIV", "XV", "XVI",
         "XVII", "XVIII", "XIX", "XX", "XXI", "XXII"]
CIT0, CIT1 = rnd(fx(32.0)), rnd(fx(202.7))


def section_of(x):
    for i, b in enumerate(BULK):
        if x < b:
            return i + 1
    return 22


def sec_range(n):
    """Interior X range (exclusive of bulkheads) of section n (1..22)."""
    lo = BULK[n - 2] + 1 if n > 1 else 1
    hi = BULK[n - 1] - 1 if n < 22 else LX - 2
    return lo, hi


TURRETS = {name: fx(v["frame"]) for name, v in REF["main_turrets"].items() if not name.startswith("_")}
BARBETTE_R = 5.2


def in_barbette(x, z, margin=0.0):
    return any(math.hypot(x + 0.5 - xc, z + 0.5 - 18) <= BARBETTE_R + margin for xc in TURRETS.values())


# ----------------------------------------------------------------------------- hull
def build_hull():
    for x in range(LX):
        dy = DECK[x]
        for y in range(bottom_y(x), dy + 1):
            for z in range(LZ):
                if not in_hull(x, y, z):
                    continue
                if y == dy:
                    side = not in_hull(x, y, z + 1) or not in_hull(x, y, z - 1) or x == 0 or \
                        not in_hull(x + 1, min(y, DECK[min(x + 1, LX - 1)]), z)
                    if side:
                        G.set(x, y, z, HULL)
                    elif x < 20 or 216 <= x <= 233:
                        G.set(x, y, z, STEEL)
                    else:
                        G.set(x, y, z, TEAK)
                    continue
                edge = any(not in_hull(x + a, y + b, z + c) for a, b, c in
                           ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, -1, 0)))
                if edge:
                    G.set(x, y, z, RED if y <= WATER_TOP - 1 else BOOT if y <= WATER_TOP + 1 else HULL)
                else:
                    G.set(x, y, z, AIR)
    # false white bow wave painted on both sides (May 1941)
    for x in range(203, 222):
        for y in (10, 11, 12):
            top = 12 - (abs(x - 212) > 6) - (abs(x - 212) > 8)
            if y > top:
                continue
            for z in range(LZ):
                if G.get(x, y, z) == HULL and (not in_hull(x, y, z - 1) or not in_hull(x, y, z + 1)):
                    G.set(x, y, z, WHITE)
    # internal decks: inner bottom Y1, upper platform Y5, armour deck Y8, battery deck Y11 (+Y14 in the high bow)
    for x in range(1, LX - 1):
        floors = [1, 5, 8, 11] + ([14] if DECK[x] >= 17 else [])
        for fy in floors:
            if fy <= bottom_y(x) or fy >= DECK[x]:
                continue
            for z in range(LZ):
                if G.get(x, fy, z) == AIR:
                    G.set(x, fy, z, FLOOR if fy != 8 else B("gray_concrete"))
    # portholes (scuttles) along the battery deck and zwischendeck outside the armour belt region
    for x in range(4, 246, 3):
        for y in (10, 13):
            if 60 < x < 190 and y == 10:
                continue
            for z in range(LZ):
                if G.get(x, y, z) == HULL and (G.get(x, y, z + 1) == AIR or G.get(x, y, z - 1) == AIR):
                    G.set(x, y, z, PORTHOLE)
    # stern appendages: three propellers, two rudders, shafts and skeg
    props = [(20, 3, 0.0), (27, 3, -6.0), (27, 3, 6.0)]     # (x, y hub, offset)
    for xp, yh, o in props:
        for zc in ((zo(o - 0.5), zo(o + 0.5)) if o == 0.0 else (zo(o),)):
            G.set(xp, yh, zc, BRONZE)
        zc = 17.5 + o + (0 if o else 0)
        for ang in (90, 210, 330):
            for r in (1, 2):
                a = math.radians(ang)
                yy = rnd(yh + r * math.sin(a))
                z_ = int(math.floor(18 + o + r * math.cos(a))) if o else int(math.floor(18 + r * math.cos(a) - 0.01))
                G.set(xp, yy, z_, BRONZE_CUT)
        # shaft + bossing forward to the hull
        for x in range(xp + 1, xp + 12):
            for zc in ((zo(o - 0.5), zo(o + 0.5)) if o == 0.0 else (zo(o),)):
                if not in_hull(x, yh, zc):
                    G.set(x, yh, zc, IRON)
    for o in (-2.5, 2.5):
        z = zo(o)
        for x in range(13, 18):
            for y in range(1, 7):
                if not in_hull(x, y, z):
                    G.set(x, y, z, RED)
    # bilge keels
    for x in range(70, 175):
        for z in (zk(15, -1), zk(15, 1)):
            if not in_hull(x, 1, z) and in_hull(x, 2, z):
                G.set(x, 1, z, RED)


# ----------------------------------------------------------------------------- below the armour deck
TB = {}      # x -> lane index of the torpedo bulkhead
KG = {}      # x -> True if a Kabelgang (cable alley) runs inboard of it
INNER = {}   # x -> largest lane index of the inner rooms


def citadel_layout():
    for x in range(CIT0, CIT1 + 1):
        hw5 = HW[x][5]
        void = max(2.0, min(5.0, 2 + 3 * (hw5 - 11) / 7))
        tb = int(math.floor(hw5 - void))
        TB[x] = tb
        KG[x] = hw5 >= 14.0
        INNER[x] = tb - 4 if KG[x] else tb - 1
        for y in range(2, 8):
            for z in range(LZ):
                k = kz(z)
                if G.get(x, y, z) != AIR and G.get(x, y, z) != FLOOR:
                    continue
                if k == tb:
                    G.set(x, y, z, TBULK)
                elif k > tb:
                    G.set(x, y, z, AIR if G.get(x, y, z) == AIR or y != 5 else AIR)   # side void (hidden)
                elif KG[x] and k == tb - 3:
                    G.set(x, y, z, INT_WALL)
                elif KG[x] and tb - 3 < k < tb and y < 5:
                    G.set(x, y, z, AIR)                                              # under the cable alley
        # Kabelgang floor and its cable trays (outboard row at Y6) are added by the systems


def machinery_and_rooms():
    """Inner spaces between the armour deck (Y8) and the inner bottom (Y1) inside the citadel."""
    def clear_tall(x, kmax):
        for y in range(2, 8):
            for z in range(LZ):
                if kz(z) <= kmax and G.get(x, y, z) in (FLOOR,):
                    G.set(x, y, z, AIR)

    def lwall(x, k, y0=2, y1=7):
        for side in (-1, 1):
            for y in range(y0, y1 + 1):
                G.set(x, y, zk(k, side), INT_WALL)

    for n in range(4, 21):
        lo, hi = sec_range(n)
        for x in range(lo, hi + 1):
            inner = INNER.get(x, -1)
            if inner < 2:
                continue
            third = max(1, inner // 3)
            if n in (8, 10, 11, 12, 13, 14):          # machinery: two-deck-high rooms
                if n == 14:
                    # side rooms: turbo-generators; centre: aux boiler below, Kommandozentrale above (Y6-7)
                    for y in range(2, 5):
                        for z in range(LZ):
                            if third + 1 < kz(z) <= inner and G.get(x, y, z) == AIR:
                                pass
                    clear_tall_sides = [z for z in range(LZ) if third + 1 < kz(z) <= inner]
                    for y in range(2, 8):
                        for z in clear_tall_sides:
                            if G.get(x, y, z) == FLOOR:
                                G.set(x, y, z, AIR)
                    lwall(x, third + 1)
                else:
                    clear_tall(x, inner)
                    if n in (8, 10, 11, 13):
                        lwall(x, third + 1)
            elif n in (5, 7, 17, 19):                 # magazines (shell room below, propellant above)
                pass
        # transverse bulkheads below the armour deck
    for b in BULK:
        if not (CIT0 <= b <= CIT1):
            continue
        for y in range(2, 8):
            for z in range(LZ):
                if kz(z) <= INNER.get(b, -1) + (3 if KG.get(b) else 0) and G.get(b, y, z) in (AIR, FLOOR):
                    if y == 5 and KG.get(b) and INNER[b] < kz(z) <= INNER[b] + 3:
                        G.set(b, y, z, FLOOR)
                    else:
                        G.set(b, y, z, INT_WALL)
        # cable alley doors through each transverse bulkhead (Y6-7) on both sides
        if KG.get(b):
            for side in (-1, 1):
                z = zk(TB[b] - 1, side)
                facing = E
                G.set(b, 6, z, door(facing, False))
                G.set(b, 7, z, door(facing, True))
    # machinery contents
    furnish_machinery()


def furnish_machinery():
    def rng(n):
        return sec_range(n)

    # boilers: 2 per room, 3 rooms abreast in XI and XIII
    for n in (11, 13):
        lo, hi = rng(n)
        for x0 in (lo + 1, lo + 6):
            for xc in range(x0, x0 + 3):
                inner = INNER[xc]
                third = max(1, inner // 3)
                for zc_k, side in ((0, 0), ((third + 2 + inner) // 2, -1), ((third + 2 + inner) // 2, 1)):
                    zs = [17, 18] if side == 0 else [zk(zc_k, side)]
                    if side == 0:
                        zs = [16, 17, 18, 19][:4]
                    else:
                        zs = [zk(zc_k - 1, side), zk(zc_k, side), zk(zc_k + 1, side)]
                    for z in zs:
                        for y in range(2, 6):
                            G.set(xc, y, z, B("gray_concrete") if y < 5 else HULL)
                        G.set(xc, 6, z, B("iron_block"))
                    if xc == x0 + 1:
                        G.set(xc, 2, zs[0], B("blackstone"))
                        G.set(xc, 3, zs[0], B("red_stained_glass"))
    # turbines: centre set in VIII, wing sets in X
    for n, sides in ((8, (0,)), (10, (-1, 1))):
        lo, hi = rng(n)
        for side in sides:
            for x in range(lo + 1, hi):
                inner = INNER[x]
                third = max(1, inner // 3)
                zs = [17, 18] if side == 0 else [zk((third + 2 + inner) // 2, side)]
                for z in zs:
                    G.set(x, 2, z, IRON)
                    G.set(x, 3, z, IRON if x < hi - 2 else BRONZE)
                    if lo + 2 < x < hi - 3:
                        G.set(x, 4, z, slab("light_gray_concrete_slab"))
                for z in ([16, 19] if side == 0 else []):
                    G.set(x, 2, z, B("iron_block") if (x - lo) % 3 == 0 else AIR)
    # diesel generators (E-Werk 1 starboard, 2 port) in VIII outer rooms; turbo-generators in XIV outer rooms
    for n in (8, 14):
        lo, hi = rng(n)
        for x in range(lo + 1, hi, 3):
            inner = INNER[x]
            third = max(1, inner // 3)
            for side in (-1, 1):
                kc = (third + 2 + inner) // 2
                for z in (zk(kc, side), zk(kc + 1, side)):
                    G.set(x, 2, z, B("iron_block"))
                    G.set(x, 3, z, B("iron_block") if n == 8 else BRONZE)
                    G.set(x + 1, 2, z, B("gray_concrete"))
    # propeller shafts from the turbines aft to the stern tubes (shaft alleys on the inner bottom)
    for xs, o in ((rng(8)[0], 0.0), (rng(10)[0], -6.0), (rng(10)[0], 6.0)):
        for x in range(30, xs):
            for z in ((17, 18) if o == 0.0 else (zo(o),)):
                if G.get(x, 2, z) in (AIR, FLOOR):
                    G.set(x, 2, z, IRON)


def magazines():
    """38 cm magazines: shell rooms (Y2-4) and propellant rooms (Y6-7) around each barbette."""
    for name, xc in TURRETS.items():
        for x in range(rnd(xc) - 8, rnd(xc) + 9):
            if x in BULK:
                continue
            inner = INNER.get(x, 4)
            for z in range(LZ):
                k = kz(z)
                if k > inner or in_barbette(x, z, 0.6):
                    continue
                if (x + z) % 2 == 0 and k >= inner - 1:
                    G.set(x, 2, z, B("polished_andesite_slab", **{"minecraft:vertical_half": "bottom"}))
                    G.set(x, 3, z, B("yellow_terracotta") if (x // 2) % 2 else B("light_blue_terracotta"))  # HE / AP shells
                if k >= inner - 1 and x % 2 == 0:
                    G.set(x, 6, z, B("waxed_cut_copper"))             # brass cartridge racks
    # turret barbettes (ring from the inner bottom to the turret floor) are built in main_turret()


# ----------------------------------------------------------------------------- crew decks
CORR_K = (6, 7)          # side corridors: lanes 6 (inner) and 7 (outer, carries the lighting line)


def side_corridors(x, y):
    return hull_k(x, y) >= 10


def crew_decks():
    """Zwischendeck (Y9-10) and battery deck (Y12-13): side corridors, messes outboard, services inboard."""
    for x in range(2, LX - 2):
        for fy in (8, 11):
            y0, y1 = fy + 1, fy + 2
            if y1 >= DECK[x] or fy <= bottom_y(x):
                continue
            top = DECK[x] - 1 if fy == 11 else 10
            hk = hull_k(x, y0)
            if hk < 2:
                continue
            if side_corridors(x, y0):
                for side in (-1, 1):
                    for y in range(y0, top + 1):
                        for k in (5, 8):
                            if G.get(x, y, zk(k, side)) == AIR:
                                G.set(x, y, zk(k, side), INT_WALL)
            else:
                for side in (-1, 1):
                    for y in range(y0, top + 1):
                        if hk >= 3 and G.get(x, y, zk(1, side)) == AIR:
                            G.set(x, y, zk(1, side), INT_WALL)
    # transverse bulkheads above the armour deck with watertight doors in the corridors
    for b in BULK:
        for fy in (8, 11):
            y0 = fy + 1
            top = DECK[b] - 1 if fy == 11 else 10
            if y0 > top or fy <= bottom_y(b) or hull_k(b, y0) < 2:
                continue
            for y in range(y0, top + 1):
                for z in range(LZ):
                    if G.get(b, y, z) in (AIR, INT_WALL) and in_hull(b, y, z):
                        G.set(b, y, z, INT_WALL)
            if side_corridors(b, y0):
                for side in (-1, 1):
                    iron_doorway(b, y0, zk(6, side), "x")
            else:
                iron_doorway(b, y0, 17, "x")
                G.set(b, y0, 18, AIR)
                G.set(b, y0 + 1, 18, AIR)
    # doorways from the corridors into messes (outboard) and service rooms (inboard), one pair per section
    for n in range(1, 23):
        lo, hi = sec_range(n)
        xm = (lo + hi) // 2
        for fy in (8, 11):
            y0 = fy + 1
            if y0 + 1 >= DECK[xm] or fy <= bottom_y(xm) or not side_corridors(xm, y0):
                continue                     # (a doorway 2 high would cut the deck plate where the sheer dips)
            for side in (-1, 1):
                for k in (5, 8):
                    z = zk(k, side)
                    if in_barbette(xm, z):
                        continue
                    G.set(xm, y0, z, AIR)
                    G.set(xm, y0 + 1, z, AIR)
    furnish_crew()


def furnish_crew():
    for x in range(3, LX - 3):
        if x in BULK:
            continue
        for fy in (8, 11):
            y0 = fy + 1
            top = DECK[x] - 1 if fy == 11 else 10
            if y0 >= DECK[x] or fy <= bottom_y(x):
                continue
            hk = hull_k(x, y0)
            if hk < 10:
                continue
            for side in (-1, 1):
                # messes outboard of the corridor: bunks against the hull, mess tables and benches
                zb = zk(hk, side)
                if G.get(x, y0, zb) == AIR and x % 2 == 0:
                    G.set(x, y0, zb, B("white_wool"))
                    G.set(x, y0 + 1, zb, slab("spruce_slab", top=True))
                kt = (9 + hk) // 2
                if hk >= 12 and x % 5 in (1, 2, 3):
                    zt = zk(kt, side)
                    if G.get(x, y0, zt) == AIR:
                        G.set(x, y0, zt, B("spruce_planks"))
                        for kk in (kt - 1, kt + 1):
                            zz = zk(kk, side)
                            if G.get(x, y0, zz) == AIR:
                                G.set(x, y0, zz, stairs("spruce_stairs", S if zz > zt else N))
                # lighting: lanterns hang over the mess tables, out of the walkways (corridors get wall lights later)
                if hk >= 12 and x % 5 == 2 and G.get(x, top, zk(kt, side)) == AIR:
                    G.set(x, top, zk(kt, side), LANTERN)
                # lockers between the bunks
                if G.get(x, y0, zb) == AIR and x % 4 == 1:
                    G.set(x, y0, zb, BARREL)


# ----------------------------------------------------------------------------- access
def iron_doorway(x, y, z, axis):
    """2-high iron door with a button on each side. axis = direction you walk through ('x' or 'z')."""
    facing = E if axis == "x" else S
    G.set(x, y, z, door(facing, False))
    G.set(x, y + 1, z, door(facing, True))
    if axis == "x":                       # pressure plates either side: the door opens automatically
        plates = [(x + d, y, z) for d in (-1, 1) if G.get(x + d, y, z) in (None, AIR)]
        for q in plates:
            G.set(*q, B("stone_pressure_plate", redstone_signal=0))
        PLATE_DOORS.append(((x, y, z), plates))
    if axis == "x":
        zb = z + 1 if kz(z + 1) != kz(z) or z + 1 < LZ else z - 1
        G.set(x, y + 1, zb, INT_WALL if G.get(x, y + 1, zb) in (None, AIR) else G.get(x, y + 1, zb))
        G.set(x - 1, y + 1, zb, button(E))
        G.set(x + 1, y + 1, zb, button(W))
    else:
        G.set(x + 1, y + 1, z, INT_WALL if G.get(x + 1, y + 1, z) in (None, AIR) else G.get(x + 1, y + 1, z))
        G.set(x + 1, y + 1, z - 1, button(S))
        G.set(x + 1, y + 1, z + 1, button(N))


def ladder_run(x, z, y0, y1, support):
    """Ladder from y0..y1 at (x,z) with the wall on the `support` side (forced solid)."""
    dx, dz = DVEC[support]
    for y in range(y0, y1 + 1):
        b = G.get(x + dx, y, z + dz)
        if b in (None, AIR) or rs.name_of(b) in ("ladder",):
            G.set(x + dx, y, z + dz, SUP if y > DECK[min(max(x, 0), LX - 1)] else INT_WALL)
        G.set(x, y, z, ladder(support))


def companionways():
    """Hatches with ladders from the Zwischendeck down to the platform deck inside the citadel (internal only: the
    upper deck has no open wells - the way in from the weather deck is by the stair cores, see interior())."""
    for n in range(4, 21):
        lo, hi = sec_range(n)
        x = lo + 1
        side = -1
        z = zk(4, side)
        if not (CIT0 <= x <= CIT1 and INNER.get(x, 0) >= 5) or in_barbette(x, z, 1.0) or not side_corridors(x, 9):
            continue
        ladder_run(x, z, 6, 9, S)                 # wall on the inboard side (lane 3)
        G.set(x, 9, zk(5, side), AIR)             # straight in from the corridor
        G.set(x, 10, zk(5, side), AIR)
        RESERVED.update({(x, 9, z), (x, 10, z), (x, 9, zk(3, side)), (x, 10, zk(3, side))})
        HATCHES.append((x, z))


# ----------------------------------------------------------------------------- armament (decorative models)
GUNS = []            # main battery data for the script
BARBETTE_TOP = {}


def barbette(xc, y_top, r=BARBETTE_R):
    for x in range(int(xc - r) - 1, int(xc + r) + 2):
        for z in range(LZ):
            d = math.hypot(x + 0.5 - xc, z + 0.5 - 18)
            if d > r:
                continue
            ring = d > r - 1.0
            for y in range(2, y_top + 1):
                above = y > DECK[x]
                if ring:
                    G.set(x, y, z, DARK if above else TBULK)
                elif above:
                    G.set(x, y, z, AIR)
                elif y not in (5, 8, 11, 14, DECK[x]) and G.get(x, y, z) not in (FLOOR,):
                    G.set(x, y, z, AIR)


TURRET_R = 22                 # sampling radius of a rotated turret (barrel tip at u = 21)
ARCS = {+1: [225, 270, 315, 0, 45, 90, 135], -1: [45, 90, 135, 180, 225, 270, 315]}   # 45-degree training steps


def turret_shape(rangefinder):
    """Gun house + guns in turret coordinates: u toward the muzzles, v to the right, dy above the turret floor.
    Returns {(u, v): {dy: block name or 'air'}}. The centre column's floor (0, 0, 0) is the hatch (ladder) and is left out.
    The same shape is rotated by the script (main.js turretCells) - keep the two in step."""
    sh = {}
    for u in range(-7, 6):
        for v in range(-5, 6):
            wall = abs(v) == 5 or u in (-7, 5)
            sh[(u, v)] = {0: "light_gray_concrete", 1: "light_gray_concrete" if wall else "air",
                          2: "light_gray_concrete" if wall else "air", 3: "light_gray_concrete" if wall else "air",
                          4: "gray_concrete"}
    del sh[(0, 0)][0]
    for u in (1, 2, 3):
        for v in (-2, 2):
            sh[(u, v)][3] = "iron_block"                                   # breeches
    if rangefinder:
        for u in (-5, -4, -3):
            for v in (-6, 6):
                sh[(u, v)] = {3: "gray_concrete"}                          # rangefinder ends
    for u in range(6, 22):
        for v in (-2, 2):
            sh[(u, v)] = {3: "gray_concrete" if u <= 7 else "polished_deepslate_wall"}   # 19.6 m guns
    return sh


def _snap(v):
    return round(v * 1e6) / 1e6


def turret_cells(shape, heading):
    """Cells (a, b, dy, name) of the shape trained to `heading` (degrees clockwise from the bow, +X toward +Z),
    by inverse sampling around the centre cell; a = x offset, b = z offset."""
    c, s_ = math.cos(math.radians(heading)), math.sin(math.radians(heading))
    out = []
    for a in range(-TURRET_R, TURRET_R + 1):
        for b in range(-TURRET_R, TURRET_R + 1):
            u, v = _snap(a * c + b * s_), _snap(-a * s_ + b * c)
            col = shape.get((int(math.floor(u + 0.5)), int(math.floor(v + 0.5))))
            if col:
                out.extend((a, b, dy, n) for dy, n in sorted(col.items()))
    return out


def _shape_of(gun):
    sh = {}
    for u, v, dy, i in gun["shape"]:
        sh.setdefault((u, v), {})[dy] = gun["shapeBlocks"][i]
    return sh


def main_turret(name, xc, base_y, fwd, rangefinder=True):
    """38 cm SK C/34 twin turret (Drh LC/34). It trains in 45-degree steps (script); here it is drawn at its rest
    heading. Rotation centre = centre of cell (xr, 17)."""
    xr = rnd(xc)
    heading = 0 if fwd > 0 else 180
    barbette(xc, base_y - 1)
    for y in range(2, base_y):                                  # ammunition hoist trunk beside the access ladder
        G.set(xr, y, 18, IRON)
    shape = turret_shape(rangefinder)
    for a, b, dy, n in turret_cells(shape, heading):
        G.set(xr + a, base_y + dy, 17 + b, AIR if n == "air" else B(n))
    names = sorted({n for col in shape.values() for n in col.values()})
    GUNS.append({"name": name, "x": xr, "z": 17, "base": base_y, "y": base_y + 3, "dir": fwd, "heading": heading,
                 "allowed": ARCS[fwd], "arc": [215, 145] if fwd > 0 else [35, 325],
                 "muzzles": [[xr + 21 * fwd, base_y + 3, 17 + v * fwd] for v in (-2, 2)],
                 "shapeBlocks": names,
                 "shape": [[u, v, dy, names.index(n)] for (u, v), col in sorted(shape.items()) for dy, n in sorted(col.items())]})
    BARBETTE_TOP[name] = base_y - 1


def sec_turret(xc, o, fwd, base_y):
    """15 cm SK C/28 twin turret (Drh L C/34), decorative."""
    s = fwd
    x0 = rnd(xc)
    zc = zo(o)
    for x in range(x0 - 3, x0 + 4):
        for z in range(zc - 2, zc + 3):
            for y in range(base_y, base_y + 3):
                G.set(x, y, z, HULL if y < base_y + 2 else DARK)
    for z in (zc - 1, zc + 1):
        for i in range(4, 11):
            G.set(x0 + i * s, base_y + 1, z, BARREL_BLOCK)
    if abs(xc - fx(REF["drawing_positions_x_m"]["secondary_turrets_15cm"][1]["x"] - FX)) < 1:
        pass


def aa_mount(x, z, y):
    """10.5 cm SK C/33 twin AA mount: shielded cradle with both barrels elevated about 45 degrees."""
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if dx * dx + dz * dz <= 5:
                G.set(x + dx, y, z + dz, slab("gray_concrete_slab", top=True))
    G.set(x, y + 1, z, DARK)
    G.set(x + 1, y + 1, z, DARK)
    for dz in (-1, 1):
        G.set(x, y + 1, z + dz, B("iron_trapdoor", direction=0, open_bit=1, upside_down_bit=0))
        for i in range(1, 5):
            G.set(x + 1 + i, y + 1 + i, z + dz, BARREL_BLOCK)


def director(x, z, y, dome=True):
    """SL-8 stabilised AA director; the forward pair has the spherical cupola ('Wackeltopf')."""
    G.set(x, y, z, wall_block())
    for dx in range(-2, 3):
        for dy in range(0, 4):
            for dz in range(-2, 3):
                r = math.sqrt(dx * dx + (dy - 1.5) ** 2 + dz * dz)
                if dome and r <= 2.2:
                    G.set(x + dx, y + 1 + dy, z + dz, HULL if r > 1.2 else AIR)
    if not dome:
        G.box(x, x, y + 1, y + 1, z - 2, z + 2, DARK)
    G.set(x + 2, y + 2, z, B("black_concrete"))


PLATE_DOORS = []    # (iron door lower half, [pressure plates beside it])
RESERVED = set()    # interior cells the room furnishing leaves alone (stairs, landings, hatches)
HATCHES = []        # (x, z) of the internal ladder hatches to the platform deck
DAYLIGHT = []       # inverted daylight sensors, placed by the script (block entity); kept in the grid only for verify()
SEARCHLIGHTS = []
HANGAR_DOORS = []   # (x of the door wall, +1/-1 side of the hangar interior, [(z door, z wall beside it)])


def searchlight(x, y, z, facing=E):
    SEARCHLIGHTS.append((x, y, z, facing))
    G.set(x, y, z, DARK)
    G.set(x, y + 1, z, LAMP)
    dx, dz = DVEC[facing]
    G.set(x + dx, y + 1, z + dz, B("glass"))


# ----------------------------------------------------------------------------- superstructure
HOUSES = []


def house(name, x0, x1, K, floor_y, roof_y, taper_front=0, taper_back=0, windows=True, inner=AIR, wall=SUP,
          roof=SUP, doors=True):
    """Deckhouse from x0..x1 with half-width K lanes (0..K inclusive), floor at floor_y, roof plate at roof_y."""
    def kmax(x):
        k = K
        if taper_front and x > x1 - taper_front:
            k = max(1, K - (x - (x1 - taper_front)) * K // (taper_front + 1))
        if taper_back and x < x0 + taper_back:
            k = max(1, K - ((x0 + taper_back) - x) * K // (taper_back + 1))
        return k

    for x in range(x0, x1 + 1):
        km = kmax(x)
        for z in range(LZ):
            k = kz(z)
            if k > km:
                continue
            edge = k == km or x in (x0, x1) or k > kmax(x - 1) or k > kmax(x + 1)
            for y in range(floor_y + 1, roof_y):
                if edge:
                    G.set(x, y, z, wall)
                else:
                    G.set(x, y, z, inner)
            G.set(x, roof_y, z, roof)
            if G.get(x, floor_y, z) in (None, AIR):
                G.set(x, floor_y, z, FLOOR)
        if windows and (x - x0) % 4 == 2 and x not in (x0, x1):
            for side in (-1, 1):
                z = zk(km, side)
                if roof_y - floor_y >= 3:
                    G.set(x, floor_y + 2, z, GLASS)
    h = {"name": name, "x0": x0, "x1": x1, "K": K, "floor": floor_y, "roof": roof_y, "kmax": kmax}
    HOUSES.append(h)
    if doors and roof_y - floor_y >= 3:
        xm = (x0 + x1) // 2
        for side in (-1, 1):
            z = zk(kmax(xm), side)
            G.set(xm, floor_y + 1, z, door(S if side > 0 else N, False))
            G.set(xm, floor_y + 2, z, door(S if side > 0 else N, True))
    return h


def house_ladders():
    """Ladder from each deckhouse into the one above it (aft end, port of the centreline)."""
    for h in HOUSES:
        below = [b for b in HOUSES if b["roof"] == h["floor"] and b["x0"] < h["x0"] + 2 < b["x1"]]
        x = h["x0"] + 2
        if h["kmax"](x) < 2:
            continue
        if below:
            b = below[0]
            ladder_run(x, 16, b["floor"] + 1, h["floor"] + 1, W)
        elif h["floor"] > DECK[x]:
            pass


def boat(x0, x1, z, y, kind="launch"):
    """Ship's boat on chocks: hull 3 wide, gunwale, wheelhouse for motor boats."""
    for x in range(x0, x1 + 1):
        end = x in (x0, x1)
        for dz in (-1, 0, 1):
            if end and dz:
                continue
            G.set(x, y, z + dz, B("white_concrete") if kind != "cutter" else B("spruce_planks"))
            G.set(x, y + 1, z + dz, slab("spruce_slab") if dz == 0 and not end else B("white_concrete"))
        if x in (x0 + 2, x1 - 2):
            G.set(x, y - 1, z, DARK)               # chock
    if kind == "launch":
        G.box(x0 + 3, x0 + 5, y + 2, y + 2, z, z, B("brown_terracotta"))


def arado(x0, y, z0, nose, folded=True):
    """Arado Ar 196 (span 12.4 m, length 11 m, here 10 blocks to fit the hangars): RLM 72/73 green top,
    light blue underside, twin floats. Wings folded back along the fuselage when stowed."""
    dx, dz = DVEC[nose]
    px, pz = abs(dz), abs(dx)
    top, under = B("green_terracotta"), B("light_blue_concrete")
    for i in range(10):
        x, z = x0 + dx * i, z0 + dz * i
        G.set(x, y + 2, z, B("black_concrete") if i == 9 else top)       # BMW 132 cowling at the nose
        G.set(x, y + 1, z, under if 2 <= i <= 8 else top)
        if i in (4, 5):
            G.set(x, y + 3, z, B("glass"))                                # canopy
        if i == 0:
            G.set(x, y + 3, z, top)
            G.set(x, y + 4, z, top)                                       # fin
            for w in (-2, -1, 1, 2):
                G.set(x + px * w, y + 2, z + pz * w, top)                 # tailplane
        if 5 <= i <= 6:
            for w in range(-(2 if folded else 6), (2 if folded else 6) + 1):
                if w:
                    G.set(x + px * w, y + 2, z + pz * w, top)
        if folded and 1 <= i <= 5:
            for w in (-2, 2):
                G.set(x + px * w, y + 3, z + pz * w, top)
        if 3 <= i <= 9:
            for w in (-2, 2):
                G.set(x + px * w, y, z + pz * w, under)                   # floats
            if i in (4, 7):
                for w in (-2, 2):
                    G.set(x + px * w, y + 1, z + pz * w, wall_block())


def mast_pole(x, z_list, y0, y1, block=None):
    for y in range(y0, y1 + 1):
        for z in z_list:
            G.set(x, y, z, block or B("light_gray_concrete"))


def crane(x, side, y0, x_tip, y_tip):
    """12-t aircraft/boat crane: king post and luffing jib toward (x_tip, y_tip)."""
    z = zk(10, side)
    for y in range(y0, y0 + 5):
        G.set(x, y, z, DARK)
    n = max(abs(x_tip - x), abs(y_tip - (y0 + 4)))
    for i in range(1, n + 1):
        G.set(x + round((x_tip - x) * i / n), y0 + 4 + round((y_tip - y0 - 4) * i / n), z, wall_block())
    for y in range(y_tip - 4, y_tip):
        G.set(x_tip, y, z, B("iron_chain", pillar_axis="y"))


def superstructure():
    # ---- aft group: deckhouse level 1 (Aufbaudeck) from Caesar to the catapult
    house("A1 aft deckhouse", 60, 75, 8, 14, 17)
    house("A1 deckhouse", 76, 117, 10, 14, 17)
    house("A2 aft superstructure", 76, 98, 6, 17, 20)
    house("A3 aft command post base", 83, 91, 4, 20, 23)
    house("A4 aft command post", 84, 90, 3, 23, 26, windows=True)
    # rotating cupola with the 10.5 m rangefinder and FuMO 23 mattress (facing aft)
    for x in range(85, 90):
        for z in range(LZ):
            if math.hypot(x + 0.5 - 87.5, z + 0.5 - 18) <= 2.6:
                G.set(x, 26, z, DARK)
                G.set(x, 27, z, DARK)
    G.box(87, 88, 27, 27, zk(5, -1), zk(5, 1), DARK)
    G.box(84, 84, 27, 28, 16, 19, BARS)
    mast_pole(88, [17], 28, 34, B("andesite_wall"))
    # searchlight / director towers
    for x in range(76, 79):
        for z in range(16, 20):
            G.box(x, x, 17, 23, z, z, SUP)
    searchlight(77, 24, 17, W)
    director(97, zk(4, -1), 20, dome=False)
    director(97, zk(4, 1), 20, dome=False)
    # ---- double hangar under the mainmast (2 Arado), 4 picket boats on its roof
    house("Double hangar", 99, 110, 6, 17, 22, windows=False, doors=False)
    for z in range(15, 21):
        for y in (18, 19, 20):
            G.set(110, y, z, AIR)
    for z, hinge in ((15, 0), (16, 1), (19, 0), (20, 1)):
        G.set(110, 18, z, door(E, False, hinge))
        G.set(110, 19, z, door(E, True, hinge))
    for z in (17, 18):
        G.set(110, 18, z, SUP)
        G.set(110, 19, z, SUP)
    HANGAR_DOORS.append((110, -1, [(15, 14), (16, 17), (19, 18), (20, 21)]))
    arado(100, 17, zk(3, -1), E)
    arado(100, 17, zk(3, 1), E)
    for o in (-6.5, -2.5, 2.5, 6.5):
        boat(98, 109, zo(o), 23, "launch")
    mast_pole(105, [17, 18], 23, 48)
    mast_pole(105, [17], 49, 57, B("andesite_wall"))
    G.box(105, 105, 45, 45, 11, 24, B("andesite_wall"))
    G.box(105, 105, 51, 51, 14, 21, B("andesite_wall"))
    G.set(105, 58, 17, B("sea_lantern"))
    for side in (-1, 1):                     # searchlights behind the mainmast
        searchlight(101, 23, zk(3, side) if False else zk(1, side), W)
    # ---- cross-deck catapult between hangar and funnel
    for x in (113, 114):
        for z in range(2, 34):
            G.set(x, 18, z, slab("smooth_stone_slab"))
            if kz(z) > 10 and z % 3 == 0:
                for y in range(DECK[x] + 1, 18):
                    G.set(x, y, z, B("iron_bars"))
    G.box(113, 114, 18, 18, 16, 19, B("iron_block"))           # trolley
    # ---- funnel group
    house("A2 funnel deckhouse", 116, 134, 7, 17, 20)
    for side in (-1, 1):                                        # single hangars either side of the funnel
        for x in range(115, 127):
            for z in range(LZ):
                k = kz(z)
                if (z < 18) == (side < 0) and 8 <= k <= 13:
                    edge = k in (8, 13) or x in (115, 126)
                    for y in range(18, 21):
                        G.set(x, y, z, SUP if edge else AIR)
                    G.set(x, 21, z, SUP)
                    G.set(x, 17, z, FLOOR if G.get(x, 17, z) in (None, AIR) else G.get(x, 17, z))
        for k, hinge in ((10, 0), (11, 1)):
            G.set(115, 18, zk(k, side), door(W, False, hinge))
            G.set(115, 19, zk(k, side), door(W, True, hinge))
        HANGAR_DOORS.append((115, 1, [(zk(10, side), zk(9, side)), (zk(11, side), zk(12, side))]))
        arado(125, 17, zk(10, side) if side < 0 else zk(11, side), W)
    xf0, xf1 = 119, 129
    xc, zc_ = 124.35, 18.0
    for x in range(xf0 - 1, xf1 + 2):
        for z in range(LZ):
            e = ((x + 0.5 - xc) / 5.35) ** 2 + ((z + 0.5 - zc_) / 4.85) ** 2
            if e <= 1.0:
                inner = ((x + 0.5 - xc) / 4.3) ** 2 + ((z + 0.5 - zc_) / 3.8) ** 2 <= 1.0
                for y in range(20, 34):
                    G.set(x, y, z, (B("black_concrete") if y >= 31 else AIR) if inner else (DARK if y >= 32 else SUP))
                G.set(x, 34, z, AIR if inner else slab("gray_concrete_slab"))
            elif e <= 2.2:
                G.set(x, 28, z, slab("gray_concrete_slab", top=True))     # searchlight platform
    for xs_ in (117, 131):
        for side in (-1, 1):
            searchlight(xs_, 29, zk(6, side), E if xs_ > 124 else W)
    ladder_run(118, 17, 21, 28, E)
    for side in (-1, 1):
        crane(120, side, 22, 134, 31)
    house("A3 boat deck", 127, 139, 11, 20, 23, windows=False, doors=False)
    for side in (-1, 1):
        boat(128, 139, zk(10, side), 24, "launch")
        boat(129, 137, zk(6, side), 24, "cutter")
    # ---- forward group: deckhouses, conning tower, bridge, tower mast, foretop
    house("F1 forward deckhouse", 117, 166, 10, 14, 17, taper_front=6)
    for side in (-1, 1):                                        # sponsons for the forward 15 cm turrets
        for x in range(149, 158):
            for k in range(11, 15):
                if k <= hull_k(x, DECK[x]):
                    G.set(x, 17, zk(k, side), SUP)
                    for y in range(DECK[x] + 1, 17):
                        if k == 14:
                            G.set(x, y, zk(k, side), SUP)
    house("F2 forward superstructure", 133, 162, 8, 17, 20, taper_front=4)
    house("F3", 134, 158, 6, 20, 23, taper_front=3)
    house("F4 admiral deck", 134, 156, 5, 23, 26, taper_front=3)
    house("F5 tower", 134, 146, 4, 26, 29)
    house("F6 navigating bridge", 134, 150, 4, 29, 32, taper_front=2)
    house("F7 tower", 135, 144, 3, 32, 35)
    house("F8 tower", 136, 141, 2, 35, 37, windows=False)
    for x in range(133, 147):                                    # foretop platform
        for z in range(LZ):
            if kz(z) <= 5 and G.get(x, 37, z) in (None, AIR):
                G.set(x, 37, z, slab("gray_concrete_slab", top=True))
    house("Vormars (foretop command post)", 137, 142, 3, 37, 40, windows=True, doors=False)
    for x in range(138, 142):
        for z in range(LZ):
            if math.hypot(x + 0.5 - 140, z + 0.5 - 18) <= 2.6:
                G.box(x, x, 41, 42, z, z, DARK)
    G.box(139, 140, 41, 41, zk(5, -1), zk(5, 1), DARK)        # 10.5 m rangefinder arms
    G.box(142, 142, 41, 42, 16, 19, BARS)                       # FuMO 23 mattress
    mast_pole(136, [17], 41, 52, B("andesite_wall"))
    G.box(136, 136, 46, 46, 12, 23, B("andesite_wall"))
    G.set(136, 53, 17, B("sea_lantern"))
    # bridge front windows and wings
    for z in range(LZ):
        if kz(z) <= 3:
            G.set(150, 31, z, GLASS)
            G.set(150, 30, z, GLASS if kz(z) <= 2 else SUP)
    for side in (-1, 1):
        for x in range(144, 150):
            for k in range(5, 10):
                G.set(x, 29, zk(k, side), slab("gray_concrete_slab", top=True))
            G.set(x, 30, zk(9, side), BARS)
        G.set(144, 30, zk(5, side), AIR)
    # conning tower with the forward command post (7 m rangefinder) on top
    for x in range(147, 156):
        for z in range(LZ):
            d = math.hypot(x + 0.5 - 151.5, z + 0.5 - 18)
            if d <= 3.6:
                for y in range(18, 29):
                    G.set(x, y, z, TBULK if d > 2.6 else (AIR if 23 <= y <= 25 else G.get(x, y, z) or TBULK))
                G.set(x, 28, z, TBULK)
    for x in range(148, 155):
        for z in range(LZ):
            if kz(z) <= 1:
                G.set(x, 24, z, B("black_concrete") if x == 154 or kz(z) == 1 else G.get(x, 24, z))
    G.box(149, 153, 29, 30, 15, 20, DARK)
    G.box(150, 151, 30, 30, zk(3, -1), zk(3, 1), DARK)
    G.box(153, 153, 29, 30, 16, 19, BARS)                       # FuMO 23 on the forward command post
    # SL-8 directors with domes either side of the tower, searchlight on the tower
    for side in (-1, 1):
        G.box(140, 144, 26, 26, zk(5, side), zk(8, side), slab("gray_concrete_slab", top=True))
        director(142, zk(7, side), 26, dome=True)
    for x in range(144, 150):
        G.set(x, 35, 17, slab("gray_concrete_slab", top=True))
        G.set(x, 35, 18, slab("gray_concrete_slab", top=True))
    searchlight(149, 35, 17, E)
    house_ladders()


def deck_armament():
    for name, xc in TURRETS.items():
        if name == "Anton":
            main_turret(name, xc, 17, +1, rangefinder=False)     # rangefinder removed winter 1940/41
        elif name == "Bruno":
            main_turret(name, xc, 19, +1)
        elif name == "Caesar":
            main_turret(name, xc, 19, -1)
        else:
            main_turret(name, xc, 15, -1)
    for p in REF["drawing_positions_x_m"]["secondary_turrets_15cm"]:
        x, o = p["x"], p["offset"]
        base = 18 if x > 150 else DECK[rnd(x)] + 1
        fwd = 1 if x > 150 else -1
        for side in (-1, 1):
            sec_turret(x, side * o, fwd, base)
    for p in REF["drawing_positions_x_m"]["aa_10_5cm_twin_mounts"]:
        x, o = rnd(p["x"]), p["offset"]
        for side in (-1, 1):
            aa_mount(x, zo(side * o), 17)


def deck_fittings():
    # breakwater ahead of Anton
    for z in range(LZ):
        k = kz(z)
        if k > hull_k(210, DECK[210]) - 1:
            continue
        x = 211 - max(0, k - 3) * 6 // 7
        G.set(x, DECK[x] + 1, z, HULL)
        G.set(x, DECK[x] + 2, z, slab())
    # capstans, cables and hawse pipes (stem anchor removed before Rheinuebung)
    for side in (-1, 1):
        zc = zk(3, side)
        G.set(214, DECK[214] + 1, zc, DARK)
        G.set(214, DECK[214] + 2, zc, slab("gray_concrete_slab"))
        zh = zk(hull_k(236, DECK[236]) - 1, side)
        for x in range(215, 236):
            z = round(zc + (zh - zc) * (x - 215) / 21)
            G.set(x, DECK[x] + 1, z, B("iron_chain", pillar_axis="x"))
        zs = zk(hull_k(236, DECK[236] - 2), side)
        for y in (DECK[236] - 4, DECK[236] - 3, DECK[236] - 2):
            G.set(235, y, zs, B("deepslate_tiles"))
            G.set(236, y, zs, B("deepslate_tiles"))
    # stern anchor (port)
    zs = zk(hull_k(12, 13), -1)
    for y in (11, 12, 13):
        G.set(11, y, zs, B("deepslate_tiles"))
    # bollards along the deck edges
    for x in list(range(8, 60, 12)) + list(range(170, 236, 12)):
        for side in (-1, 1):
            k = hull_k(x, DECK[x]) - 1
            if k > 1:
                G.set(x, DECK[x] + 1, zk(k, side), DARK)


def railings():
    for x in range(1, LX - 1):
        dy = DECK[x]
        for z in range(LZ):
            if G.get(x, dy, z) != HULL or G.get(x, dy + 1, z) not in (None, AIR):
                continue
            if not in_hull(x, dy, z + 1) or not in_hull(x, dy, z - 1) or not in_hull(x + 1, dy, z):
                if 3 <= x <= 246:
                    G.set(x, dy + 1, z, BARS)
    # roof edges of deckhouses
    for h in HOUSES:
        if h["name"] == "A1 aft deckhouse":
            continue                      # Caesar stands on it and Dora's guns train over it
        y = h["roof"]
        for x in range(h["x0"], h["x1"] + 1):
            km = h["kmax"](x)
            for z in range(LZ):
                k = kz(z)
                if k > km:
                    continue
                edge = k == km or x in (h["x0"], h["x1"])
                covered = any(u["floor"] == y and u["x0"] <= x <= u["x1"] and k <= u["kmax"](x) for u in HOUSES)
                if edge and not covered and G.get(x, y + 1, z) in (None, AIR):
                    G.set(x, y + 1, z, BARS)


# ----------------------------------------------------------------------------- interior: entrances, rooms, wayfinding
# Built after the redstone systems so nothing here can cut a circuit: every cell next to a redstone component is left alone
# (PROT) and verify() runs again at the end of build(). Plan of each crew deck (Y9 Zwischendeck, Y12 battery deck):
#   hull | messes (lanes 9+) | k8 wall | corridor (lanes 6-7) | k5 wall | inboard room (lanes 0-4, both sides) | ...
# The corridors are the streets: carpet (red = battery deck, blue = Zwischendeck), wall lights, a sign in every section with
# the section number, which way is bow/stern and where the nearest stairs are. Rooms open off them at mid-section.
CORE_PLAN = [(4, "hood", -1), (8, "A1 deckhouse", -1), (12, "F1 forward deckhouse", -1)]   # section, way in, d
CORES = []
ROOMS = {  # section -> (battery deck Y12, Zwischendeck Y9); sections 4, 8 and 12 hold the stair halls
    3: ("wardroom", "cabins"), 5: ("cabins", "armoury"), 6: ("petty", "stores"), 7: ("crew", "crew"),
    9: ("galley", "provisions"), 10: ("bakery", "crew"), 11: ("canteen", "laundry"), 13: ("office", "crew"),
    14: ("wireless", "crew"), 15: ("sickbay", "crew"), 16: ("workshop", "stores"), 17: ("crew", "crew"),
    18: ("petty", "crew"), 19: ("crew", "stores"), 20: ("laundry", "bosun"),
}
ROOM_LABEL = {
    "wardroom": "RUANG PERWIRA\n(Offiziersmesse)", "cabins": "KABIN PERWIRA\n(Kammern)",
    "armoury": "GUDANG SENJATA\n(Waffenkammer)", "petty": "RUANG BINTARA\n(Unteroffiziere)",
    "stores": "GUDANG\n(Vorratsraum)", "crew": "RUANG AWAK\n(Mannschaft)", "galley": "DAPUR\n(Kombuse)",
    "provisions": "GUDANG MAKANAN\n(Proviant)", "bakery": "TOKO ROTI\n(Backerei)", "canteen": "KANTIN\n(Kantine)",
    "laundry": "BINATU\n(Wascherei)", "office": "KANTOR KAPAL\n(Schiffsburo)", "wireless": "KANTOR RADIO\n(Funkraum)",
    "sickbay": "RUMAH SAKIT\n(Lazarett)", "workshop": "BENGKEL\n(Werkstatt)", "bosun": "GUDANG BOSUN\n(tali & cat)",
}
DECK_NAME = {8: "ZWISCHENDECK", 11: "DEK BATERAI"}
CARPET = {8: B("blue_carpet"), 11: B("red_carpet")}
WALL_LIGHT = B("sea_lantern")
FENCE = B("spruce_fence")
TABLE = trapdoor("spruce_trapdoor", 0, 1, 0)        # closed top-half trapdoor = table top
DESK = trapdoor("dark_oak_trapdoor", 0, 1, 0)
COUNTER = B("polished_diorite")
BARREL = B("barrel", facing_direction=1, open_bit=0)
WATER_CAULDRON = B("cauldron", cauldron_liquid="water", fill_level=6)
POT = B("flower_pot", update_bit=0)
SHELF = B("bookshelf")
# block entities: stored as air in the structure and set by the script after placement, like lanterns and doors
SCRIPTED = ("barrel", "chest", "furnace", "smoker", "cauldron", "lectern", "brewing_stand", "flower_pot", "jukebox")
PROT = set()
FRAGILE_USED = set()     # block names placed only by the script (for the schema refresh in build.py)


def _protect():
    keys = ("redstone", "repeater", "comparator", "lever", "button", "noteblock", "piston", "observer", "pressure_plate",
            "lamp", "daylight", "iron_door", "bell", "ladder", "torch")
    hot = [p for p, b in G.g.items() if any(k in b[0] for k in keys)]
    hot += [tuple(p) for c in CIRCUITS for p in c["inputs"] + c["outputs"]]
    hot += [(t["x"], t["y"], t["z"]) for t in SIGNS] + [(t["x"], t["y"], t["z"]) for t in NOTEBLOCKS] + list(DAYLIGHT)
    PROT.clear()
    for x, y, z in hot:
        for d in ((0, 0, 0), (1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            PROT.add((x + d[0], y + d[1], z + d[2]))


def _air(p):
    b = G.get(*p)
    return b == AIR or (b is None and p[1] > deck_y(p[0]))       # nothing stored above the deck = open air


def _free(p):
    return p not in PROT and p not in RESERVED and _air(p)


def _sign(x, y, z, support, text):
    """Wall sign if the cell is free and the block it hangs on is solid. Returns True if placed."""
    dx, dz = DVEC[support]
    if not _free((x, y, z)) or not rs.opaque(G.get(x + dx, y, z + dz)):
        return False
    sign(x, y, z, support, text)
    RESERVED.add((x, y, z))
    return True


# --- stair cores -----------------------------------------------------------------------------------------------------
def _core_ops(xa, d, side, n):
    """Two flights ascending toward +d on lanes 3-4 of one side: Zwischendeck (Y9) -> battery deck (Y12) -> upper deck.
    Returns [(pos, block)] or None if any cell is taken."""
    zs = (zk(3, side), zk(4, side))
    step = stairs("spruce_stairs", E if d > 0 else W)
    ops = []
    for z in zs:
        for i in range(n):                                    # upper flight, top step flush with the deck
            x = xa + d * i
            ops += [((x, 12 + i, z), step), ((x, 13 + i, z), AIR), ((x, 14 + i, z), AIR)]
        for j in range(3):                                    # lower flight, top step flush with the battery deck
            x, y = xa - d * (2 + j), 11 - j
            ops += [((x, y, z), step), ((x, y + 1, z), AIR), ((x, y + 2, z), AIR)]
        ops += [((xa - d, 12, z), AIR), ((xa - d, 13, z), AIR), ((xa - 5 * d, 9, z), AIR), ((xa - 5 * d, 10, z), AIR)]
        ops += [((xa - 5 * d, 12, z), FENCE)]                 # guard the end of the battery-deck opening
    zw, zc = zk(5, side), zk(6, side)
    for x, y in ((xa - d, 12), (xa - 5 * d, 9)):             # doorways from the landings into the side corridor
        ops += [((x, y, zw), AIR), ((x, y + 1, zw), AIR)]
    for x in (xa - 3 * d, xa - 4 * d):
        ops.append(((x, 12, zk(2, side)), FENCE))
    top = DECK[xa]
    holes = [xa + d * i for i in range(n) if 13 + i <= top <= 14 + i]
    for x in holes:
        ops.append(((x, top + 1, zk(2, side)), FENCE))
    for z in zs:
        ops.append(((holes[0] - d, top + 1, z), FENCE))
    ops.append(((holes[0] - d, top + 2, zs[0]), B("lantern", hanging=0)))   # lamp on the rail post
    # validate: deck / floor plates may be cut, everything else must be empty; floors under landings must stand
    for (x, y, z), b in ops:
        if (x, y, z) in PROT or in_barbette(x, z, 0.4):
            return None
        cur = G.get(x, y, z)
        plate = y in (8, 11) or y == DECK[x]
        wall = z == zw and y < DECK[x]
        if plate:
            if cur is None or rs.name_of(cur) in ("ladder",) or "door" in rs.name_of(cur):
                return None
        elif wall:
            if cur not in (INT_WALL, AIR):
                return None
        elif not _air((x, y, z)):
            return None
    for x, y in ((xa - d, 11), (xa - 5 * d, 8), (xa + n * d, top)):
        for z in zs:
            if G.get(x, y, z) in (None, AIR):
                return None
    for x, y in ((xa - d, 12), (xa - 5 * d, 9)):
        if G.get(x, y, zc) != AIR or G.get(x, y + 1, zc) != AIR:
            return None
    for z in zs:
        if not all(_air((xa + n * d, y, z)) for y in (top + 1, top + 2)):
            return None
    return ops


def _hood_ops(xa, d, n):
    """Companion hood over a deck core: lanes 0-4 inside, walls on lane 5, door(s) in the end wall."""
    top = DECK[xa]
    xs = sorted((xa - 2 * d, xa + (n + 1) * d))
    ops = []
    for x in range(xs[0], xs[1] + 1):
        if DECK[x] != top:
            return None
        for z in range(zk(5, -1), zk(5, 1) + 1):
            k = kz(z)
            edge = k == 5 or x in xs
            for y in range(top + 1, top + 3):
                if edge:
                    ops.append(((x, y, z), SUP))
            ops.append(((x, top + 3, z), SUP))        # low hood: Dora's barrels pass over the quarterdeck at Y18
    for (x, y, z), _ in ops:
        if (x, y, z) in PROT or not _air((x, y, z)):
            return None
    for x in range(xs[0] + 1, xs[1]):                     # inside must be empty too
        for z in range(zk(4, -1), zk(4, 1) + 1):
            for y in range(top + 1, top + 3):
                if (x, y, z) in PROT or not _air((x, y, z)):
                    return None
    xd = xa + (n + 1) * d
    fd = E if d > 0 else W
    for z, hinge in ((17, 0), (18, 1)):
        ops += [((xd, top + 1, z), door(fd, False, hinge, "spruce_door")), ((xd, top + 2, z), door(fd, True, hinge, "spruce_door"))]
    xmid = (xs[0] + xs[1]) // 2
    for side in (-1, 1):
        ops.append(((xmid, top + 2, zk(5, side)), GLASS))
    return ops


def stair_cores():
    for sec, way, d in CORE_PLAN:
        TRIED = set()
        lo, hi = sec_range(sec)
        best = None
        for xa in sorted(range(lo, hi + 1), key=lambda x: abs(x - (lo + hi) / 2)) * 2:
            n = DECK[xa] - 11
            sides = {s: _core_ops(xa, d, s, n) for s in (-1, 1)}
            sides = {s: o for s, o in sides.items() if o is not None}
            if len(sides) < (1 if xa in TRIED else 2):     # first pass wants both sides, second pass takes one
                TRIED.add(xa)
                continue
            extra = []
            if way == "hood":
                extra = _hood_ops(xa, d, n)
                if extra is None:
                    continue
            else:
                h = next(h for h in HOUSES if h["name"] == way)
                if not (h["x0"] < min(xa - d, xa + n * d) and max(xa - d, xa + n * d) < h["x1"] and h["floor"] == DECK[xa]):
                    continue
            best = (xa, n, sum(sides.values(), []) + extra, sorted(sides))
            break
        if best is None:
            raise SystemExit(f"no room for the stair core in section {ROMAN[sec - 1]}")
        xa, n, ops, used = best
        if way == "hood":                                    # walls first, then the cuts and the stairs
            ops = [o for o in ops if o[1] == SUP] + [o for o in ops if o[1] != SUP]
        for p, b in ops:
            G.set(*p, b)
            RESERVED.add(p)
        for side in used:                                    # landings stay clear of furniture
            for x in range(min(xa - 5 * d, xa + n * d), max(xa - 5 * d, xa + n * d) + 1):
                for y in (9, 10, 12, 13):
                    RESERVED.update({(x, y, zk(3, side)), (x, y, zk(4, side))})
        CORES.append({"sec": sec, "xa": xa, "d": d, "n": n, "way": way, "sides": used})
        top = DECK[xa]
        go = "TANGGA TURUN\nDek Baterai Y12\nZwischendeck Y9\nlalu ke koridor"
        for side in used:
            _sign(xa + n * d, top + 2, zk(4, side), N if side < 0 else S, go)
            _sign(xa - d * 2, 13, zk(6, side), S if side < 0 else N, "TANGGA\nnaik: geladak\nturun:\nZwischendeck")
            _sign(xa - d * 6, 10, zk(6, side), S if side < 0 else N, "TANGGA\nnaik ke\nDek Baterai\n& geladak") or \
                _sign(xa - d * 4, 10, zk(6, side), S if side < 0 else N, "TANGGA\nnaik ke\nDek Baterai\n& geladak")
        if way == "hood":
            xd = xa + (n + 2) * d
            for side in (-1, 1):
                _sign(xd, top + 2, zk(2, side), W if d > 0 else E, "PINTU MASUK\nke dek awak\n(tangga turun)")
        else:
            h = next(h for h in HOUSES if h["name"] == way)
            xm = (h["x0"] + h["x1"]) // 2
            for side in (-1, 1):
                z = zk(h["kmax"](xm), side) + side
                txt = f"PINTU MASUK\ntangga turun ke\ndek awak: dalam\nSEKSI {ROMAN[sec - 1]}"
                _sign(xm + 1, h["floor"] + 2, z, S if side < 0 else N, txt) or \
                    _sign(xm - 1, h["floor"] + 2, z, S if side < 0 else N, txt)


# --- rooms -------------------------------------------------------------------------------------------------------------
def _room_cell(kind, u, k, side, top_dy):
    """Furniture of one cell of an inboard room: {dy: block} (dy 0 = on the floor). u = x from the aft bulkhead,
    k = lane (4 against the corridor wall .. 0 on the centreline). Lanes 2-3 stay a walkway in most rooms."""
    inward = S if side < 0 else N                    # toward the centreline
    outward = OPP[inward]
    face = {"minecraft:cardinal_direction": CARD[inward]}
    cd = lambda name, **st: B(name, **face, **st)
    bunk = {0: B("white_wool"), 1: slab("spruce_slab", top=True)}
    lamp = {top_dy: LANTERN}
    p3, p4 = u % 3, u % 4
    if kind in ("crew", "petty"):
        if k == 4:
            return {0: BARREL} if p4 == 3 and kind == "crew" else {0: cd("chest")} if p4 == 3 else bunk
        if p4 in (1, 2):
            if k == 1:
                return {0: TABLE, **(lamp if p4 == 1 else {})}
            if k == 2:
                return {0: stairs("spruce_stairs", outward)}
            if k == 0:
                return {0: stairs("spruce_stairs", inward)}
        return {}
    if kind == "cabins":
        if k == 0:
            return {}
        if p3 == 0:
            return {0: B("spruce_planks"), 1: B("spruce_planks")}          # partition between cabins
        if p3 == 1:
            if k == 4:
                return bunk
            if k == 1:
                return {0: door(inward, False, 0, "spruce_door"), 1: door(inward, True, 0, "spruce_door")}
            return {}
        if k == 4:
            return {0: cd("chest"), 1: SHELF}
        if k == 3:
            return {0: DESK, top_dy: LANTERN, **({1: POT} if top_dy > 1 else {})}
        if k == 2:
            return {0: stairs("spruce_stairs", inward)}
        return {0: B("spruce_planks"), 1: B("spruce_planks")}
    if kind == "wardroom":
        if k == 0:
            return {0: TABLE, **(lamp if p3 == 1 else {})}
        if k == 1:
            return {0: stairs("spruce_stairs", outward)}
        if k in (2, 3):
            return {0: B("red_carpet")}
        return {0: SHELF, 1: SHELF} if p3 != 1 else {0: B("spruce_planks"), 1: POT}
    if kind == "galley":
        if k == 4:
            return {0: [cd("smoker"), cd("furnace"), WATER_CAULDRON][p3]}
        if k == 1:
            return {0: [B("crafting_table"), WATER_CAULDRON, BARREL][p3]}
        if k == 0:
            return {0: COUNTER, **(lamp if p4 == 1 else {})}
        return {}
    if kind == "bakery":
        if k == 4:
            return {0: cd("furnace")} if u % 2 == 0 else {0: B("hay_block", pillar_axis="y", deprecated=0),
                                                          1: B("hay_block", pillar_axis="y", deprecated=0)}
        if k == 1:
            return {0: [B("crafting_table"), BARREL, COUNTER][p3]}
        if k == 0:
            return {0: COUNTER, **(lamp if p4 == 1 else {})}
        return {}
    if kind == "canteen":
        if k == 4:
            return {0: BARREL, 1: BARREL} if u % 2 else {0: cd("chest"), 1: SHELF}
        if k == 2 and p4 != 0:
            return {0: COUNTER, **(lamp if p4 == 2 else {})}
        return {}
    if kind == "laundry":
        if k == 4:
            return {0: WATER_CAULDRON} if u % 2 == 0 else {0: BARREL}
        if k == 1 and p3 != 2:
            return {0: B("white_wool"), **(lamp if p3 == 0 else {})}
        return {}
    if kind in ("office", "wireless"):
        if k == 4:
            if kind == "wireless":
                return {0: B("jukebox"), 1: SHELF} if u % 2 == 0 else {0: cd("lectern", powered_bit=0)}
            return {0: SHELF, 1: SHELF} if p3 != 1 else {0: cd("lectern", powered_bit=0)}
        if k == 3 and kind == "wireless" and u % 2 == 0:
            return {0: stairs("spruce_stairs", inward)}
        if k == 1:
            return {0: B("cartography_table")} if p3 == 2 else {0: DESK, **(lamp if p3 == 0 else {1: POT})}
        if k == 2 and p3 != 2:
            return {0: stairs("spruce_stairs", outward)}
        return {}
    if kind == "sickbay":
        if k == 4:
            return {0: B("white_wool"), 1: B("white_carpet")} if p3 != 2 else {0: cd("chest")}
        if k == 1:
            return {0: [B("brewing_stand", brewing_stand_slot_a_bit=0, brewing_stand_slot_b_bit=0,
                                         brewing_stand_slot_c_bit=0), WATER_CAULDRON, cd("chest")][p3],
                    **(lamp if p3 == 2 else {})}
        if k == 0:
            return {0: B("white_carpet")}
        return {}
    if kind == "workshop":
        if k == 4:
            return {0: [B("crafting_table"), B("smithing_table"), cd("anvil"),
                        B("grindstone", attachment="standing", direction=0), cd("stonecutter_block"), cd("chest")][u % 6]}
        if k == 1:
            return {0: [B("smithing_table"), IRON, B("crafting_table")][p3], **(lamp if p3 == 1 else {})}
        return {}
    # stores, provisions, armoury, bosun: racks along both walls of a central walkway
    if k in (4, 3) or (k in (1, 0) and p4 != 0):
        if kind == "provisions":
            return {0: BARREL, 1: BARREL} if (u + k) % 3 else {0: B("hay_block", pillar_axis="y", deprecated=0)}
        if kind == "armoury":
            return {0: cd("chest"), 1: B("iron_bars")} if k >= 3 else {0: IRON}
        if kind == "bosun":
            return {0: BARREL} if (u + k) % 2 else {0: WATER_CAULDRON}
        return {0: BARREL, 1: BARREL} if (u + k) % 2 else {0: cd("chest")}
    if k == 2 and p4 == 1:
        return {top_dy: LANTERN}
    return {}


def rooms():
    for sec, kinds in ROOMS.items():
        lo, hi = sec_range(sec)
        xm = (lo + hi) // 2
        for fy, kind in ((11, kinds[0]), (8, kinds[1])):
            y0 = fy + 1
            if y0 + 1 >= DECK[xm] or fy <= bottom_y(xm) or not side_corridors(xm, y0):
                continue
            for x in range(lo, hi + 1):
                top_dy = (DECK[x] - 1 if fy == 11 else 10) - y0
                if x == xm or x in BULK or top_dy < 1:
                    continue                                 # cross passage between the two doors; no headroom where the deck dips
                for side in (-1, 1):
                    for k in range(5):
                        z = zk(k, side)
                        if in_barbette(x, z, 0.6):
                            continue
                        cell = _room_cell(kind, x - lo, k, side, top_dy)
                        if not cell or not all(_free((x, y0 + dy, z)) for dy in cell):
                            continue
                        if any(rs.name_of(b) == "lantern" for b in cell.values()) and \
                                not rs.opaque(G.get(x, y0 + top_dy + 1, z)):
                            cell = {dy: b for dy, b in cell.items() if rs.name_of(b) != "lantern"}
                        for dy, b in cell.items():
                            G.set(x, y0 + dy, z, b)
            for side in (-1, 1):
                for kw, label in ((5, ROOM_LABEL[kind]), (8, "MESS AWAK\n(Wohndeck)")):
                    z = zk(kw, side)
                    if G.get(xm, y0, z) == AIR and G.get(xm, y0 + 1, z) == AIR and \
                            all(q not in PROT for q in ((xm, y0, z), (xm, y0 + 1, z))):
                        fd = S if side > 0 else N
                        if kw == 8:
                            fd = OPP[fd]
                        G.set(xm, y0, z, door(fd, False, 0, "spruce_door"))
                        G.set(xm, y0 + 1, z, door(fd, True, 0, "spruce_door"))
                    zc = zk(6 if kw == 5 else 7, side)
                    sup = (S if side < 0 else N) if kw == 5 else (N if side < 0 else S)
                    _sign(xm + 1, y0 + 1, zc, sup, label) or _sign(xm - 1, y0 + 1, zc, sup, label)


def wayfinding():
    """Corridor carpet, wall lights and a section sign per corridor."""
    cores = [c["sec"] for c in CORES]
    for x in range(2, LX - 2):
        for fy in (8, 11):
            y0 = fy + 1
            if y0 + 1 >= DECK[x] or fy <= bottom_y(x) or not side_corridors(x, y0):
                continue
            for side in (-1, 1):
                for k in (6, 7):
                    z = zk(k, side)
                    # carpet is inert, so it may lie beside wiring (not on a component cell, which is never air)
                    if _air((x, y0, z)) and (x, y0, z) not in RESERVED and rs.opaque(G.get(x, fy, z)) \
                            and not any(k in G.get(x, fy, z)[0] for k in ("lamp", "piston", "observer", "noteblock")):
                        G.set(x, y0, z, CARPET[fy])
                zw = zk(8, side)
                if x % 6 == (3 if side < 0 else 0) and G.get(x, y0 + 1, zw) == INT_WALL and (x, y0 + 1, zw) not in PROT \
                        and G.get(x, y0 + 1, zk(7, side)) == AIR:
                    G.set(x, y0 + 1, zw, WALL_LIGHT)
    for n in range(2, 22):
        lo, hi = sec_range(n)
        xm = (lo + hi) // 2
        for fy in (8, 11):
            y0 = fy + 1
            if y0 + 1 >= DECK[xm] or fy <= bottom_y(xm) or not side_corridors(xm, y0):
                continue
            c = min(cores, key=lambda s: abs(s - n))
            for side in (-1, 1):
                bow = ">" if side < 0 else "<"           # the reader faces the outboard wall
                stern = "<" if side < 0 else ">"
                arrows = "<BURITAN HALUAN>" if side < 0 else "<HALUAN BURITAN>"
                where = "TANGGA: DI SINI" if c == n else f"TANGGA {bow if c > n else stern} {ROMAN[c - 1]}"
                txt = f"SEKSI {ROMAN[n - 1]}\n{DECK_NAME[fy]}\n{arrows}\n{where}"
                sup = N if side < 0 else S
                for x in (xm - 2, xm - 3, xm + 3, xm - 1):
                    if _sign(x, y0 + 1, zk(7, side), sup, txt):
                        break


def interior():
    _protect()
    stair_cores()
    rooms()
    wayfinding()
    connect_pass()
    # no open wells in the weather deck: every gap in the deck plate inside the hull lies under a house, hood or turret
    for x in range(LX):
        y = DECK[x]
        for z in range(LZ):
            b = G.get(x, y, z)
            if in_hull(x, y, z) and (b == AIR or rs.name_of(b) in ("ladder", "spruce_stairs")):
                assert any(G.get(x, yy, z) not in (None, AIR) for yy in range(y + 1, y + 8)), f"open deck at {(x, y, z)}"


# ----------------------------------------------------------------------------- redstone systems
def build_systems():
    import ship_systems
    ship_systems.build(sys.modules[__name__])
    connect_pass()
    n = ship_systems.verify(sys.modules[__name__])
    print(f"redstone: {n} circuits verified with the simulator")
    for p in DAYLIGHT:
        G.set(*p, AIR)


def connect_pass():
    """Fill connection states for panes, bars, fences, walls and redstone dust."""
    PANE = ("glass_pane", "iron_bars", "_fence")

    def name(b):
        return b[0][10:] if b else ""

    def solid(b):
        return rs.opaque(b)

    out = {}
    for (x, y, z), b in G.g.items():
        n = name(b)
        if not (n.endswith(PANE) or n.endswith("_wall") or n == "redstone_wire"):
            continue
        nb = {d: G.get(x + DVEC[d][0], y, z + DVEC[d][1]) for d in (N, S, W, E)}
        key = {N: "north", S: "south", W: "west", E: "east"}
        if n.endswith(PANE):
            st = {"minecraft:connection_" + key[d]: int(solid(v) or name(v).endswith(PANE)) for d, v in nb.items()}
            out[(x, y, z)] = B(n, **st)
        elif n.endswith("_wall"):
            st = {"wall_connection_type_" + key[d]: ("short" if (solid(v) or name(v).endswith("_wall")) else "none")
                  for d, v in nb.items()}
            straight = (st["wall_connection_type_north"] == st["wall_connection_type_south"] != "none" and
                        st["wall_connection_type_east"] == st["wall_connection_type_west"] == "none") or \
                       (st["wall_connection_type_east"] == st["wall_connection_type_west"] != "none" and
                        st["wall_connection_type_north"] == st["wall_connection_type_south"] == "none")
            above = G.get(x, y + 1, z)
            st["wall_post_bit"] = 0 if (straight and name(above) != n) else 1
            out[(x, y, z)] = B(n, **st)
        else:
            sim = rs.Sim(G.g)
            st = {}
            for d in (N, S, W, E):
                r = (x + DVEC[d][0], y, z + DVEC[d][1])
                if d in sim.dust_conn_dirs((x, y, z)):
                    up = (r[0], y + 1, r[2])
                    st["redstone_" + key[d]] = "up" if (sim.is_dust(up) and not rs.opaque(G.get(x, y + 1, z))) \
                        else "side"
                else:
                    st["redstone_" + key[d]] = "none"
            st["redstone_signal"] = 0
            out[(x, y, z)] = B(n, **st)
    G.g.update(out)


# ----------------------------------------------------------------------------- export
def load_schema(path):
    raw = json.load(open(path))
    if isinstance(raw, dict) and "blocks" in raw:
        return raw["blocks"]
    schema = {}
    for e in raw:
        d = schema.setdefault(e["name"], {})
        for k, v in e["states"].items():
            s = d.setdefault(k, {"type": v["type"], "values": []})
            if v["value"] not in s["values"]:
                s["values"].append(v["value"])
    return schema


def validate_palette(palette, schema):
    bad = []
    for name, st in palette:
        short = name[10:]
        if short == "air":
            continue
        if short not in schema:
            bad.append(f"unknown block {name}")
            continue
        want = schema[short]
        got = dict(st)
        if set(got) != set(want):
            bad.append(f"{name}: states {sorted(got)} != {sorted(want)}")
            continue
        for k, v in got.items():
            if v not in want[k]["values"]:
                bad.append(f"{name}: {k}={v!r} not in {want[k]['values']}")
    if bad:
        raise SystemExit("Palette validation failed:\n  " + "\n  ".join(bad))
    return {n: {k: v["type"] for k, v in d.items()} for n, d in schema.items()}


def segments():
    out = []
    x = 0
    while x < LX:
        out.append((x, min(LX, x + SEG)))
        x += SEG
    return out


def export_structures(folder, db_path):
    """Write one .mcstructure per X segment. Returns the full palette and per-segment stats."""
    palette = sorted({b for b in G.g.values()}, key=lambda b: (b[0], b[1]))
    if AIR in palette:
        palette.remove(AIR)
    palette.insert(0, AIR)
    types = validate_palette(palette, load_schema(db_path))
    tmap = {"byte": BYTE, "int": INT, "string": STRING}

    def state_tag(name, k, v):
        t = types.get(name, {}).get(k)
        if t is None:
            t = "string" if isinstance(v, str) else "int"
        return Tag(tmap[t], v)

    os.makedirs(folder, exist_ok=True)
    for f in os.listdir(folder):
        if f.endswith(".mcstructure"):
            os.remove(os.path.join(folder, f))
    stats = []
    for i, (x0, x1) in enumerate(segments()):
        sx = x1 - x0
        used = sorted({G.g[k] for k in G.g if x0 <= k[0] < x1}, key=lambda b: (b[0], b[1]))
        if AIR in used:
            used.remove(AIR)
        used.insert(0, AIR)
        index = {b: j for j, b in enumerate(used)}
        layer0 = []
        for x in range(x0, x1):
            for y in range(LY):
                for z in range(LZ):
                    b = G.get(x, y, z)
                    layer0.append(-1 if b is None else index[b])
        root = {
            "format_version": 1,
            "size": Tag(LIST, [sx, LY, LZ], INT),
            "structure": {
                "block_indices": Tag(LIST, [Tag(LIST, layer0, INT), Tag(LIST, [-1] * len(layer0), INT)], LIST),
                "entities": Tag(LIST, [], COMPOUND),
                "palette": {"default": {
                    "block_palette": Tag(LIST, [
                        {"name": n, "states": {k: state_tag(n, k, v) for k, v in st}, "version": BLOCK_VERSION}
                        for n, st in used], COMPOUND),
                    "block_position_data": {},
                }},
            },
            "structure_world_origin": Tag(LIST, [0, 0, 0], INT),
        }
        data = nbt_le.dumps(root)
        path = os.path.join(folder, f"kms_bismarck_{i}.mcstructure")
        with open(path, "wb") as f:
            f.write(data)
        back = nbt_le.loads(data)
        assert back["size"] == [sx, LY, LZ]
        assert back["structure"]["block_indices"][0] == layer0
        stats.append({"id": f"bismarck:kms_bismarck_{i}", "x": x0, "size": [sx, LY, LZ],
                      "blocks": sum(1 for v in layer0 if v > 0), "palette": len(used)})
    return palette, stats


def write_maps(path):
    sym = {
        "light_gray_concrete": "#", "gray_concrete": "%", "birch_planks": ".", "smooth_stone": ",",
        "black_concrete": "B", "brown_terracotta": "r", "polished_deepslate_wall": "=", "andesite_wall": "|",
        "iron_bars": ":", "redstone_lamp": "L", "redstone_wire": "~", "lever": "/", "ladder": "H", "iron_door": "D",
        "white_concrete": "w", "glass_pane": "g", "spruce_trapdoor": "T", "iron_block": "I", "green_terracotta": "A",
        "light_gray_concrete_slab": "-", "gray_concrete_slab": "_", "stone_button": "o", "air": " ",
        "unpowered_repeater": ">", "sticky_piston": "P", "redstone_torch": "!", "polished_andesite": " ",
        "white_wool": "b", "spruce_planks": "t", "lantern": "*",
    }

    def ch(b):
        if b is None:
            return " "
        return sym.get(b[0][10:], "?")

    lines = ["KMS BISMARCK 1:1 - BLUEPRINT MAPS (generated by source/generate_ship.py)",
             "Local frame: X right = toward the bow (0..250 m from the stern), Z down = port(0) -> starboard(35),",
             "Y up (0 = keel, water to Y8, upper deck Y14 amidships). German frame F = X - 2.5.",
             "Legend: # light-grey steel  % dark-grey  . teak  , steel deck  B black  r anti-fouling  w white bulkhead",
             "        = gun barrel  | mast/pole  : railing  L lamp  ~ dust  > repeater  ! torch  P piston  / lever",
             "        H ladder  D iron door  g window  I machinery  A aircraft  b bunk  t table  * lantern  o button",
             "        ? other   (blank = air or floor)", ""]
    ruler = "".join(str((x // 10) % 10) if x % 10 == 0 else " " for x in range(LX))
    secs = "".join("|" if x in BULK else " " for x in range(LX))

    def plan(title, fn):
        lines.extend([title, "     " + ruler, "sect " + secs])
        for z in range(LZ):
            lines.append(f"z{z:02d}  " + "".join(fn(x, z) for x in range(LX)))
        lines.append("")

    def top(x, z):
        for y in range(LY - 1, -1, -1):
            b = G.get(x, y, z)
            if b is not None and b != AIR:
                return ch(b)
        return " "

    plan("TOP VIEW (highest block in each column)", top)
    lines += ["PROFILE (from starboard, nearest block)", "     " + ruler]
    for y in range(LY - 1, -1, -1):
        row = ""
        for x in range(LX):
            c = " "
            for z in range(LZ - 1, -1, -1):
                b = G.get(x, y, z)
                if b is not None and b != AIR:
                    c = ch(b)
                    break
            row += c
        lines.append(f"y{y:02d}  {row}{'   <- waterline' if y == WATER_TOP else ''}")
    lines.append("")
    for title, y in (("LOWER PLATFORM y=3 (machinery, shell rooms)", 3),
                     ("UPPER PLATFORM y=6 (Kabelgang, Kommandozentrale, propellant rooms)", 6),
                     ("ZWISCHENDECK y=9", 9), ("BATTERY DECK y=12", 12), ("UPPER DECK + 1, y=15", 15),
                     ("SUPERSTRUCTURE y=18", 18), ("y=21", 21), ("y=24", 24), ("BRIDGE y=30", 30)):
        plan(title, lambda x, z, y=y: ch(G.get(x, y, z)))
    lines.append("SECTIONS (X range): " + ", ".join(f"{ROMAN[n - 1]} {sec_range(n)[0]}-{sec_range(n)[1]}"
                                                     for n in range(1, 23)))
    lines.append("")
    lines.append("CONTROL & LABEL POSITIONS (local x, y, z; world = ship origin + local; signs are written by the script)")
    for sg in sorted(SIGNS, key=lambda t: (t["x"], t["y"], t["z"])):
        lines.append(f"  sign ({sg['x']:3d},{sg['y']:3d},{sg['z']:3d})  " + sg["text"].replace("\n", " / "))
    for nb in NOTEBLOCKS:
        lines.append(f"  alarm note block ({nb['x']},{nb['y']},{nb['z']})")
    for c in CIRCUITS:
        lines.append(f"  circuit {c['name']}: inputs {c['inputs']} -> outputs {c['outputs']}"
                     + (f", lit when idle {c['idle']}" if c["idle"] else ""))
    with open(path, "w") as f:
        f.write("\n".join(lines) + "\n")


# ----------------------------------------------------------------------------- surface texture
# Flat single-block surfaces are broken up the way builders do it: patches from smooth value noise plus a little per-block
# jitter, with height gradients (hull grime fades upward from the boot-topping, superstructure walls are darker just above
# the deck they stand on) and teak laid as staggered boards. Every variant is a full opaque block, so redstone behaves the
# same (verify() runs again afterwards); the gun houses keep their plain blocks because the script redraws them.
def _h(x, y, z, s=0):
    v = (x * 73856093) ^ (y * 19349663) ^ (z * 83492791) ^ (s * 2654435761)
    v = (v ^ (v >> 13)) * 1274126177 & 0xFFFFFFFF
    return ((v ^ (v >> 16)) & 0xFFFF) / 65536.0


def _noise(x, y, z, scale, s=0):
    fx_, fy, fz = x / scale, y / scale, z / scale
    x0, y0, z0 = math.floor(fx_), math.floor(fy), math.floor(fz)
    tx, ty, tz = [t * t * (3 - 2 * t) for t in (fx_ - x0, fy - y0, fz - z0)]
    acc = 0.0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (tx if dx else 1 - tx) * (ty if dy else 1 - ty) * (tz if dz else 1 - tz)
                acc += w * _h(x0 + dx, y0 + dy, z0 + dz, s)
    return acc


TEXTURE = {  # base block -> [(upper bound of v, variant)], v in 0..1 (low = darker / worn)
    HULL: [(0.07, B("andesite")), (0.17, B("polished_andesite")), (0.30, B("stone")), (0.93, HULL), (1.01, B("smooth_stone"))],
    DARK: [(0.10, B("deepslate_tiles")), (0.24, B("polished_deepslate")), (1.01, DARK)],
    BOOT: [(0.14, B("blackstone")), (0.26, B("polished_blackstone")), (1.01, BOOT)],
    RED: [(0.08, B("red_terracotta")), (0.17, B("packed_mud")), (1.01, RED)],
    TEAK: [(0.10, B("stripped_birch_wood", pillar_axis="x")), (0.20, B("smooth_sandstone")), (1.01, TEAK)],
    STEEL: [(0.14, B("andesite")), (0.30, B("stone")), (1.01, STEEL)],
    INT_WALL: [(0.10, B("calcite")), (1.01, INT_WALL)],
    FLOOR: [(0.10, B("andesite")), (0.22, B("stone")), (1.01, FLOOR)],
}


def texture():
    keep = set()
    for gun in GUNS:
        for a, b, dy, _ in turret_cells(_shape_of(gun), gun["heading"]):
            keep.add((gun["x"] + a, gun["base"] + dy, gun["z"] + b))
    for c in CIRCUITS:
        keep.update(tuple(p) for p in c["inputs"] + c["outputs"])
    for p, b in list(G.g.items()):
        steps = TEXTURE.get(b)
        if steps is None or p in keep:
            continue
        x, y, z = p
        if b == TEAK:                       # boards about 7 blocks long, butts staggered from strake to strake
            v = 0.65 * _h((x + 3 * z) // 7, y, z, 1) + 0.35 * _h(x, y, z, 2)
        else:
            v = 0.6 * _noise(x, y, z, 5.0, 3) + 0.4 * _h(x, y, z, 4)
            if b == HULL and in_hull(x, y, z):
                v += min(0.0, (y - (WATER_TOP + 6)) * 0.06)          # grime band above the boot-topping
            elif b == HULL:
                v += min(0.0, (y - DECK[min(max(x, 0), LX - 1)] - 2) * 0.08)   # splash / soot at the foot of a house
        for bound, variant in steps:
            if v < bound:
                if variant != b:
                    G.set(x, y, z, variant)
                break


def build():
    build_hull()
    citadel_layout()
    machinery_and_rooms()
    magazines()
    crew_decks()
    companionways()
    deck_armament()
    superstructure()
    deck_fittings()
    railings()
    build_systems()
    interior()
    texture()
    import ship_systems
    ship_systems.verify(sys.modules[__name__])


def main():
    db = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "source", "data", "block_schema_1.26.60.json")
    build()
    bp = os.path.join(ROOT, "behavior_pack")
    # Hanging lanterns and doors pop off in game when the structure is loaded (their support / other half is placed after
    # them, and sea water leaks in through the open cut of a segment until the next one is placed). They are stored as air
    # and placed by the script once the whole hull is in place, lower door halves first.
    fragile = {p: bl for p, bl in G.g.items()
               if bl[0] == "minecraft:lantern" or bl[0].endswith("_door") or bl[0][10:] in SCRIPTED}
    for p in fragile:
        G.g[p] = AIR
    palette, stats = export_structures(os.path.join(bp, "structures", "bismarck"), db)
    G.g.update(fragile)
    fpal = sorted(set(fragile.values()))
    validate_palette(fpal, load_schema(db))
    FRAGILE_USED.update(n[10:] for n, _ in fpal)
    data = {
        "size": [LX, LY, LZ],
        "waterTop": WATER_TOP,
        "segments": [{"id": s["id"], "x": s["x"], "size": s["size"]} for s in stats],
        "signs": SIGNS,
        "noteblocks": NOTEBLOCKS,
        "radar": CONTROLS.get("radar", []),
        "sensors": [list(p) for p in DAYLIGHT],
        "fireControl": CONTROLS.get("fireControl"),
        "guns": GUNS,
        "spawn": CONTROLS.get("spawn", [30, 16, 17]),
        "fragilePalette": [{"name": n, "states": dict(st)} for n, st in fpal],
        "fragile": [[*p, fpal.index(bl)] for p, bl in sorted(fragile.items(), key=lambda kv: (kv[0][1], kv[0]))],
    }
    with open(os.path.join(bp, "scripts", "ship_data.js"), "w") as f:
        f.write("// Generated by source/generate_ship.py - do not edit by hand.\n")
        f.write("export const SHIP = " + json.dumps(data, separators=(",", ":")) + ";\n")
    write_maps(os.path.join(ROOT, "documentation", "BLUEPRINT_MAPS.txt"))
    # rotation fixture: the script (main.js turretCells) must produce exactly these cells - checked by the self-test
    def fnv(cells):
        hsh = 0x811C9DC5
        for ch in ";".join(sorted(f"{a},{b},{dy},{n}" for a, b, dy, n in cells)).encode():
            hsh = ((hsh ^ ch) * 0x01000193) & 0xFFFFFFFF
        return [len(cells), hsh]
    fixture = {f"{g['name']}@{h}": fnv(turret_cells(_shape_of(g), h)) for g in GUNS for h in g["allowed"]}
    with open(os.path.join(ROOT, "source", "test", "turret_fixture.json"), "w") as f:
        json.dump(fixture, f, separators=(",", ":"))
    total = sum(s["blocks"] for s in stats)
    print(f"structure {LX}x{LY}x{LZ} in {len(stats)} segments, palette {len(palette)}, ship blocks {total}, "
          f"signs {len(SIGNS)}, noteblocks {len(NOTEBLOCKS)}, circuits {len(CIRCUITS)}")


if __name__ == "__main__":
    main()
