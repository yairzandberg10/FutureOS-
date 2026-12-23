# =====================================================================
#  ערכת הדפסה לגוף v3: קודם חלקי ניסיון קטנים ומד התאמה, אחר כך הגוף המלא.
#  הרצה:  python3 case_v3_kit.py [תיקיית פלט]     (או blender -b -P case_v3_kit.py)
#  פלט:
#    test/   - test_plate.3mf + STL לכל חלק ניסיון
#    model/  - המודל המורכב: כל חלק בשם שלו ובמקום שלו (STL), וקובץ GLB אחד
#    alt/    - מדף עם המשולש בצד השני, וגב בלי תמיכות (שיפוע 45°)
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


def crop(obj, name, y0, y1):
    c = obj.copy()
    c.data = obj.data.copy()
    bpy.context.scene.collection.objects.link(c)
    C.boolean(c, [C.rr_prism("crop", 100, y1 - y0, 0.01, -5, 20, loc=(0, (y0 + y1) / 2, 0))], "INTERSECT")
    C.clean_degenerate(c)
    c.name = name
    return c


def build_assembly():
    parts = dict(back_housing=C.build_back_housing(), front_housing=C.build_front_housing(),
                 screen_shelf=C.build_screen_tray_floor())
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
    for d in ("test", "model", "alt"):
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

    # חלקי ניסיון, חתוכים מהחלקים האמיתיים
    top = C.BODY_L / 2 + 5
    k0, k1 = C.ROW_Y[3] - C.PITCH / 2, C.ROW_Y[2] + C.PITCH / 2
    test = [
        ("test1_back_top", crop(parts["back_housing"], "test1_back_top", C.from_top(46), top), True, 0, []),
        ("test2_front_top", crop(parts["front_housing"], "test2_front_top", C.from_top(42), top), True, 0, []),
        ("test0_gauge", build_gauge(), False, 0, []),
        ("test2_shelf_top", crop(parts["screen_shelf"], "test2_shelf_top", C.from_top(42), top), True, 1, []),
        ("test3_front_keys", crop(parts["front_housing"], "test3_front_keys", k0, k1), True, 1, []),
        ("test3_keymat", crop(parts["keymat"], "test3_keymat", k0, k1), True, 1, []),
    ]
    rep["test_layout"] = C.a1_plate(test)
    for n, o, *_ in test:
        rep["test/" + n] = dict(C.check_mesh(o), islands=C.count_islands(o))
        C.export_stl(o, os.path.join(out, "test", n + ".stl"))
    C.write_3mf(os.path.join(out, "test", "test_plate.3mf"), [(n, o, None) for n, o, *_ in test])

    # חלופות
    C.CABLE_SIDE = -C.CABLE_SIDE
    alt = [("screen_shelf_hole_left", C.build_screen_tray_floor(), True)]
    C.CABLE_SIDE = -C.CABLE_SIDE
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
