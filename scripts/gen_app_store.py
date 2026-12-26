"""Makes the App Store's built-in list: app/src/main/assets/app_store (apps.tsv and icons/).

    python3 scripts/gen_app_store.py <icon pack builder> <icons made by its make.mjs>

The TV apps come from the icon pack's builder (apps.json, play.json, local.json), without what drop.json sets aside.
Only the name, package, category and colour are taken. The pictures are the icon pack's own, small, for the apps most
people have. PICKED below adds the apps with files on GitHub that F-Droid doesn't have, or has under another name.
A line is: packages, name, kind, colour, flags (p: in Google Play, g: GitHub set by hand), GitHub, x with a picture.
"""
import json, pathlib, re, shutil, sys

from PIL import Image

# Package names, name, kind, GitHub. A package that is in the lists too gets its colour and picture from there.
PICKED = [
    ("org.smarttube.stable,org.smarttube.beta,app.smarttube.fdroid", "SmartTube", "video", "yuliskov/SmartTube"),
    ("com.phlox.tvwebbrowser", "TV Bro", "tool", "truefedex/tv-bro"),
    ("com.github.damontecres.wholphin", "Wholphin", "video", "damontecres/Wholphin"),
    ("com.neilturner.aerialviews", "Aerial Views", "tool", "theothernt/AerialViews"),
    ("com.fgl27.twitch", "SmartTwitchTV", "video", "fgl27/SmartTwitchTV"),
    ("io.homeassistant.companion.android", "Home Assistant", "tool", "home-assistant/android"),
    ("nl.giejay.android.tv.immich", "Immich TV", "tool", "giejay/Immich-Android-TV"),
    ("com.biglybt.android.client", "BiglyBT", "tool", "BiglySoftware/BiglyBT-Android"),
    ("com.limelight", "Moonlight", "game", "moonlight-stream/moonlight-android"),
    ("org.jellyfin.androidtv", "Jellyfin", "video", "jellyfin/jellyfin-androidtv"),
]
PACKAGE = re.compile(r"[A-Za-z]\w*(\.\w+)+")
NOT_GOOGLE_PLAY = {"Fire TV", "Apple TV", "Comes with the TV"}
OPEN = {"F-Droid", "IzzyOnDroid"}
ICON = 144

builder, made = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
assets = pathlib.Path(__file__).parent.parent / "app/src/main/assets/app_store"
read = lambda name: json.loads((builder / name).read_text(encoding="utf-8"))
drop, kinds = read("drop.json"), read("kinds.json")

rows, seen = [], {}
for source in ("apps.json", "play.json", "local.json"):
    for app in read(source):
        packages = [p for p in app.get("packages", []) if PACKAGE.fullmatch(p)]
        if app["id"] in drop or app.get("place") in NOT_GOOGLE_PLAY or not packages or packages[0] in seen:
            continue
        # Only the first: the builder's others are look-alikes that share the drawing.
        row = {"packages": packages[0], "name": app["name"].replace("\t", " "), "color": app["colour"].lstrip("#"),
               "kind": kinds.get(app["id"], "video" if source == "local.json" else "other"),
               "flags": "" if app.get("place") in OPEN else "p", "repo": "", "id": app["id"]}
        seen[packages[0]] = row
        rows.append(row)
picked = []
for packages, name, kind, repo in PICKED:
    names = packages.split(",")
    row = next((seen[p] for p in names if p in seen), None) or {"color": "", "flags": "", "id": ""}
    if row in rows:
        rows.remove(row)
    picked.append({**row, "packages": packages, "name": name, "kind": kind, "repo": repo, "flags": row["flags"] + "g"})
rows = rows[:12] + picked + rows[12:]

shutil.rmtree(assets, ignore_errors=True)
(assets / "icons").mkdir(parents=True)
lines = []
for row in rows:
    drawn = made / row["id"] / "icon.webp" if row["id"] else None
    if drawn and drawn.exists():
        with Image.open(drawn) as image:
            image.convert("RGB").resize((ICON, ICON), Image.LANCZOS).save(assets / "icons" / f"{row['packages'].split(',')[0]}.webp", quality=80, method=6)
        row["icon"] = "x"
    lines.append("\t".join([row["packages"], row["name"], row["kind"], row["color"], row["flags"], row["repo"], row.get("icon", "")]))
(assets / "apps.tsv").write_text("\n".join(lines) + "\n", encoding="utf-8")
print(len(lines), "apps,", len(list((assets / "icons").iterdir())), "pictures")
