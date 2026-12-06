"""KMS Bismarck (24 May 1941) - procedural 1:2 block model for Minecraft Bedrock.

Run:  python3 generate_ship.py [block schema or minecraft-data blockStates.json]  (normally via build.py)
Writes:
  behavior_pack/structures/bismarck/kms_bismarck.mcstructure
  behavior_pack/scripts/ship_data.js   (sign / noteblock / radar offsets for the script)
  documentation/BLUEPRINT_MAPS.txt     (top-down plan, profile and deck plans)

Local frame (same as the structure file):
  +X = toward the bow (east when placed), X=0 stern tip, X=125 stem.
  +Z = starboard (south), -Z = port (north). Centreline Z=9; hull Z 1..17 (Z 0/18 stay void).
  Y=0 keel. Water fills Y<=3, Y=4 is the boot-topping, main deck plate Y=8 amidships.
"""
import json
import math
import os
import sys

import nbt_le
from nbt_le import Tag, BYTE, INT, STRING, LIST, COMPOUND

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LX, LY, LZ = 126, 34, 19
CZ = 9
WATER_TOP = 3          # highest local Y that is sea water
BLOCK_VERSION = 18168865  # block-state version used by 1.21.60 .. 1.26.60 palettes

# ----------------------------------------------------------------------------- blocks
N, S, W, E = "N", "S", "W", "E"
FACE_INT = {N: 2, S: 3, W: 4, E: 5}          # facing_direction (ladder, button, sign)
CARD = {N: "north", S: "south", W: "west", E: "east"}
OPP = {N: S, S: N, W: E, E: W}
DVEC = {N: (0, -1), S: (0, 1), W: (-1, 0), E: (1, 0)}   # (dx, dz)
STAIR_DIR = {E: 0, W: 1, S: 2, N: 3}         # weirdo_direction: side of the tall back


def B(name, **st):
    return ("minecraft:" + name, tuple(sorted(st.items())))


AIR = B("air")
HULL = B("light_gray_concrete")      # Hellgrau 50: hull sides and superstructure
SUP = HULL
DARK = B("gray_concrete")            # Dunkelgrau 51: turret roofs, platforms
BOOT = B("black_concrete")           # boot-topping
RED = B("red_terracotta")            # anti-fouling below the waterline
TEAK = B("birch_planks")             # teak deck
STEEL_DECK = B("smooth_stone")       # steel forecastle / quarterdeck areas
INT_WALL = B("white_concrete")       # interior bulkheads painted white
FLOOR = B("polished_andesite")
LAMP = B("redstone_lamp")
GLASS = B("glass_pane")
SCUTTLE = B("black_stained_glass")
BARS = B("iron_bars")
IRON = B("iron_block")
WIRE = B("redstone_wire")
BRONZE = B("waxed_copper")
BRONZE_CUT = B("waxed_cut_copper")


def slab(name="light_gray_concrete_slab", top=False):
    return B(name, **{"minecraft:vertical_half": "top" if top else "bottom"})


def stairs(name, back, upside=False):
    return B(name, weirdo_direction=STAIR_DIR[back], upside_down_bit=int(upside), **{"minecraft:corner": "none"})


def ladder(support):          # support = side the wall is on
    return B("ladder", facing_direction=FACE_INT[OPP[support]])


def button(support):
    return B("stone_button", facing_direction=FACE_INT[OPP[support]], button_pressed_bit=0)


def lever_wall(support):
    return B("lever", lever_direction=CARD[OPP[support]], open_bit=0)


def lever_floor(axis="east_west"):
    return B("lever", lever_direction="up_" + axis, open_bit=0)


def door(facing, upper, hinge=0):
    return B("iron_door", door_hinge_bit=hinge, open_bit=0, upper_block_bit=int(upper),
             **{"minecraft:cardinal_direction": CARD[facing]})


def hatch():
    # closed wooden hatch in the top half of the deck opening (opened by hand)
    return B("spruce_trapdoor", direction=0, open_bit=0, upside_down_bit=1)


def wall_block(name="andesite_wall"):
    return B(name)   # connection states are filled in by connect_pass()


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

    def shell(self, x0, x1, y0, y1, z0, z1, wall, floor=None, roof=None, inside=AIR):
        """Closed room: walls on the box faces, optional floor/roof, cleared inside."""
        self.box(x0, x1, y0, y1, z0, z1, wall)
        self.box(x0 + 1, x1 - 1, y0 + (1 if floor else 0), y1 - (1 if roof else 0), z0 + 1, z1 - 1, inside)
        if floor:
            self.box(x0, x1, y0, y0, z0, z1, floor)
        if roof:
            self.box(x0, x1, y1, y1, z0, z1, roof)

    def mirror(self, z):
        return 2 * CZ - z


G = Grid()
SIGNS = []        # {x,y,z,support,text}
NOTEBLOCKS = []   # {x,y,z, button:{x,y,z,support}}
CONTROLS = {}     # named offsets for the script


def sign(x, y, z, support, text):
    SIGNS.append({"x": x, "y": y, "z": z, "facing": FACE_INT[OPP[support]], "text": text})
    G.set(x, y, z, AIR)


# ----------------------------------------------------------------------------- hull lines
def deck_y(x):
    """Main deck plate height. Sheer rises over the Atlantic bow."""
    if x >= 119:
        return 11
    if x >= 111:
        return 10
    if x >= 100:
        return 9
    return 8


def stem_x(y):
    """Raked stem: forefoot at X~117 on the keel, stem head at X=125."""
    return 117.0 + min(y, deck_y(125)) * (8.0 / deck_y(125))


def bottom_y(x):
    """Keel line: flat, rising aft into the cut-up under the stern counter."""
    if x < 16:
        return int(round((16 - x) / 16 * 4))
    return 0


HW_MAX = 8.0      # max half-beam: 17 blocks (Z 1..17) = 34 m; an odd width keeps a centreline column (Z=9)
MID_AFT, MID_FWD = 44, 80   # short parallel midbody, as on the real ship (roughly 35%..64% of the length)


def half_width(x, y):
    """Waterplane taken from the 1941 plan view: long fine run forward of Bruno, gradual taper aft of Caesar."""
    if x > MID_FWD:
        end = stem_x(y)
        if x > end + 0.01:
            return -1.0
        t = (x - MID_FWD) / (end - MID_FWD)
        hw = HW_MAX * (1 - t ** 1.8)
        if y > 4:                       # Atlantic-bow flare above the waterline
            hw = min(HW_MAX, hw * (1 + 0.05 * (y - 4)))
    elif x < MID_AFT:
        t = (MID_AFT - x) / MID_AFT
        hw = HW_MAX * (1 - 0.55 * t ** 1.6)
        if x < 3:                       # rounded cruiser stern
            hw *= math.sqrt(max(0.0, 1 - ((3 - x) / 3.6) ** 2))
        if y <= 4 and x < 20:           # fine underwater run aft
            hw -= (20 - x) / 20 * (4 - y + 1) * 0.55
    else:
        hw = HW_MAX
    yb = y - bottom_y(x)
    if yb == 0:
        hw -= 1.7                       # bilge radius
    elif yb == 1:
        hw -= 0.6
    return hw


def in_hull(x, y, z):
    if not (0 <= x < LX and 0 <= z < LZ):
        return False
    if y < bottom_y(x) or y > deck_y(x):
        return False
    return abs(z - CZ) <= half_width(x, y) + 0.35


def hull_colour(y):
    if y <= WATER_TOP:
        return RED
    if y == WATER_TOP + 1:
        return BOOT
    return HULL


def interior_hw(x, y):
    """Largest |z-CZ| that is inside the plating at (x, y)."""
    m = -1
    for dz in range(0, 10):
        if in_hull(x, y, CZ + dz) and in_hull(x, y, CZ + dz + 1) and in_hull(x + 1, y, CZ + dz) \
                and in_hull(x - 1, y, CZ + dz) and in_hull(x, y - 1, CZ + dz):
            m = dz
    return m


def build_hull():
    for x in range(LX):
        dy = deck_y(x)
        for y in range(LY):
            for z in range(LZ):
                if not in_hull(x, y, z):
                    continue
                edge = any(not in_hull(x + a, y + b, z + c) for a, b, c in
                           ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, -1, 0)))
                if y == dy:
                    side_edge = not in_hull(x, y, z + 1) or not in_hull(x, y, z - 1) or \
                        not in_hull(x + 1, y, z) or not in_hull(x - 1, y, z)
                    if side_edge:
                        G.set(x, y, z, HULL)
                    elif x > 107 or x < 6:
                        G.set(x, y, z, STEEL_DECK)
                    else:
                        G.set(x, y, z, TEAK)
                elif edge:
                    G.set(x, y, z, hull_colour(y))
                else:
                    G.set(x, y, z, AIR)
    # inner bottom (tank top) and the middle-deck floor
    for x in range(LX):
        for z in range(LZ):
            yb = bottom_y(x)
            if G.get(x, yb + 1, z) == AIR:
                G.set(x, yb + 1, z, FLOOR)          # tank top
            if G.get(x, 5, z) == AIR and x > 8:
                G.set(x, 5, z, FLOOR)               # middle deck
    # scuttles (portholes) fore and aft of the armoured citadel
    for x in list(range(6, 30, 2)) + list(range(96, 116, 2)):
        for z in range(LZ):
            for y in (6,):
                if G.get(x, y, z) == HULL and (G.get(x, y, z + 1) == AIR or G.get(x, y, z - 1) == AIR):
                    G.set(x, y, z, SCUTTLE)
    # hawse pipes, anchors and stem anchor
    for zs in (-1, 1):
        x = 117
        y = deck_y(x) - 1
        zz = CZ + zs * int(half_width(x, y) + 0.35)
        G.set(x, y, zz, BOOT)
        G.set(x - 1, y - 1, zz, B("deepslate_tiles"))
        G.set(x - 1, y - 2, zz, B("deepslate_tiles"))
    G.set(124, deck_y(124) - 1, CZ, BOOT)
    # rudders (twin) and three propellers
    for z in (7, 11):
        G.box(2, 3, 1, 4, z, z, RED)
    for zc, xs in ((CZ, 6), (CZ - 4, 11), (CZ + 4, 11)):
        yc = 2
        G.set(xs, yc, zc, BRONZE)
        for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            G.set(xs, yc + a, zc + b, BRONZE_CUT)
        G.box(xs + 1, xs + 6, yc, yc, zc, zc, B("iron_block"))     # shaft + bossing
    # bilge keels
    for z in (2, 16):
        G.box(38, 88, 0, 0, z, z, RED)


# ----------------------------------------------------------------------------- deck fittings
def railings():
    for x in range(LX):
        dy = deck_y(x)
        for z in range(LZ):
            if G.get(x, dy, z) != HULL:
                continue
            if not in_hull(x, dy, z + 1) or not in_hull(x, dy, z - 1) or not in_hull(x + 1, dy, z):
                if 6 <= x <= 122:
                    G.set(x, dy + 1, z, BARS)


def barbette(xc, ytop, r=2.7):
    for x in range(int(xc - r) - 1, int(xc + r) + 2):
        for z in range(LZ):
            d = math.hypot(x - xc, z - CZ)
            if d <= r:
                for y in range(2, ytop + 1):
                    if d > r - 1:
                        G.set(x, y, z, DARK if y > deck_y(x) else B("gray_concrete"))
                    elif y > 1:
                        G.set(x, y, z, AIR)
                # ammunition hoist down the centre
            if d <= 0.5:
                for y in range(2, ytop):
                    G.set(x, y, z, B("iron_chain", pillar_axis="y"))


def main_turret(xc, base_y, fwd):
    """38 cm SK C/34 twin turret (Drh LC/34). fwd=+1 guns toward the bow."""
    barbette(xc, base_y - 1)
    s = fwd
    back, front = xc - 4 * s, xc + 4 * s
    xs = sorted((back, front))
    G.box(xs[0], xs[1], base_y, base_y + 2, 7, 11, HULL)            # house 10 m wide
    G.box(xs[0], xs[1], base_y + 3, base_y + 3, 7, 11, DARK)        # roof
    # sloped front plate
    for z in range(7, 12):
        G.set(front, base_y + 2, z, stairs("light_gray_concrete_stairs", W if s > 0 else E))
        G.set(front, base_y + 3, z, AIR)
    # rangefinder arms at the rear
    for z in (6, 12):
        G.box(back, back + s, base_y + 2, base_y + 2, z, z, DARK)
    G.box(back + s, back + 2 * s, base_y + 3, base_y + 3, 5, 13, slab("gray_concrete_slab"))
    # guns
    for z in (8, 10):
        for i in range(1, 8):
            G.set(front + i * s, base_y + 1, z, wall_block())
        G.set(front + s, base_y + 1, z, B("gray_concrete"))       # blast bag / mantlet
    # crew access hatch on the roof rear
    G.set(back + s, base_y + 3, CZ, B("iron_trapdoor", direction=0, open_bit=0, upside_down_bit=0))


def sec_turret(xc, zc, fwd, base_y):
    """15 cm SK C/28 twin turret (Drh L C/34)."""
    s = fwd
    G.box(xc - s, xc + 2 * s, base_y, base_y + 1, zc - 1, zc + 1, HULL)
    G.box(xc - s, xc + 2 * s, base_y + 2, base_y + 2, zc - 1, zc + 1, slab("gray_concrete_slab"))
    for z in (zc - 1, zc + 1):
        for i in range(1, 4):
            G.set(xc + 2 * s + i * s, base_y + 1, z, wall_block())


def aa_mount(x, z, y, out):
    """10.5 cm SK C/33 twin AA mount on an open platform with shield."""
    G.set(x, y, z, B("polished_andesite"))
    G.set(x, y + 1, z, slab("light_gray_concrete_slab"))
    dx, dz = DVEC[out]
    for i in (1, 2):
        G.set(x + dx * i, y + 1, z + dz * i, wall_block())


def director(x, z, y):
    """SL-8 stabilised AA director (the domed 'Wackeltopf')."""
    G.set(x, y, z, wall_block())
    for a in (-1, 0, 1):
        for c in (-1, 0, 1):
            G.set(x + a, y + 1, z + c, HULL)
            G.set(x + a, y + 2, z + c, HULL if (a == 0 or c == 0) else AIR)
    G.set(x, y + 3, z, slab())
    G.set(x + 1, y + 2, z, B("black_concrete"))      # rangefinder port


def boat(x0, z, y, length=5):
    for x in range(x0, x0 + length):
        G.set(x, y, z, B("spruce_planks") if x in (x0, x0 + length - 1) else B("spruce_slab", **{"minecraft:vertical_half": "bottom"}))
        G.set(x, y - 1, z, HULL)


def arado(x0, y, z0, nose):
    """Arado Ar 196 floatplane (2 per ship on 24 May 1941 were embarked; 4 carried)."""
    L, Wd = 6, 7          # length along nose axis, wing span
    dx, dz = DVEC[nose]
    px, pz = abs(dz), abs(dx)          # wing axis, perpendicular to the nose
    fus = B("green_concrete")
    for i in range(L):
        x, z = x0 + dx * i, z0 + dz * i
        G.set(x, y + 1, z, fus)
        if i == L - 1:
            G.set(x, y + 1, z, B("black_concrete"))             # BMW 132 engine cowling
            G.set(x + dx, y + 1, z + dz, B("iron_trapdoor", direction=0, open_bit=1, upside_down_bit=0))
        if i == 0:
            G.set(x, y + 2, z, fus)                            # fin
            for w in (-1, 1):
                G.set(x + px * w, y + 1, z + pz * w, slab("green_concrete_slab"))
        if i == 3:
            G.set(x, y + 2, z, B("glass_pane"))                # canopy
        if i in (3, 4):
            for w in range(-(Wd // 2), Wd // 2 + 1):
                if w:
                    G.set(x + px * w, y + 1, z + pz * w, slab("green_concrete_slab", top=True))
        if 2 <= i <= 5:                                          # twin floats
            for w in (-1, 1):
                G.set(x + px * w * 2, y - 1, z + pz * w * 2, B("light_blue_concrete"))
            if i in (3, 4):
                for w in (-1, 1):
                    G.set(x + px * w * 2, y, z + pz * w * 2, wall_block())


def mast(x, z, y0, y1):
    for y in range(y0, y1 + 1):
        G.set(x, y, z, wall_block())


def crane(x, z, y0, inboard):
    """Boat/aircraft crane: king post and luffing jib."""
    for y in range(y0, y0 + 5):
        G.set(x, y, z, B("gray_concrete"))
    for i in range(1, 6):
        G.set(x - i, y0 + 4 + (i + 1) // 2, z, wall_block())
    G.set(x - 5, y0 + 6, z, wall_block())
    for y in range(y0 + 2, y0 + 7):
        G.set(x - 6, y, z, B("iron_chain", pillar_axis="y"))


# ----------------------------------------------------------------------------- superstructure
def ladder_run(x, z, y0, y1, support):
    """Ladder from y0..y1 at (x,z), wall on the `support` side (forced solid)."""
    dx, dz = DVEC[support]
    for y in range(y0, y1 + 1):
        if G.get(x + dx, y, z + dz) in (None, AIR):
            G.set(x + dx, y, z + dz, SUP)
        G.set(x, y, z, ladder(support))


def iron_doorway(x, y, z, axis, label=None):
    """2-high iron door with a button on each side. axis = direction you walk through ('x' or 'z')."""
    facing = E if axis == "x" else S
    G.set(x, y, z, door(facing, False))
    G.set(x, y + 1, z, door(facing, True))
    if axis == "x":
        # wall runs along z; buttons on the block beside the door, both faces
        for side, sup in ((-1, E), (1, W)):
            G.set(x + side, y + 1, z + 1, button(sup))
            if G.get(x, y + 1, z + 1) in (None, AIR):
                G.set(x, y + 1, z + 1, SUP)
    else:
        for side, sup in ((-1, S), (1, N)):
            G.set(x + 1, y + 1, z + side, button(sup))
            if G.get(x + 1, y + 1, z) in (None, AIR):
                G.set(x + 1, y + 1, z, SUP)


def windows_row(x0, x1, y, z):
    for x in range(x0, x1 + 1):
        G.set(x, y, z, GLASS)


def build_forecastle_fittings():
    # breakwater ahead of turret Anton
    for z in range(3, 16):
        x = 108 - abs(z - CZ) // 2
        G.set(x, deck_y(x) + 1, z, HULL)
    # anchor windlass / capstans and cable
    for z in (5, 13):
        G.set(115, deck_y(115) + 1, z, B("gray_concrete"))
        for x in range(116, 118):
            G.set(x, deck_y(x) + 1, z, B("iron_chain", pillar_axis="x"))
    G.set(121, deck_y(121) + 1, CZ, B("gray_concrete"))
    # jack staff
    mast(125, CZ, deck_y(125) + 1, deck_y(125) + 4)
    # bollards / fairleads along the forecastle and quarterdeck
    for x in (12, 20, 112, 104):
        for z in (2, 16):
            G.set(x, deck_y(x) + 1, z, B("gray_concrete"))
    # ensign staff aft (no flag modelled)
    mast(1, CZ, deck_y(1) + 1, deck_y(1) + 4)


def build_forward_superstructure():
    # Level 1 deckhouse (01 level): continuous from X 38 to 89, Z 4..14, rooms Y 9..11, roof 12 = boat deck
    G.shell(38, 89, 8, 12, 4, 14, SUP, floor=TEAK, roof=SUP)
    # armoured conning tower ahead of the bridge
    for x in range(86, 92):
        for z in range(5, 14):
            if math.hypot((x - 88.5) / 1.4, z - CZ) <= 3.3:
                for y in range(9, 15):
                    G.set(x, y, z, B("gray_concrete"))
    G.box(87, 90, 13, 13, 8, 10, B("black_concrete"))          # vision slits
    G.box(88, 89, 15, 15, 6, 12, slab("gray_concrete_slab"))    # CT rangefinder hood
    G.box(86, 90, 15, 15, 9, 9, DARK)
    # Level 2: chart room (X 73..77) + navigating bridge (X 79..84); floor 12, roof 16
    G.shell(72, 85, 12, 16, 5, 13, SUP, floor=SUP, roof=SUP)
    for z in range(6, 13):
        G.set(85, 14, z, GLASS)
    windows_row(79, 84, 14, 5)
    windows_row(79, 84, 14, 13)
    windows_row(73, 76, 14, 5)
    windows_row(73, 76, 14, 13)
    # open bridge wings (cantilevered past the deckhouse) Z 1..3 and 15..17
    for z in list(range(1, 4)) + list(range(15, 18)):
        for x in range(79, 85):
            G.set(x, 12, z, SUP)
        G.set(78, 13, z, BARS)
        G.set(85, 13, z, BARS)
    for x in (79, 80, 84):             # outer rail; X81..83 hold the side light and its lens glass
        G.set(x, 13, 1, BARS)
        G.set(x, 13, 17, BARS)
    # foretop tower on the bridge roof: X 74..79, Z 6..12, Y 17..19, roof 20
    G.shell(74, 79, 16, 20, 6, 12, SUP, roof=SUP)
    windows_row(75, 78, 18, 6)
    windows_row(75, 78, 18, 12)
    for z in range(7, 12):
        G.set(79, 18, z, GLASS)
    # 10.5 m main fire-control rangefinder with the FuMO 23 radar mattress on its face
    G.box(75, 77, 21, 22, 8, 11, DARK)
    G.box(76, 76, 22, 22, 3, 15, DARK)
    G.box(78, 78, 21, 22, 8, 11, BARS)
    G.set(77, 20, 7, hatch())
    # foremast on the aft side of the tower, with yard and steaming light
    mast(74, CZ, 21, 27)
    for z in range(6, 13):
        G.set(74, 25, z, wall_block())
    G.set(74, 28, CZ, B("sea_lantern"))
    # SL-8 AA directors abreast the tower on cantilevered platforms
    for zz in (3, 15):
        G.box(75, 77, 16, 16, zz - 1, zz + 1, slab("gray_concrete_slab", top=True))
        director(76, zz, 17)


def build_funnel_and_hangar():
    d = 12  # boat deck plate (roof of level 1)
    # funnel X 62..70 (centre 66), Z 6..12, Y 13..18, cap 19
    for x in range(61, 72):
        for z in range(5, 14):
            if ((x - 66) / 4.3) ** 2 + ((z - CZ) / 3.4) ** 2 <= 1.0:
                inner = ((x - 66) / 3.3) ** 2 + ((z - CZ) / 2.4) ** 2 <= 1.0
                for y in range(d + 1, 19):
                    if inner:
                        G.set(x, y, z, B("black_concrete") if y >= 17 else AIR)
                    else:
                        G.set(x, y, z, DARK if y == 18 else SUP)
                G.set(x, 19, z, AIR if inner else slab("gray_concrete_slab"))
    # searchlight platform around the funnel (floor Y15), lamps/levers added in redstone()
    for x in range(61, 72):
        for z in range(5, 14):
            if ((x - 66) / 4.3) ** 2 + ((z - CZ) / 3.4) ** 2 > 1.0:
                G.set(x, 15, z, slab("gray_concrete_slab", top=True))
    ladder_run(71, CZ, 13, 15, W)
    # main hangar under the mainmast: X 44..52, Z 5..13, floor 12, roof 16
    G.shell(44, 52, 12, 16, 5, 13, SUP, floor=SUP, roof=SUP)
    # forward hangar doors: two iron doors either side of a control pillar
    G.set(52, 13, 8, door(E, False)); G.set(52, 14, 8, door(E, True))
    G.set(52, 13, 10, door(E, False, 1)); G.set(52, 14, 10, door(E, True, 1))
    G.set(52, 13, 9, SUP)
    G.set(53, 13, 9, lever_wall(W))
    G.set(51, 13, 9, lever_wall(E))
    sign(53, 14, 9, W, "HANGAR\nDOORS\nlever below")
    # cross-deck catapult X 55..56 spanning the beam at boat-deck level
    for z in range(1, 18):
        G.set(55, 13, z, slab("smooth_stone_slab"))
        G.set(56, 13, z, slab("smooth_stone_slab"))
    for z in (1, 2, 3, 15, 16, 17):
        G.set(55, 12, z, B("gray_concrete"))
        G.set(56, 12, z, B("gray_concrete"))
    arado(56, 15, 6, S)           # on the catapult, nose to starboard
    arado(45, 14, CZ, E)          # stowed in the hangar
    # mainmast with yards, standing on the hangar roof
    mast(48, CZ, 17, 27)
    for z in range(5, 14):
        G.set(48, 24, z, wall_block())
    for z in range(7, 12):
        G.set(48, 26, z, wall_block())
    G.set(48, 28, CZ, B("sea_lantern"))
    # boats and boat cranes beside the funnel, 10.5 cm AA mounts and directors
    for z in (4, 14):
        boat(63, z, 14)
        crane(62, z, 13, W)
    for x in (46, 50):
        aa_mount(x, 4, 13, N)
        aa_mount(x, 14, 13, S)
    aa_mount(71, 4, 13, N)
    aa_mount(71, 14, 13, S)
    director(46, 7, 17)
    director(46, 11, 17)
    # access from the main deck to the boat deck (outboard ladders on the deckhouse)
    ladder_run(60, 3, 9, 12, S)
    ladder_run(60, 15, 9, 12, N)


def build_aft_superstructure():
    G.shell(38, 43, 12, 16, 5, 13, SUP, floor=SUP, roof=SUP)
    windows_row(39, 42, 14, 5)
    windows_row(39, 42, 14, 13)
    G.box(41, 41, 17, 17, 4, 14, DARK)          # aft 10.5 m rangefinder arms
    G.box(40, 42, 17, 18, 8, 10, DARK)          # aft command post hood
    G.set(43, 17, 6, LAMP); G.set(43, 17, 12, LAMP)     # aft searchlights (static)
    ladder_run(39, CZ, 9, 16, W)                # inside: main deck level -> aft roof


# ----------------------------------------------------------------------------- interior
TRANSVERSE = [8, 19, 29, 38, 47, 62, 81, 90, 99, 108]   # watertight bulkheads (X)


def interior():
    # --- middle deck (Y6..7): side passages inboard of the plating, rooms on the centreline
    for x in range(9, 117):
        ihw = interior_hw(x, 6)
        if ihw < 5:
            continue
        for z in range(LZ):
            dz = abs(z - CZ)
            if dz == ihw - 2:          # longitudinal bulkhead between passage and rooms
                for y in (6, 7):
                    if G.get(x, y, z) == AIR:
                        G.set(x, y, z, INT_WALL)
        if x in TRANSVERSE:
            for z in range(LZ):
                if abs(z - CZ) < ihw - 2:
                    for y in (6, 7):
                        if G.get(x, y, z) == AIR:
                            G.set(x, y, z, INT_WALL)
    # doorways from the passages into each compartment
    for a, b in zip(TRANSVERSE, TRANSVERSE[1:] + [117]):
        xm = (a + b) // 2
        ihw = interior_hw(xm, 6)
        if ihw < 5:
            continue
        for zs in (-1, 1):
            z = CZ + zs * (ihw - 2)
            G.set(xm, 6, z, AIR)
            G.set(xm, 7, z, AIR)
    # --- lower deck (Y2..4): transverse bulkheads
    for x in TRANSVERSE:
        for z in range(LZ):
            for y in (2, 3, 4):
                if G.get(x, y, z) == AIR:
                    G.set(x, y, z, INT_WALL)
        # watertight door on the centreline (machinery spaces are entered by ladder instead)
        if G.get(x, 2, CZ) == INT_WALL and x not in (47, 62):
            G.set(x, 2, CZ, AIR); G.set(x, 3, CZ, AIR)

    # --- engine rooms X 48..61 : open over two decks (Y2..7), three turbine rooms
    for x in range(48, 62):
        for z in range(LZ):
            if G.get(x, 5, z) == FLOOR and 4 <= z <= 14:
                G.set(x, 5, z, AIR)
    for zc, label in ((5, "PORT"), (CZ, "CENTRE"), (13, "STBD")):
        G.box(50, 59, 2, 3, zc, zc, IRON)                       # turbine casing
        G.box(51, 58, 4, 4, zc, zc, slab("light_gray_concrete_slab"))
        G.box(50, 50, 2, 4, zc, zc, BRONZE)                     # reduction gear
        G.box(48, 49, 2, 2, zc, zc, B("iron_block"))            # shaft going aft
    for z in (7, 11):                                           # longitudinal bulkheads with walkways
        for x in range(48, 62):
            G.set(x, 2, z, B("iron_bars"))
            G.set(x, 5, z, slab("smooth_stone_slab", top=True))
    # --- boiler rooms X 63..80: 12 Wagner high-pressure boilers in 6 rooms
    for x in range(63, 81):
        for z in range(LZ):
            if G.get(x, 5, z) == FLOOR and 4 <= z <= 14:
                G.set(x, 5, z, AIR)
    for xb in (64, 70, 76):
        for zb in (5, 12):
            G.box(xb, xb + 2, 2, 5, zb, zb + 1, B("gray_concrete"))
            G.box(xb, xb + 2, 6, 6, zb, zb + 1, B("light_gray_concrete"))
            G.set(xb + 1, 2, zb + (1 if zb < CZ else 0) + (0 if zb < CZ else -1), B("black_concrete"))
            G.set(xb + 1, 3, zb + (1 if zb < CZ else 0) + (0 if zb < CZ else -1), B("red_stained_glass"))
    # ladders from the middle-deck passage doorways down into the engine and boiler rooms
    for xl in (54, 71):
        ladder_run(xl, 4, 2, 5, N)
        ladder_run(xl, 14, 2, 5, S)
    for x in range(63, 81):       # stoking flat walkway
        G.set(x, 5, CZ, slab("smooth_stone_slab", top=True))
    # --- electrical plant X 39..46 (lower): diesel / turbo generators
    for xg in (40, 44):
        for zg in (4, 14):
            G.box(xg, xg + 1, 2, 3, zg - 1, zg + 1, B("iron_block"))
            G.set(xg, 4, zg, B("gray_concrete"))
    # --- steering gear X 1..7
    for z in (7, 11):
        G.box(3, 5, 5, 5, z, z, B("iron_block"))
        G.set(4, 6, z, B("grindstone", attachment="standing", direction=0))
    # --- magazines around barbettes (lower deck): shell racks
    for xc in (25, 33, 94, 102):
        for dx in (-4, 4):
            for z in range(4, 15):
                if G.get(xc + dx, 2, z) == AIR:
                    G.set(xc + dx, 2, z, B("andesite_wall"))
    # --- crew accommodation: bunks (wool + slab frames) and mess tables in middle-deck rooms
    for a, b in zip(TRANSVERSE, TRANSVERSE[1:]):
        if a in (47, 62):         # machinery spaces
            continue
        for x in range(a + 1, b):
            ihw = interior_hw(x, 6)
            for z in range(LZ):
                dz = abs(z - CZ)
                if G.get(x, 6, z) != AIR or dz >= ihw - 2:
                    continue
                if any(math.hypot(x - xc, z - CZ) <= 3.7 for xc in (25, 33, 94, 102)):
                    continue
                if dz == ihw - 3 and x % 2 == 0:
                    G.set(x, 6, z, B("white_wool"))                 # lower bunk
                    G.set(x, 7, z, slab("spruce_slab", top=True))   # upper bunk frame
                elif dz == 1 and x % 4 == 1:
                    G.set(x, 6, z, B("spruce_planks"))              # mess table


def ladders_and_hatches():
    """Companionways from the main deck down through both decks."""
    for x in (14, 34, 88, 104):
        ihw = interior_hw(x, 6)
        for zs in (-1, 1):
            z = CZ + zs * (ihw - 1)            # inner lane of the side passage
            wall = S if zs < 0 else N          # against the longitudinal bulkhead
            wz = z + (1 if zs < 0 else -1)
            G.set(x, deck_y(x), z, hatch())
            G.set(x, deck_y(x) + 1, z, AIR)
            for y in range(6, deck_y(x)):
                G.set(x, y, z, ladder(wall))
                if G.get(x, y, wz) in (None, AIR):
                    G.set(x, y, wz, INT_WALL)
            # through the middle-deck floor down to the lower deck
            for y in range(2, 6):
                G.set(x + 1, y, z, ladder(wall))
                if G.get(x + 1, y, wz) in (None, AIR):
                    G.set(x + 1, y, wz, INT_WALL)
    # deckhouse doors from the main deck (port + stbd)
    for z in (4, 14):
        iron_doorway(74, 9, z, "z")
        iron_doorway(41, 9, z, "z")
    # level 1 interior partitions with centre doorways
    for x in (45, 58, 76):
        for z in range(5, 14):
            for y in (9, 10, 11):
                G.set(x, y, z, INT_WALL)
        G.set(x, 9, CZ, AIR); G.set(x, 10, CZ, AIR)
    # level 1 -> chart room (through the boat deck), chart room -> foretop
    ladder_run(73, 6, 9, 12, N)
    ladder_run(77, 7, 13, 19, N)
    G.set(77, 16, 7, ladder(N))
    # level 2: partition chart room (aft) / bridge (fwd), door in from the boat deck
    for z in range(6, 13):
        for y in (13, 14, 15):
            G.set(78, y, z, INT_WALL)
    G.set(78, 13, 6, AIR); G.set(78, 14, 6, AIR)
    iron_doorway(72, 13, 11, "x")
    # bridge side doors onto the wings
    for z in (5, 13):
        G.set(80, 13, z, AIR); G.set(80, 14, z, AIR)


# ----------------------------------------------------------------------------- redstone
def lamp_strip(x0, z, lever_support, length=12, floor_y=5):
    """Lever + dust over a row of floor lamps (one lighting circuit, <=12 lamps).
    The lever sits at floor level beside the first dust, so it powers the line directly."""
    G.set(x0, floor_y + 1, z, lever_wall(lever_support))
    for i in range(1, length + 1):
        x = x0 + i
        if G.get(x, floor_y + 1, z) not in (AIR, None) or G.get(x, floor_y, z) in (None, AIR):
            break
        G.set(x, floor_y, z, LAMP)
        G.set(x, floor_y + 1, z, WIRE)


def redstone():
    # 1) Middle-deck lighting: one switched circuit per 14-block section on each side passage.
    #    Pattern per section: lever, 12 x (dust on lamp), one empty cell (isolates the next lever).
    for zs in (-1, 1):
        x = 16
        while x < 100:
            ihw = interior_hw(x, 6)
            if ihw >= 5:
                z = CZ + zs * ihw
                wall = N if zs < 0 else S
                if G.get(x, 6, z) == AIR:
                    lamp_strip(x, z, wall)
                    sign(x, 7, z, wall, "LIGHTS\n%s passage\nX%d-%d" % ("PORT" if zs < 0 else "STBD", x + 1, x + 12))
            x += 14
    # 2) Bridge: navigation lights, port red (Z1) and starboard green (Z17), one lever on the binnacle
    xb = 82
    G.set(xb, 13, CZ, B("gray_concrete"))           # binnacle / console
    G.set(xb, 14, CZ, lever_floor("north_south"))
    sign(xb + 1, 13, CZ, W, "NAV LIGHTS\nlever on\nbinnacle")
    for z in list(range(2, CZ)) + list(range(CZ + 1, 17)):
        G.set(xb, 13, z, WIRE)                      # cable passes through the wheelhouse walls at Z5/Z13
    for z, glass in ((1, "red_stained_glass"), (17, "green_stained_glass")):
        G.set(xb, 13, z, LAMP)
        G.set(xb, 14, z, B(glass))
        G.set(xb + 1, 13, z, B(glass))
        G.set(xb - 1, 13, z, B(glass))
    G.set(84, 13, CZ, B("gray_concrete"))           # helm stand
    # 3) Funnel searchlights: one lever per side, each lights the two lamps on its side
    for zs in (-1, 1):
        zl = CZ + zs * 4
        G.set(66, 16, zl, lever_floor("east_west"))
        sign(66, 17, zl, S if zs < 0 else N, "SEARCH-\nLIGHTS\n" + ("PORT" if zs < 0 else "STBD"))
        for x in range(62, 71):
            if x != 66:
                G.set(x, 16, zl, WIRE)
        for x in (61, 71):
            G.set(x, 16, zl, LAMP)
            G.set(x, 17, zl, slab("gray_concrete_slab"))
    # 4) Central electrical control panel - command room (level 1, X 77..85)
    G.box(77, 77, 9, 11, 5, 13, B("gray_concrete"))      # panel board on the aft bulkhead
    G.set(77, 9, CZ, B("gray_concrete")); G.set(77, 10, CZ, B("gray_concrete"))
    G.set(76, 9, CZ, INT_WALL); G.set(76, 10, CZ, INT_WALL)
    G.set(76, 9, 12, AIR); G.set(76, 10, 12, AIR)      # move the doorway beside the panel
    G.set(77, 9, 12, AIR); G.set(77, 10, 12, AIR)
    for z, text in ((6, "LIGHTS\nPORT SIDE"), (CZ, "MAIN\nLIGHTING"), (11, "LIGHTS\nSTBD SIDE")):
        G.set(78, 9, z, lever_wall(W))
        sign(78, 10, z, W, text)
        for x in range(79, 86):
            G.set(x, 8, z, LAMP)
            G.set(x, 9, z, WIRE)
    # 5) Engine-room telegraph / shaft indicator console (centre turbine room, forward end)
    for z, text in ((8, "PORT\nSHAFT"), (CZ, "CENTRE\nSHAFT"), (10, "STBD\nSHAFT")):
        G.set(61, 2, z, B("gray_concrete"))
        G.set(61, 3, z, LAMP)
        G.set(61, 4, z, B("gray_concrete"))
        G.set(60, 2, z, lever_wall(E))
        sign(60, 4, z, E, text)
        G.set(60, 3, z, AIR)
    # 6) Alarm stations: note block + button (placed by the script, they need block entities)
    NOTEBLOCKS.extend([
        {"x": 80, "y": 13, "z": 11, "button": {"x": 79, "y": 13, "z": 11, "facing": FACE_INT[W]}, "under": "iron_block"},
        {"x": 49, "y": 2, "z": 8, "button": {"x": 50, "y": 2, "z": 8, "facing": FACE_INT[E]}, "under": "iron_block"},
        {"x": 45, "y": 13, "z": 6, "button": {"x": 46, "y": 13, "z": 6, "facing": FACE_INT[E]}, "under": "iron_block"},
    ])
    for nb in NOTEBLOCKS:
        G.set(nb["x"], nb["y"] - 1, nb["z"], B(nb["under"]))
        G.set(nb["x"], nb["y"], nb["z"], AIR)
        G.set(nb["button"]["x"], nb["button"]["y"], nb["button"]["z"], AIR)
    sign(80, 13, 12, N, "ALARM\nbutton on\nnote block")
    sign(49, 2, 7, S, "ALARM")
    sign(45, 13, 7, N, "ALARM")
    # 7) FuMO 23 radar display (script-driven sweep, lever ON/OFF) in the chart-room wall X=78
    for y in (13, 14, 15):
        for z in (8, 9, 10):
            G.set(78, y, z, B("black_concrete"))
    G.set(78, 14, 9, B("verdant_froglight", pillar_axis="y"))
    G.set(77, 14, 11, lever_wall(E))
    sign(77, 15, 11, E, "FuMO 23\nRADAR\nlever ON/OFF")
    ring = [(15, 9), (15, 10), (14, 10), (13, 10), (13, 9), (13, 8), (14, 8), (15, 8)]
    CONTROLS["radar"] = {"lever": [77, 14, 11], "ring": [[78, y, z] for y, z in ring], "centre": [78, 14, 9]}
    # chart table
    G.box(74, 76, 13, 13, 9, 10, B("cartography_table"))


def connect_pass():
    """Fill connection states for panes, bars, fences, walls and redstone dust."""
    PANE = ("glass_pane", "iron_bars")

    def name(b):
        return b[0][10:] if b else ""

    def solid(b):
        if not b or b == AIR:
            return False
        n = name(b)
        return not any(k in n for k in ("slab", "stairs", "pane", "bars", "fence", "wall", "door", "trapdoor",
                                        "ladder", "lever", "button", "redstone_wire", "carpet", "chain",
                                        "lantern", "water", "air", "grindstone"))

    out = {}
    for (x, y, z), b in G.g.items():
        n = name(b)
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
        elif n == "redstone_wire":
            def conn(v):
                m = name(v)
                return m in ("redstone_wire", "lever", "redstone_lamp", "stone_button") or "door" in m
            st = {"redstone_" + key[d]: ("side" if conn(v) else "none") for d, v in nb.items()}
            st["redstone_signal"] = 0
            out[(x, y, z)] = B(n, **st)
    G.g.update(out)


# ----------------------------------------------------------------------------- export
def load_schema(path):
    """Block-state schema {name: {state: {type, values}}}. Accepts the compact schema file in
    source/data or a full minecraft-data blockStates.json (list of permutations)."""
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
    """Every palette entry must name a real block and give exactly its states with allowed values."""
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


def export_structure(path, db_path):
    palette = sorted({b for b in G.g.values()}, key=lambda b: (b[0], b[1]))
    if AIR in palette:
        palette.remove(AIR)
    palette.insert(0, AIR)
    types = validate_palette(palette, load_schema(db_path))
    index = {b: i for i, b in enumerate(palette)}
    layer0 = []
    for x in range(LX):
        for y in range(LY):
            for z in range(LZ):
                b = G.get(x, y, z)
                layer0.append(-1 if b is None else index[b])
    tmap = {"byte": BYTE, "int": INT, "string": STRING}

    def state_tag(name, k, v):
        t = types.get(name, {}).get(k)
        if t is None:
            t = "string" if isinstance(v, str) else "int"
        return Tag(tmap[t], v)

    root = {
        "format_version": 1,
        "size": Tag(LIST, [LX, LY, LZ], INT),
        "structure": {
            "block_indices": Tag(LIST, [Tag(LIST, layer0, INT), Tag(LIST, [-1] * len(layer0), INT)], LIST),
            "entities": Tag(LIST, [], COMPOUND),
            "palette": {"default": {
                "block_palette": Tag(LIST, [
                    {"name": n, "states": {k: state_tag(n, k, v) for k, v in st}, "version": BLOCK_VERSION}
                    for n, st in palette], COMPOUND),
                "block_position_data": {},
            }},
        },
        "structure_world_origin": Tag(LIST, [0, 0, 0], INT),
    }
    data = nbt_le.dumps(root)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)
    # self-check: re-read and compare
    back = nbt_le.loads(data)
    assert back["size"] == [LX, LY, LZ]
    assert back["structure"]["block_indices"][0] == layer0
    assert len(back["structure"]["block_palette"] if "block_palette" in back["structure"] else
               back["structure"]["palette"]["default"]["block_palette"]) == len(palette)
    return palette, layer0


def write_maps(path):
    sym = {
        "light_gray_concrete": "#", "gray_concrete": "%", "birch_planks": ".", "smooth_stone": ",",
        "black_concrete": "B", "red_terracotta": "r", "andesite_wall": "=", "iron_bars": ":", "redstone_lamp": "L",
        "redstone_wire": "~", "lever": "/", "ladder": "H", "iron_door": "D", "white_concrete": "w",
        "glass_pane": "g", "spruce_trapdoor": "T", "iron_block": "I", "green_concrete": "A",
        "light_gray_concrete_slab": "-", "gray_concrete_slab": "_", "stone_button": "o", "air": " ",
    }

    def ch(b):
        if b is None:
            return " "
        return sym.get(b[0][10:], "*")

    lines = ["KMS BISMARCK - BLUEPRINT MAPS (generated by source/generate_ship.py)",
             "Local frame: X right = toward the bow (0..125), Z down = port(0) -> starboard(18), Y up (0 = keel).",
             "Legend: # light-grey steel  % dark-grey  . teak deck  , steel deck  B black  r red anti-fouling",
             "        = gun barrel / mast / pole  : railing  L lamp  ~ redstone  / lever  H ladder  D iron door",
             "        w white bulkhead  g window  T hatch  I machinery  A aircraft  - _ slabs  o button  * other",
             ""]

    ruler = "".join(str((x // 10) % 10) if x % 10 == 0 else " " for x in range(LX))
    lines += ["TOP VIEW (highest block in each column)", "     " + ruler]
    for z in range(LZ):
        row = ""
        for x in range(LX):
            c = " "
            for y in range(LY - 1, -1, -1):
                b = G.get(x, y, z)
                if b is not None and b != AIR:
                    c = ch(b)
                    break
            row += c
        lines.append(f"z{z:02d}  {row}")
    lines += ["", "PROFILE (looking from starboard, nearest non-air block)", "     " + ruler]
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
    for title, y in (("LOWER DECK PLAN y=2 (machinery)", 2), ("MIDDLE DECK PLAN y=6 (accommodation)", 6),
                     ("LEVEL 1 PLAN y=9 (deckhouse / command room)", 9), ("LEVEL 2 / BOAT DECK y=13", 13),
                     ("BRIDGE LEVEL y=17", 17)):
        lines += ["", title, "     " + ruler]
        for z in range(LZ):
            lines.append(f"z{z:02d}  " + "".join(ch(G.get(x, y, z)) for x in range(LX)))
    lines += ["", "CONTROL & LABEL POSITIONS (local x, y, z; world = ship origin + local; signs are written by the script)"]
    for sg in sorted(SIGNS, key=lambda t: (t["y"], t["x"], t["z"])):
        lines.append(f"  sign ({sg['x']:3d},{sg['y']:3d},{sg['z']:3d})  " + sg["text"].replace("\n", " / "))
    for nb in NOTEBLOCKS:
        bt = nb["button"]
        lines.append(f"  alarm note block ({nb['x']},{nb['y']},{nb['z']}) on {nb['under']}, button ({bt['x']},{bt['y']},{bt['z']})")
    r = CONTROLS["radar"]
    lines.append(f"  radar lever {tuple(r['lever'])}, display centre {tuple(r['centre'])}, sweep ring {[tuple(c) for c in r['ring']]}")
    with open(path, "w") as f:
        f.write("\n".join(lines) + "\n")


def build():
    build_hull()
    railings()
    build_forecastle_fittings()
    main_turret(102, deck_y(102) + 1, +1)    # Anton
    main_turret(94, deck_y(94) + 3, +1)      # Bruno (superfiring)
    main_turret(33, deck_y(33) + 3, -1)      # Caesar (superfiring)
    main_turret(25, deck_y(25) + 1, -1)      # Dora
    build_forward_superstructure()
    build_funnel_and_hangar()
    build_aft_superstructure()
    for x, fwd in ((84, +1), (66, +1), (40, -1)):    # 15 cm twin turrets, 3 per side
        sec_turret(x, 2, fwd, 9)
        sec_turret(x, 16, fwd, 9)
    interior()
    ladders_and_hatches()
    redstone()
    connect_pass()


def main():
    db = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "source", "data", "block_schema_1.26.60.json")
    build()
    bp = os.path.join(ROOT, "behavior_pack")
    palette, layer0 = export_structure(os.path.join(bp, "structures", "bismarck", "kms_bismarck.mcstructure"), db)
    data = {
        "size": [LX, LY, LZ],
        "waterTop": WATER_TOP,
        "signs": SIGNS,
        "noteblocks": NOTEBLOCKS,
        "radar": CONTROLS["radar"],
    }
    with open(os.path.join(bp, "scripts", "ship_data.js"), "w") as f:
        f.write("// Generated by source/generate_ship.py - do not edit by hand.\n")
        f.write("export const SHIP = " + json.dumps(data, indent=1) + ";\n")
    write_maps(os.path.join(ROOT, "documentation", "BLUEPRINT_MAPS.txt"))
    solid = sum(1 for i in layer0 if i > 0)
    print(f"structure {LX}x{LY}x{LZ}, palette {len(palette)}, ship blocks {solid}, "
          f"signs {len(SIGNS)}, noteblocks {len(NOTEBLOCKS)}")


if __name__ == "__main__":
    main()
