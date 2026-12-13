#!/usr/bin/env python3
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at http://mozilla.org/MPL/2.0/.
"""Ensures all strings.xml under app/src/*/res/values*/ use Zeno branding.

    automation/zeno/brand-strings.py [repo-root]
"""
import pathlib
import re
import sys

OVERRIDES = {
    "about_content": "%1$s is an independent browser built for calm, private browsing.",
    "onboarding_welcome_to_firefox": "Welcome to Zeno",
    "onboarding_term_of_service_line_one_link_text_2": "Zeno Terms of Use",
    "onboarding_term_of_service_line_two_2": "Zeno cares about your privacy. Learn more in our %1$s.",
    "onboarding_term_of_service_line_three": "Zeno is built for privacy and blocks trackers by default. %1$s",
    "onboarding_redesign_tou_body_one_link_text": "Zeno Terms of Use",
    "onboarding_redesign_tou_body_two": "Zeno cares about your privacy. Learn more in our %1$s.",
    "onboarding_redesign_tou_body_three": "Zeno is built for privacy and blocks trackers by default. %1$s",
    "nova_onboarding_tou_body_line_1_link_text": "Zeno Terms of Use",
    "nova_onboarding_tou_body_line_2": "Zeno cares about your privacy. Learn more in our %1$s.",
    "nova_onboarding_tou_body_line_3": "Zeno is built for privacy and blocks trackers by default. %1$s",
}
STRING = re.compile(r'(<string name="(\w+)"[^>]*>)(.*?)(</string>)', re.S)


def swap(body: str) -> str:
    placeholder = "__CLIENT_FF__"
    body = body.replace("client=firefox", placeholder)
    body = body.replace("firefox.com/pair", "accounts.zeno.app/pair")
    body = re.sub(r"Firefox|Iceraven", "Zeno", body, flags=re.IGNORECASE)
    body = body.replace(" 🦊", "").replace("🦊", "")
    return body.replace(placeholder, "client=firefox")


def brand(text: str, is_english: bool) -> str:
    out, last = [], 0
    for m in STRING.finditer(text):
        out.append(text[last:m.start()])
        open_tag, name, body, close = m.group(1), m.group(2), m.group(3), m.group(4)
        if is_english and name in OVERRIDES:
            body = OVERRIDES[name]
        else:
            body = swap(body)
        out.append(open_tag + body + close)
        last = m.end()
    out.append(text[last:])
    return "".join(out)


def main() -> int:
    root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    found = sorted(root.glob("app/src/*/res/values*/strings.xml"))
    if not found:
        print(f"no strings.xml under {root}/app/src", file=sys.stderr)
        return 1
    changed = 0
    for path in found:
        text = path.read_text(encoding="utf-8")
        branded = brand(text, is_english=(path.parent.name == "values"))
        if branded != text:
            path.write_text(branded, encoding="utf-8")
            changed += 1
    print(f"brand-strings: verified {len(found)} string files ({changed} updated) for Zeno")
    return 0


if __name__ == "__main__":
    sys.exit(main())
