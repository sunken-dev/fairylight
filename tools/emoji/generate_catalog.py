#!/usr/bin/env python3
"""Writes the emoji picker's catalog, app/src/main/assets/emoji/catalog.tsv.

The emojis, their order and groups come from Unicode's emoji-test.txt; names and search keywords
in English and German from the CLDR annotations. Both are under the Unicode License v3, whose text
ships next to the catalog (LICENSE-unicode.txt). Run from the repository root:

    python3 tools/emoji/generate_catalog.py

One line per emoji, tab-separated:
group index, emoji, its skin tone variants (space-separated), English name, German name, keywords
(English and German, lower case, "|"-separated).
"""
import json
import pathlib
import urllib.request

EMOJI_VERSION = "18.0.0"
CLDR_VERSION = "49.0.0"
EMOJI_TEST = f"https://www.unicode.org/Public/{EMOJI_VERSION}/emoji/emoji-test.txt"
CLDR = f"https://raw.githubusercontent.com/unicode-org/cldr-json/{CLDR_VERSION}/cldr-json/{{package}}/{{kind}}/{{lang}}/annotations.json"
LICENSE = "https://www.unicode.org/license.txt"
GROUPS = ["Smileys & Emotion", "People & Body", "Animals & Nature", "Food & Drink", "Travel & Places", "Activities", "Objects", "Symbols", "Flags"]
SKIN_TONES = {chr(c) for c in range(0x1F3FB, 0x1F400)}
PRESENTATION_SELECTOR = chr(0xFE0F)
TAB = chr(9)
OUT = pathlib.Path("app/src/main/assets/emoji")
# Words people search for that CLDR does not list, by emoji.
EXTRA_KEYWORDS = {"❤️": ["liebe"]}


def fetch(url):
    with urllib.request.urlopen(url) as response:
        return response.read().decode("utf-8")


def key(emoji):
    """CLDR names emojis without the emoji presentation selector."""
    return emoji.replace(PRESENTATION_SELECTOR, "")


def annotations(lang):
    found = {}
    for package, kind in [("cldr-annotations-full", "annotations"), ("cldr-annotations-derived-full", "annotationsDerived")]:
        data = json.loads(fetch(CLDR.format(package=package, kind=kind, lang=lang)))
        for emoji, value in data[kind]["annotations"].items():
            found.setdefault(key(emoji), value)
    return found


def clean(text):
    return " ".join(text.replace("|", " ").split())


def main():
    names = {"en": annotations("en"), "de": annotations("de")}
    entries = []
    by_key = {}
    group = None
    for line in fetch(EMOJI_TEST).splitlines():
        if line.startswith("# group: "):
            group = line[len("# group: "):]
            continue
        if not line or line.startswith("#") or "; fully-qualified" not in line or group not in GROUPS:
            continue
        codes, comment = line.split(";", 1)
        emoji = "".join(chr(int(c, 16)) for c in codes.split())
        # "# 😀 E1.0 grinning face": the emoji, its version, then the name.
        english = comment.split("#", 1)[1].strip().split(" ", 2)[2].strip()
        tones = {c for c in emoji if c in SKIN_TONES}
        if tones:
            base = by_key.get(key("".join(c for c in emoji if c not in SKIN_TONES)))
            if base is not None and len(tones) == 1:
                base["variants"].append(emoji)
            continue
        entry = {"group": GROUPS.index(group), "emoji": emoji, "variants": [], "en": english}
        entries.append(entry)
        by_key[key(emoji)] = entry

    missing = 0
    with open(OUT / "catalog.tsv", "w", encoding="utf-8") as out:
        for entry in entries:
            found = {lang: names[lang].get(key(entry["emoji"]), {}) for lang in names}
            if not found["de"]:
                missing += 1
            en_name = clean((found["en"].get("tts") or [entry["en"]])[0])
            de_name = clean((found["de"].get("tts") or [en_name])[0])
            words = []
            for value in (en_name, de_name, *found["en"].get("default", []), *found["de"].get("default", []), *EXTRA_KEYWORDS.get(entry["emoji"], [])):
                word = clean(value).lower()
                if word and word not in words:
                    words.append(word)
            out.write(TAB.join([str(entry["group"]), entry["emoji"], " ".join(entry["variants"]), en_name, de_name, "|".join(words)]) + "\n")
    (OUT / "LICENSE-unicode.txt").write_text(fetch(LICENSE), encoding="utf-8")
    print(f"{len(entries)} emojis, {missing} without German keywords")


if __name__ == "__main__":
    main()
