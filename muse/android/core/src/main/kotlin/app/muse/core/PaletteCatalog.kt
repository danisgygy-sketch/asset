package app.muse.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Built-in colour collections, grouped. All made for Muse (hand-picked or computed here), so no licence to carry.
 * Built-in palettes have "builtin:" ids and cannot be edited; copy one to change it.
 */
private fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

private fun pal(group: String, name: String, hex: String) = Palette("builtin:${slug(group)}-${slug(name)}", name, hex.trim().split(Regex("\\s+")).map { "#FF${it.uppercase()}" })

/** #FFRRGGBB from hue (degrees), saturation and lightness (0..1). */
fun hsl(h: Float, s: Float, l: Float): String {
    val c = (1 - abs(2 * l - 1)) * s
    val x = c * (1 - abs((h / 60f) % 2 - 1))
    val m = l - c / 2
    val (r, g, b) = when ((((h % 360) + 360) % 360 / 60).toInt()) {
        0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
    }
    fun v(f: Float) = ((f + m) * 255).roundToInt().coerceIn(0, 255)
    return "#FF%02X%02X%02X".format(v(r), v(g), v(b))
}

private val HUES = listOf("Red" to 0f, "Orange" to 28f, "Amber" to 42f, "Yellow" to 54f, "Lime" to 80f, "Green" to 130f, "Teal" to 172f,
    "Cyan" to 190f, "Blue" to 215f, "Indigo" to 238f, "Violet" to 268f, "Magenta" to 300f, "Pink" to 335f, "Brown" to 25f)

private fun computed(group: String, name: String, colors: List<String>) = Palette("builtin:${slug(group)}-${slug(name)}", name, colors)

val PALETTE_GROUPS: List<Pair<String, List<Palette>>> = listOf(
    "Basics" to listOf(
        computed("Basics", "Greys", (0..15).map { hsl(0f, 0f, it / 15f) }),
        computed("Basics", "Warm greys", (0..11).map { hsl(30f, 0.12f, 0.05f + it * 0.085f) }),
        computed("Basics", "Cool greys", (0..11).map { hsl(215f, 0.14f, 0.05f + it * 0.085f) }),
        computed("Basics", "Spectrum", (0 until 36).map { hsl(it * 10f, 0.85f, 0.5f) }),
        computed("Basics", "Spectrum light", (0 until 36).map { hsl(it * 10f, 0.8f, 0.78f) }),
        computed("Basics", "Spectrum dark", (0 until 36).map { hsl(it * 10f, 0.75f, 0.28f) }),
        computed("Basics", "Spectrum muted", (0 until 36).map { hsl(it * 10f, 0.35f, 0.55f) }),
    ),
    // every hue from near-white to near-black, for shading one colour
    "Ramps" to HUES.map { (n, h) -> computed("Ramps", n, (0..10).map { i -> hsl(h, if (n == "Brown") 0.45f else 0.8f - abs(i - 5) * 0.04f, 0.95f - i * 0.085f) }) },
    "Skin & hair" to listOf(
        pal("Skin & hair", "Skin light", "FFF1E6 FDE3D0 F9D5BE F5C7A9 F1B99A EBAE8C E3A07C D9916D CE8462 C2775A"),
        pal("Skin & hair", "Skin medium", "E0AC80 D49A6A C68A5E B97B52 AA6C47 9C5F3D 8E5435 7F4A2F 70412A 613826"),
        pal("Skin & hair", "Skin deep", "8D5A3B 7C4E33 6B432C 5C3A27 4F3222 432B1E 39251A 2F1F16 271A13 1F1510"),
        pal("Skin & hair", "Skin shading", "F6C9B4 EFA98F E58B78 D97066 C0565A 9E4450 7A3646 5A2A3C F7D9C4 FFB8A8"),
        pal("Skin & hair", "Blush & lips", "F7B7B0 F29B98 E8807F D9646A C84D58 B03A4A 932E40 FF9EAA E57373 C2185B"),
        pal("Skin & hair", "Hair natural", "F3E0A8 E6C77A D4A95A B98A45 9A6B34 7B5228 5E3D1F 45301A 33241A 1E1714 0F0D0C"),
        pal("Skin & hair", "Hair red & grey", "E8A06A D47A43 B85A2C 96421F 7A3318 F2F2F2 D6D6D6 B0B0B0 8A8A8A 5E5E5E"),
        pal("Skin & hair", "Hair fantasy", "FF8FC8 E85BB0 B486F0 7C5CE0 6FB7FF 3D8BFF 5EE0C8 2DBE9A FFE36E A6E85B"),
        pal("Skin & hair", "Eyes", "6B4226 8B5A2B A0743B 7A8B4A 4E7D4E 3F7F8C 3A6EA5 5C8FD6 8AA7C2 7D7D8F 2E2A26 C68B3E"),
    ),
    "Nature" to listOf(
        pal("Nature", "Forest", "0F2A1D 1B4332 2D6A4F 40916C 52B788 74C69D 95D5B2 B7E4C7 5C4033 8B6B4A A3B18A 3A5A40"),
        pal("Nature", "Ocean", "03045E 023E8A 0077B6 0096C7 00B4D8 48CAE4 90E0EF ADE8F4 CAF0F8 E8F9FC 006D77 83C5BE"),
        pal("Nature", "Sky", "0B1D51 1E3A8A 2563EB 3B82F6 60A5FA 93C5FD BFDBFE E0F2FE FDE68A FCA5A5 F9A8D4 FFFFFF"),
        pal("Nature", "Sunset", "2B1B3D 4B2C5E 7A3B69 B5446E E0606E F2845C F8A65D FBC67A FDE2A4 FFF1D6 1F1A3A 3E2C55"),
        pal("Nature", "Desert", "F4E1C1 EDCFA2 E3B983 D6A065 C78850 B07040 925737 744430 5A3628 D8C3A5 A68A64 6B5B4B"),
        pal("Nature", "Spring", "F7FFF7 D8F3DC B7E4C7 FFE5EC FFC2D1 FFB3C6 FF8FAB FFF3B0 FFD670 C1E1C1 A0C4FF BDB2FF"),
        pal("Nature", "Summer", "FFBE0B FB5607 FF006E 8338EC 3A86FF 06D6A0 FFD166 EF476F 118AB2 073B4C F8F9FA 26C485"),
        pal("Nature", "Autumn", "FFE8A3 F6BD60 F28C28 E85D04 DC2F02 9D0208 6A040F 370617 7F5539 A68A64 656D4A 414833"),
        pal("Nature", "Winter", "FFFFFF F0F4F8 D9E2EC BCCCDC 9FB3C8 829AB1 627D98 486581 334E68 243B53 102A43 B3E5FC"),
        pal("Nature", "Flowers", "FF4D6D FF758F FF8FA3 FFB3C1 C9184A F9C74F F8961E 9B5DE5 F15BB5 FEE440 00BBF9 00F5D4"),
        pal("Nature", "Earth", "3E2723 4E342E 5D4037 6D4C41 795548 8D6E63 A1887F BCAAA4 556B2F 6B8E23 8F9779 C2B280"),
        pal("Nature", "Stone & rock", "2F3133 45484B 5C6064 74797D 8D9297 A7ACB0 C1C5C8 DBDEE0 6E6258 8A7C70 A69888 C2B6A6"),
        pal("Nature", "Night", "000814 001D3D 003566 14213D 1B263B 2A2A72 3C1874 5A189A FFC300 FFD60A E0E1DD 778DA9"),
    ),
    "Moods" to listOf(
        pal("Moods", "Pastel", "FFADAD FFD6A5 FDFFB6 CAFFBF 9BF6FF A0C4FF BDB2FF FFC6FF FFFFFC F1C0E8 CFBAF0 B9FBC0"),
        pal("Moods", "Neon", "FF00FF FF0080 FF2A2A FF8000 FFFF00 80FF00 00FF80 00FFFF 0080FF 8000FF 0D0221 F9F871"),
        pal("Moods", "Vintage", "F2E8CF D9C5A0 BC9C6D A47148 7F5539 6B705C A5A58D B7B7A4 CB997E DDBEA9 FFE8D6 3F4238"),
        pal("Moods", "Retro", "E63946 F1FAEE A8DADC 457B9D 1D3557 F4A261 E9C46A 2A9D8F 264653 E76F51 FFB703 8ECAE6"),
        pal("Moods", "Candy", "FF99C8 FCF6BD D0F4DE A9DEF9 E4C1F9 FF6F91 FFC75F F9F871 C34A36 FF9671 845EC2 00C9A7"),
        pal("Moods", "Noir", "000000 0B0B0B 161616 212121 2C2C2C 3A3A3A 525252 6B6B6B 8F8F8F B5B5B5 D90429 EDF2F4"),
        pal("Moods", "Muted", "6D6875 B5838D E5989B FFB4A2 FFCDB2 84A59D 9DB4C0 C2DFE3 5C6B73 A3A380 D6CE93 EFEBCE"),
        pal("Moods", "Cyberpunk", "0D0221 261447 3B1C6B 6C2BD9 A12BD9 FF2E97 FF6B6B FFB86B FCEE0A 00F0FF 2DE2E6 F6019D"),
        pal("Moods", "Royal", "1A1423 372549 5A3D7A 7B2CBF 9D4EDD C77DFF E0AAFF D4AF37 B8860B 8B0000 F5F5DC 0B3D91"),
        pal("Moods", "Cozy", "582F0E 7F4F24 936639 A68A64 B6AD90 C2C5AA A4AC86 656D4A 414833 333D29 FFE6A7 BB9457"),
        pal("Moods", "Fresh", "E9FFF9 B5F2EA 7AE7C7 4CC9A0 23A485 FFF8E1 FFE082 FFB74D 81D4FA 4FC3F7 F48FB1 FFFFFF"),
        pal("Moods", "Horror", "0A0908 22333B 2F1B25 4A1C1C 6A040F 9D0208 D00000 5C5C3D 8A8A5C 3D3D29 E0E0C8 1B1B1B"),
    ),
    "Art" to listOf(
        pal("Art", "Watercolor pigments", "E9C46A F4A300 E86A17 D7263D A4161A C71585 6A0DAD 3F2B96 1D3A8A 0F5EA8 2C7DA0 007F5F 2E8B57 6B8E23 8B6C42 5C4033 3B2F2F 2F2F2F"),
        pal("Art", "Oil pigments", "FFF8E7 F5D547 E3A21A D9531E C0392B 8E1B1B 5C1A1B 7B3F00 A0522D CD853F 4A5D23 1E4D2B 1B3B6F 2C3E91 101820 F2EFE6"),
        pal("Art", "Manga greys", "FFFFFF EDEDED DBDBDB C8C8C8 B3B3B3 9E9E9E 888888 717171 5A5A5A 434343 2B2B2B 000000"),
        pal("Art", "Gold", "FFF4C2 FFE58A F7D154 E8B923 D4A017 B8860B 9A7209 7A5A07 5C4305 3E2D03"),
        pal("Art", "Silver", "FFFFFF F2F4F7 DDE1E6 C4CAD2 A9B1BC 8D96A3 727C8A 576171 3E4757 262E3C"),
        pal("Art", "Copper & bronze", "FBD5B5 F2B48A E59866 D27D46 B8652F 9C5221 7F4119 63321A CD7F32 A97142"),
        pal("Art", "Fire & glow", "FFFFFF FFF6C2 FFE66B FFC300 FF9500 FF5E00 E62E00 B30000 7A0000 3D0000"),
        pal("Art", "Ice & magic", "FFFFFF E0FFFF B2F7FF 7DE7FF 4CC9F0 4895EF 4361EE 3F37C9 3A0CA3 7209B7 B5179E F72585"),
        pal("Art", "Comic flat", "000000 FFFFFF ED1C24 FFF200 00A2E8 22B14C FF7F27 A349A4 FFAEC9 B97A57 C3C3C3 3F48CC"),
        pal("Art", "Pixel 16", "121019 3B1F4A 8A2E4F D9574A F29E4C F7E07E 9BD35A 3E9E5C 1F5E63 233A6B 3D6FD1 6EC3F2 B8F1F0 F7F3EA 9AA3B5 4C5468"),
    ),
    "Design" to listOf(
        pal("Design", "Brand bright", "6C5CE7 A29BFE 00B894 55EFC4 0984E3 74B9FF FDCB6E FFEAA7 E17055 FAB1A0 D63031 2D3436"),
        pal("Design", "Corporate", "0A2540 1F4E79 2E75B6 9DC3E6 DEEBF7 F2F2F2 BFBFBF 7F7F7F 404040 C00000 FFC000 70AD47"),
        pal("Design", "Soft UI", "F8F9FA E9ECEF DEE2E6 CED4DA ADB5BD 6C757D 495057 343A40 212529 7466F0 B8B0FF EDEAFF"),
        pal("Design", "Wedding", "FFFFFF FDF6F0 F8EDE3 EAD7C3 DFC5B0 C9A88E D4A5A5 B76E79 8E5E6B 5E4352 C9B79C 9E8B71"),
        pal("Design", "Kids", "FF595E FFCA3A 8AC926 1982C4 6A4C93 FF924C 52A675 4267AC F15BB5 00BBF9 FEE440 FFFFFF"),
        pal("Design", "Food", "6A994E A7C957 F2E8CF BC4749 D62828 F77F00 FCBF49 EAE2B7 7F5539 3E2723 FFFFFF FFE5B4"),
        pal("Design", "Tech", "0F172A 1E293B 334155 475569 64748B 94A3B8 E2E8F0 F8FAFC 38BDF8 22D3EE 818CF8 34D399"),
        pal("Design", "Luxury", "0B0B0B 1C1C1C 2E2E2E C9A227 E0C068 F5E6B8 FFFFFF 4A0E0E 7B1E1E 1F3A2E 2F2F4F 8C7853"),
    ),
)

val BUILTIN_PALETTES: List<Palette> = PALETTE_GROUPS.flatMap { it.second }
