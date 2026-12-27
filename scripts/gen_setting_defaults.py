#!/usr/bin/env python3
"""Writes SettingDefaults.kt: whether each on/off setting in SharingCatalog is on until it is changed.

Settings on Your Computer shows a switch for each of them, and a setting nobody touched isn't stored anywhere. The
defaults are read from the code that reads the setting (prefs[KEY] ?: true). One that isn't written that plainly is left
out, and then the page leaves that setting out too. Run it after adding an on/off setting: python scripts/gen_setting_defaults.py
"""
import os
import re

ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "app/src/main/java/com/nuvio/tv")
OUT = os.path.join(ROOT, "core/server/computer/SettingDefaults.kt")
FIELD = re.compile(r'SharingField\("([^"]+)","([^"]+)",.*?,"b",\w+\)')

KEPT = re.compile(r'\b(\w+)\s*=\s*booleanPreferencesKey\(\s*"([^"]+)"\s*\)')
USED = re.compile(r"\[(?:\w+\.)*(\w+)\]\s*(?:\?:\s*([\w.]+)|(==)\s*true)")


def read(path):
    with open(path, encoding="utf-8") as f:
        return f.read()


def main():
    stores = {}
    constants = {}
    for folder, _, files in os.walk(ROOT):
        for name in files:
            if not name.endswith(".kt") or "sharing" in folder:
                continue
            text = read(os.path.join(folder, name))
            for name_, default in re.findall(r"const val (\w+)(?:: Boolean)? = (true|false)\b", text):
                constants.setdefault(name_, set()).add(default)
            if "PreferencesKey" in text or "] ?:" in text:
                stores[os.path.join(folder, name)] = text
    live = read(os.path.join(ROOT, "livetv/model/LiveTvModels.kt"))
    start = live.index("data class LiveTvSettings(")
    live = dict(re.findall(r"val (\w+): Boolean = (true|false)", live[start:live.index("\n)", start)]))

    def value(text):
        if text in ("true", "false"):
            return text
        name = text.rsplit(".", 1)[-1]
        if text.startswith("d."):
            return live.get(name)
        known = constants.get(name, set())
        return next(iter(known)) if len(known) == 1 else None

    # Where each key is kept, and what each of those names is read with.
    kept, used = {}, {}
    for path, text in stores.items():
        for m in KEPT.finditer(text):
            kept.setdefault(m[2], []).append((path, m[1]))
        for m in USED.finditer(text):
            used.setdefault(m[1], []).append((path, "false" if m[3] else value(m[2])))

    def defaults(key):
        for path, name in kept.get(key, []):
            here = [v for at, v in used.get(name, []) if at == path]
            # Keys kept in one file and read in the ones beside it.
            yield from here or [v for at, v in used.get(name, []) if os.path.dirname(at) == os.path.dirname(path)]

    on, off = [], []
    for owner, key in FIELD.findall(read(os.path.join(ROOT, "settings/sharing/SharingCatalog.kt"))):
        if owner.startswith("shared:"):  # Kept another way, and most of those know their own default.
            continue
        found = set(defaults(key))
        if found == {"true"}:
            on.append(f"{owner}/{key}")
        elif found == {"false"}:
            off.append(f"{owner}/{key}")

    def block(ids):
        return "\n".join(f'        "{i}",' for i in sorted(ids))

    with open(OUT, "w", encoding="utf-8") as f:
        f.write(f"""package com.nuvio.tv.core.server.computer

/** Whether each on/off setting is on until it is changed. Written by scripts/gen_setting_defaults.py: don't edit it. */
internal object SettingDefaults {{
    private val ON = setOf(
{block(on)}
    )

    private val OFF = setOf(
{block(off)}
    )

    val ids: Set<String> get() = ON + OFF

    /** Null when it isn't known for the setting with this [id]. */
    fun isOn(id: String): Boolean? = if (id in ON) true else if (id in OFF) false else null
}}
""")
    print(f"{len(on)} on, {len(off)} off")


if __name__ == "__main__":
    main()
