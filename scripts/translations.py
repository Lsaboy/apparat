#!/usr/bin/env python3
"""Keeps the app's translations in step with values/strings.xml.

  scripts/translations.py status              how complete and how healthy each language is
  scripts/translations.py export ta > ta.txt  the strings Tamil still lacks, one numbered line each
  scripts/translations.py import ta ta.txt    merges the translated lines into values-ta/strings.xml

To add a language, or catch one up after English changes: export it, translate the lines (a
translation service or an AI model will do, then have a native speaker read them), keep each line's
number, and import. Import refuses a line whose %1$s-style arguments differ from the English, so a
bad translation can't crash the app. New languages also go in res/xml/locales_config.xml and
AppLanguage.NATIVE_NAMES.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

RES = Path(__file__).resolve().parent.parent / "app/src/main/res"
ENGLISH = RES / "values/strings.xml"
# Names, not words: the same in every language.
SKIP = {"app_name"}
PLACEHOLDER = re.compile(r"%(?:\d+\$)?[-#+0,]*\d*(?:\.\d+)?[a-zA-Z%]")


def inner(element):
    """The element's text as written in the file, with any markup and escapes left in place."""
    raw = ET.tostring(element, encoding="unicode", short_empty_elements=False)
    return re.sub(r"\s*</[^>]+>\s*$", "", re.sub(r"^<[^>]+>", "", raw, count=1))


def read(path):
    """Every string in [path] as {key: text}; a plural's forms are keyed "name#one", "name#other"."""
    strings = {}
    if not path.exists():
        return strings
    for element in ET.parse(path).getroot():
        name = element.get("name")
        if element.tag == "string":
            strings[name] = inner(element)
        elif element.tag == "plurals":
            for item in element:
                strings[f"{name}#{item.get('quantity')}"] = inner(item)
    return strings


def placeholders(text):
    return sorted(PLACEHOLDER.findall(text))


def problem(english, text):
    """Why [text] can't stand in for [english], or None."""
    if placeholders(text) != placeholders(english):
        return f"arguments {placeholders(text)} should be {placeholders(english)}"
    try:
        ET.fromstring(f"<s>{text}</s>")
    except ET.ParseError as error:
        return f"bad XML ({error})"
    if re.search(r"(?<!\\)['\"]", text):
        return "unescaped quote"
    return None


def wanted(english):
    return [key for key in english if key.split("#")[0] not in SKIP]


def language_path(language):
    return RES / f"values-{language}/strings.xml"


def languages():
    return sorted(p.name[len("values-"):] for p in RES.glob("values-??") if (p / "strings.xml").exists())


def status():
    english = read(ENGLISH)
    keys = wanted(english)
    print(f"English: {len(keys)} strings")
    healthy = True
    for language in languages():
        strings = read(language_path(language))
        missing = [k for k in keys if k not in strings]
        bad = [(k, problem(english[k], strings[k])) for k in keys if k in strings and problem(english[k], strings[k])]
        same = [k for k in keys if strings.get(k) == english[k]]
        print(f"{language}: {len(missing)} missing, {len(bad)} broken, {len(same)} same as English")
        for key, why in bad:
            print(f"  {key}: {why}")
        healthy = healthy and not bad
    return 0 if healthy else 1


def export(language):
    english = read(ENGLISH)
    have = read(language_path(language))
    for number, key in enumerate(wanted(english), 1):
        if key not in have:
            print(f"{number}|{english[key]}")
    return 0


def write(language, strings):
    """Writes [strings] in English's order, with English's section comments, as values-XX/strings.xml."""
    out = ["<resources>"]
    plural = None
    for line in ENGLISH.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if stripped.startswith("<!--"):
            out.append(line)
        elif stripped == "":
            if out[-1] != "":
                out.append("")
        elif match := re.match(r'<string name="([^"]+)"([^>]*)>', stripped):
            if match[1] in strings:
                out.append(f'    <string name="{match[1]}"{match[2]}>{strings[match[1]]}</string>')
        elif match := re.match(r'<plurals name="([^"]+)"', stripped):
            plural = match[1]
            out.append(f'    <plurals name="{plural}">')
        elif match := re.match(r'<item quantity="([^"]+)"', stripped):
            text = strings[f"{plural}#{match[1]}"]
            out.append(f'        <item quantity="{match[1]}">{text}</item>')
        elif stripped == "</plurals>":
            out.append("    </plurals>")
    out.append("</resources>")
    path = language_path(language)
    path.parent.mkdir(exist_ok=True)
    path.write_text("\n".join(out) + "\n", encoding="utf-8")


def import_lines(language, source):
    english = read(ENGLISH)
    keys = wanted(english)
    strings = read(language_path(language))
    errors = []
    for line in Path(source).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        number, _, text = line.partition("|")
        if not number.strip().isdigit() or not 1 <= int(number) <= len(keys):
            errors.append(f"not a numbered line: {line[:60]}")
            continue
        key = keys[int(number) - 1]
        why = problem(english[key], text)
        if why:
            errors.append(f"{number} {key}: {why}")
        strings[key] = text
    if errors:
        print("\n".join(errors), file=sys.stderr)
        print(f"{len(errors)} problems; nothing written.", file=sys.stderr)
        return 1
    # Plurals have to stay whole for the file to be valid.
    complete = {k: v for k, v in strings.items() if "#" not in k or all(
        o in strings for o in keys if o.split("#")[0] == k.split("#")[0])}
    write(language, complete)
    print(f"{language}: {len([k for k in keys if k in complete])} of {len(keys)} strings")
    return 0


def main(args):
    if args == ["status"]:
        return status()
    if len(args) == 2 and args[0] == "export":
        return export(args[1])
    if len(args) == 3 and args[0] == "import":
        return import_lines(args[1], args[2])
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
