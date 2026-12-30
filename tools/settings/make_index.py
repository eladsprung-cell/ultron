#!/usr/bin/env python3
"""Writes ui/settings/SettingsIndex.kt: every setting that the search in Settings can find, and the page it is on.

Run it from the top folder after adding, moving or removing a setting:  python3 tools/settings/make_index.py
SettingsSearchTest fails when it was forgotten. It reads the names of the settings from the screens themselves.
"""
import pathlib, re

UI = pathlib.Path("app/src/main/java/app/ultron/assistant/ui")
root = (UI / "nav/UltronRoot.kt").read_text(encoding="utf-8")
consts = dict(re.findall(r'const val (\w+) = "([^"]+)"', root))
routes = {}
for name, screen in re.findall(r'composable\(("[^"$]+"|[\w.]+)\) \{ (?:[a-z_]+\.)*([A-Z]\w+)\(', root):
    route = name.strip('"') if name.startswith('"') else consts.get(name.split(".")[-1])
    if route: routes[screen] = route
ITEM = re.compile(r'\b(SwitchRow|SectionTitle|BigButton|LinkRow|Section)\(\s*R\.string\.(\w+)(?:,\s*(?:stringResource\()?R\.string\.(\w+))?')
main = (UI / "settings/SettingsScreen.kt").read_text(encoding="utf-8")
hints = dict(re.findall(r'LinkRow\(R\.string\.(\w+), stringResource\(R\.string\.(\w+)\)\)', main))
found, seen = [], set()
for file in sorted(UI.rglob("*.kt")):
    text = file.read_text(encoding="utf-8")
    starts = [(m.start(), m.group(1)) for m in re.finditer(r'^(?:internal )?fun (\w+Screen)\(', text, re.M)]
    for i, (at, screen) in enumerate(starts):
        route = routes.get(screen)
        # The first page is made of links, which are the titles of the other pages.
        if not route or route == "settings/main" or route.split("/")[0] in ("chat", "messages", "lists", "smart_hub"): continue
        body = text[at:starts[i + 1][0] if i + 1 < len(starts) else len(text)]
        title = re.search(r'\bPage\(R\.string\.(\w+)', body)
        if not title: continue
        page = title.group(1)
        for kind, name, note in [("Page", page, hints.get(page, ""))] + ITEM.findall(body):
            if (route, name) in seen: continue
            seen.add((route, name)); found.append((route, page, name, note if kind in ("Page", "SwitchRow", "LinkRow", "Section") else ""))
# "Privacy: Friends" and the like explain a page. The page itself comes first.
found.sort(key=lambda one: (one[2] != one[1], one[0] == "settings/privacy"))
lines = [f'    Setting("{r}", R.string.{p}, R.string.{n}{f", R.string.{o}" if o else ""}),' for r, p, n, o in found]
(UI / "settings/SettingsIndex.kt").write_text("""package app.ultron.assistant.ui.settings

import app.ultron.assistant.R

/** Made by tools/settings/make_index.py. Do not edit by hand. */
internal val SETTINGS_INDEX = listOf(
""" + "\n".join(lines) + "\n)\n", encoding="utf-8")
print(len(found), "settings on", len({r for r, *_ in found}), "pages")
