"""Verify the Simplified Chinese UI and the stable identifiers behind it."""
import re
from pathlib import Path
from xml.etree import ElementTree


res = Path(__file__).resolve().parents[1] / "app/src/main/res"


def resources(folder):
    strings, arrays = {}, {}
    for path in (res / folder).glob("*.xml"):
        for node in ElementTree.parse(path).getroot():
            name = node.get("name")
            if node.tag == "string" and node.get("translatable") != "false":
                value = "".join(node.itertext())
                if not value.startswith("@string/"):
                    strings[name] = value
            elif node.tag == "string-array":
                arrays[name] = [item.text or "" for item in node.findall("item")]
    return strings, arrays


def placeholders(text):
    # Ignore literal percentages like "70% size of the clock".
    return sorted(re.findall(r"%(?:\d+\$)?(?:\.\d+)?[sdif]", text.replace("%%", "")))


default, arrays = resources("values")
zh, localized = resources("values-zh-rCN")
han = re.compile(r"[\u4e00-\u9fff]").search
acronyms = {"VoLTE", "VoWiFi", "CDMA ERI"}
assert not default.keys() - zh.keys(), sorted(default.keys() - zh.keys())
for key, source in default.items():
    assert han(zh[key]) or zh[key] in acronyms, (key, zh[key])
    assert placeholders(source) == placeholders(zh[key]), (key, source, zh[key])

languages = localized["languages_names"]
assert len(languages) == len(arrays["languages_values"])
assert languages[0] == "@string/system_default" and all(map(han, languages[1:]))
assert languages[arrays["languages_values"].index("zh-CN")] == "简体中文"
assert not {"languages_values", "three_button_nav_buttons"} & localized.keys()
assert arrays["three_button_nav_buttons"] == ["back", "home", "recent"]
assert [zh[item.removeprefix("@string/")] for item in arrays["three_button_nav_labels"]] == [
    "返回", "主屏幕", "最近任务"
]
assert (zh["recents_stop"], zh["recents_restart"]) == ("强制停止", "重新启动")

# These are inspector label translations keyed by source text, never by array index.
keys = set()
for entry in localized["audit_labels"]:
    key, value = entry.split("|")
    assert key and key not in keys and han(value), entry
    keys.add(key)
assert {"Launcher", "Status Bar", "Quick Settings"} <= keys
print(f"PASS: {len(default)} strings, {len(languages)} language labels, {len(keys)} diagnostics")
