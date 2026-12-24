# =====================================================================
#  ערכת הדפסה לגוף v3: קודם חלקי ניסיון קטנים ומד התאמה, אחר כך הגוף המלא.
#  הרצה:  python3 case_v3_kit.py [תיקיית פלט]     (או blender -b -P case_v3_kit.py)
#  פלט:
#    test/   - test_plate.3mf + STL לכל חלק ניסיון: מושב המסך, לוחית עם התושבות, תפס בשלוש עוצמות, מד. להדפיס ראשון
#    antennas/ - שבלונות לאנטנות והגבהות
#    model/  - המודל המורכב: כל חלק בשם שלו ובמקום שלו (STL), וקובץ GLB אחד
#    alt/    - גב בלי תמיכות (שיפוע 45°)
#  המגש המלא עצמו נבנה ב-qin_f22_pro_case_v3.py עם V3_A1MINI=1.
#
#  מד ההתאמה (בלי סרגל): 16 פתחים ממוספרים. מכניסים את מגירת הסים המקורית ומוצאים את הפתח הקטן ביותר
#  שהיא נכנסת בו: 1-4 אורך, 5-8 גובה. 9-12 מניחים על העדשה, 13-16 על הפנס.
# =====================================================================
import json
import os
import sys

os.environ["V3_A1MINI"] = "1"
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy
from mathutils import Matrix
import qin_f22_pro_case_v3 as C

CLIP_GRABS = (0.2, 0.3, 0.4)    # תפסי הניסיון 1, 2, 3
GAUGE_T = C.WALL            # עובי הדופן, כדי שההרגשה תהיה כמו בגוף
GAUGE_SIM_L = (14.2, 14.7, 15.2, 15.7)
GAUGE_SIM_H = (2.2, 2.6, 3.0, 3.4)
GAUGE_CAM = (8.2, 8.7, 9.2, 9.7)
GAUGE_FLASH = (4.0, 4.5, 5.0, 5.5)


def build_gauge():
    w, l = 88.0, 58.0
    g = C.rr_prism("gauge", w, l, 3.0, 0, GAUGE_T)
    cut, step = [], 21.0
    xs = [-31.5 + step * i for i in range(4)]
    rows = [
        (21.5, [(a, 4.5) for a in GAUGE_SIM_L]),
        (9.5, [(18.0, h) for h in GAUGE_SIM_H]),
        (-6.0, [(d, d) for d in GAUGE_CAM]),
        (-21.0, [(d, d) for d in GAUGE_FLASH]),
    ]
    n = 0
    for y, sizes in rows:
        for x, (a, b) in zip(xs, sizes):
            n += 1
            cut.append(C.rr_prism(f"hole{n}", a, b, min(a, b) / 2, -1, GAUGE_T + 1, loc=(x, y, 0)))
            t = C.text_mesh(str(n), 4.6, GAUGE_T, 0.4, C.FONT_TEXT, name=f"num{n}")
            t.location.x = x if a > b else x + a / 2 + 3.6
            t.location.y = y - b / 2 - 3.4 if a > b else y
            cut.append(t)
    C.boolean(g, cut, "DIFFERENCE")
    C.clean_degenerate(g)
    return g


CARD_T = 0.8                # שבלונת האנטנות
CARD_IN = 2.2               # מרווח מהדופן: העיגול הפנימי של הגב (2.0) ועוד קצת
TONGUE = (21.2, 42.6)       # רוחב הלשון וסופה (ft): היריעה השחורה של הגב המקורי מתלבשת סביבה


def card(name, ft0, ft1, cuts, adds=()):
    """כרטיס דק ששוכב בתוך הגב, חתוך לקו הפנימי של הגב."""
    w, l = C.IN_W - 2 * CARD_IN, C.IN_L - 2 * CARD_IN
    o = C.rr_prism(name, w, l, C.IN_R - CARD_IN, C.BACK, C.BACK + CARD_T)
    y0, y1 = C.from_top(ft1), C.from_top(ft0)
    C.boolean(o, [C.rr_prism("keep", 80, y1 - y0, 0.01, -5, 20, loc=(0, (y0 + y1) / 2, 0))], "INTERSECT")
    if adds:
        C.boolean(o, list(adds), "UNION")
    C.boolean(o, cuts, "DIFFERENCE")
    C.clean_degenerate(o)
    o.name = o.data.name = name
    return o


def box(x0, x1, t0, t1, r=0.4, z0=-3, z1=9):
    return C.rr_prism("box", x1 - x0, t1 - t0, r, z0, z1, loc=((x0 + x1) / 2, C.from_top((t0 + t1) / 2), 0))


def nib(x, t, dx, dt, h=1.0):
    """חץ קטן בשפת השבלונה: בסיס ב-(x, t), חוד בכיוון (dx, dt). מצביע על מגע."""
    y = C.from_top(t)
    a, b = (dx, -dt), (dt, dx)      # כיוון, וניצב
    pts = [(x - a[0] * .5 - b[0] * h, y - a[1] * .5 - b[1] * h), (x - a[0] * .5 + b[0] * h, y - a[1] * .5 + b[1] * h),
           (x + a[0] * 2.2, y + a[1] * 2.2)]
    area = sum(p[0] * q[1] - q[0] * p[1] for p, q in zip(pts, pts[1:] + pts[:1]))
    return C.poly_prism("nib", pts if area > 0 else pts[::-1], C.BACK, C.BACK + CARD_T)


def label(txt, x, t, size=4.6):
    o = C.text_mesh(txt, size, C.BACK + CARD_T, 0.4, C.FONT_TEXT, name="lab" + txt)
    o.location.x, o.location.y = x, C.from_top(t)
    return o


def build_antenna_cards():
    A = C.ANTENNAS
    tw, tb = TONGUE
    z0, z1 = C.BACK, C.BACK + CARD_T
    corner_x, corner_t = A[1]["x"][1] + 0.3, A[1]["ft"][1] + 0.3
    pins = [C.rr_prism("pin", d - 0.5, d - 0.5, d / 2 - 0.25, C.BACK - 1.0, z0 + 0.1, loc=(C.REAR_CAM["x"], cy, 0))
            for _, cy, d in C.REAR_HOLES]
    tongue = C.rr_prism("tongue", tw, tb - 19.0, tw / 2, z0, z1, loc=(0, C.from_top((tb + 19.0) / 2), 0))
    tongue_top = box(-tw / 2, tw / 2, 19.0, 30.0, 0.1, z0, z1)
    a3 = A[3]
    top = card("antenna_card_top", 0, 20.6, [
        box(-40, corner_x, -5, corner_t), box(-corner_x, 40, -5, corner_t),
        box(a3["x"][0], a3["x"][1], a3["ft"][0] - 0.2, a3["ft"][1] + 0.2),
        label("3", 0, 6.4), label("1", corner_x + 2.9, 6.4), label("2", -corner_x - 2.9, 6.4),
    ], [tongue, tongue_top] + pins)
    n = [nib(corner_x, 9.85, -1, 0), nib(-corner_x, 10.0, 1, 0), nib(9.35, a3["ft"][1] + 0.2, 0, -1, 0.8)]
    C.boolean(top, n, "UNION")
    C.clean_degenerate(top)
    x4 = A[4]["x"][1] + 1.5
    bar = 131.5
    bot = card("antenna_card_bottom", 119.5, 160, [box(-40, x4, bar, 160), label("4", -10, 125.5), label("5", 10, 123.4)])
    n = [nib(x, bar, 0, 1, 0.8) for x in (-21.7, -14.8, 4.0)] + [nib(x4, t, -1, 0, 0.8) for t in (137.9, 141.8)]
    C.boolean(bot, n, "UNION")
    C.clean_degenerate(bot)
    return top, bot


def build_lifts():
    """הגבהות להדבקה מתחת לאנטנה שלא מגיעה למגע: 0.4 ו-0.8."""
    out = []
    for t in (0.4, 0.8):
        for k, (w, l) in {"corner_a": (9.0, 13.0), "corner_b": (9.0, 13.0), "strip": (8.0, 4.4), "bottom": (14.0, 6.0)}.items():
            o = C.rr_prism(f"lift_{k}_{int(t * 10)}", w, l, 1.0, 0, t)
            out.append(o)
    return out


def build_screw_coupon():
    """איזה חור מתאים לבורג המקורי: 1-6 = 1.1 עד 1.6. בעומק של העמוד."""
    t = C.BOSS["h"] + C.PLATE_T - C.BOSS["floor"]
    o = C.rr_prism("screw_coupon", 42.0, 9.0, 1.0, 0, t)
    cut = []
    for i in range(6):
        d, x = 1.1 + 0.1 * i, -17.5 + 7 * i
        cut.append(C.rr_prism("h", d, d, d / 2, -1, t + 1, loc=(x, 2.0, 0)))
        n = C.text_mesh(str(i + 1), 3.8, t, 0.4, C.FONT_TEXT, name=f"n{i}")
        n.location.x, n.location.y = x, -2.0
        cut.append(n)
    C.boolean(o, cut, "DIFFERENCE")
    C.clean_degenerate(o)
    return o


def crop(obj, name, x=(-40, 40), t=(-5, 160), z=(-5, 20), marks=0):
    """חותך חלק אמיתי לחלק ניסיון. t = מ"מ מהקצה העליון. marks = כמה חריצים בשפה (המספר של התפס)."""
    c = obj.copy()
    c.data = obj.data.copy()
    bpy.context.scene.collection.objects.link(c)
    C.boolean(c, [C.slab("crop", x[0], x[1], C.from_top(t[1]), C.from_top(t[0]), *z)], "INTERSECT")
    if marks:
        C.boolean(c, [C.slab(f"m{i}", x[1] - 0.8, x[1] + 1, C.from_top(t[0] + 3 + 2.4 * i), C.from_top(t[0] + 2 + 2.4 * i), -5, 20)
                      for i in range(marks)], "DIFFERENCE")
    C.clean_degenerate(c)
    c.name = name
    return c


def build_assembly():
    parts = dict(back_housing=C.build_back_housing(), front_housing=C.build_front_housing())
    caps = C.build_keys_in_place()
    bpy.context.view_layer.update()
    keymat, legends, loose, _ = C.build_keymat(caps)
    parts["keymat"], parts["keymat_legends"] = keymat, legends
    bpy.context.view_layer.update()
    for o in loose:
        C.bake(o)
        parts[o.name.split(".")[0]] = o
    for n, o in parts.items():
        o.name = o.data.name = n
        C.clean_degenerate(o)
    return parts


def main(out):
    for d in ("test", "antennas", "model", "alt"):
        os.makedirs(os.path.join(out, d), exist_ok=True)
    C.clear_scene()
    rep = {}
    parts = build_assembly()
    for n, o in parts.items():
        rep["model/" + n] = C.check_mesh(o)
        C.export_stl(o, os.path.join(out, "model", n + ".stl"))
    for o in bpy.context.scene.objects:
        o.select_set(o in list(parts.values()))
    bpy.ops.export_scene.gltf(filepath=os.path.join(out, "model", "case-v3-assembled.glb"), use_selection=True)

    cards = build_antenna_cards()
    for o in cards:
        rep["model/" + o.name] = C.check_mesh(o)
        C.export_stl(o, os.path.join(out, "model", o.name + ".stl"))

    def plate(folder, items):
        rep[folder + "_layout"] = C.a1_plate(items)
        for n, o, *_ in items:
            rep[f"{folder}/{n}"] = dict(C.check_mesh(o), islands=C.count_islands(o))
            C.export_stl(o, os.path.join(out, folder, n + ".stl"))
        C.write_3mf(os.path.join(out, folder, f"{folder}_plate.3mf"), [(n, o, None) for n, o, *_ in items])

    # חלקי ניסיון, חתוכים מהחלקים האמיתיים (חוץ מהמד ומפס הברגים)
    front = parts["front_housing"]
    test = [("test1_screen_seat", crop(front, "test1_screen_seat", t=(-5, 89.6), z=(C.SEAM_Z, 20)), True, 0, []),
            ("test2_board_plate", crop(front, "test2_board_plate", x=(-26.9, 26.9), t=(8.6, 62.0), z=(-5, C.PLATE_Z1)), True, 0, []),
            ("gauge", build_gauge(), False, 1, []), ("screw_coupon", build_screw_coupon(), False, 1, [])]
    for i, g in enumerate(CLIP_GRABS):
        same = g == C.CLIP["grab"]
        f = front if same else C.build_front_housing(g)
        b = parts["back_housing"] if same else C.build_back_housing(g)
        box_ = dict(x=(-40, -15.8), t=(49.0, 75.0), marks=i + 1)
        test += [(f"test3_clip{i + 1}_front", crop(f, f"test3_clip{i + 1}_front", **box_), True, 2, []),
                 (f"test3_clip{i + 1}_back", crop(b, f"test3_clip{i + 1}_back", **box_), True, 2, [])]
    plate("test", test)
    plate("antennas", [(cards[0].name, cards[0], True, 0, []), (cards[1].name, cards[1], True, 0, [])]
          + [(o.name, o, False, 1, []) for o in build_lifts()])

    # חלופות
    alt = []
    C.BACK_FLAT = True
    alt.append(("back_housing_no_support", C.build_back_housing(), False))
    C.BACK_FLAT = False
    for n, o, flip in alt:
        if flip:
            o.matrix_world = Matrix.Rotation(3.141592653589793, 4, "Y") @ o.matrix_world
        C.bake(o)
        mn, _ = C.bbox(o)
        o.data.transform(Matrix.Translation((0, 0, -mn[2])))
        rep["alt/" + n] = C.check_mesh(o)
        C.export_stl(o, os.path.join(out, "alt", n + ".stl"))
    rep["gauge"] = dict(sim_l=GAUGE_SIM_L, sim_h=GAUGE_SIM_H, cam=GAUGE_CAM, flash=GAUGE_FLASH)
    rep["ok"] = all(v["ok"] for v in rep.values() if isinstance(v, dict) and "ok" in v)
    with open(os.path.join(out, "report_kit.json"), "w", encoding="utf-8") as f:
        json.dump(rep, f, ensure_ascii=False, indent=2)
    for k, v in rep.items():
        print("KIT", k, v if not (isinstance(v, dict) and "ok" in v) else (v["ok"], v["size_mm"], v.get("islands")))


if __name__ == "__main__":
    a = [x for x in sys.argv[1:] if not x.startswith("-") and not x.endswith(".py")]
    main(os.path.abspath(a[-1]) if a else os.path.join(C.HERE, "out", "kit"))
