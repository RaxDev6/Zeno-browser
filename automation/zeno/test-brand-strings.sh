#!/usr/bin/env bash
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at http://mozilla.org/MPL/2.0/.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)

python3 "$here/brand-strings.py" "$root"
english="$root/app/src/main/res/values/strings.xml"

fail() { echo "FAIL: $1" >&2; exit 1; }

grep -q "Welcome to Zeno" "$english" || fail "onboarding welcome does not say Zeno"
grep -q "Zeno Labs" "$english" || fail "Labs string does not say Zeno"
if grep -E '<string name="[a-z_0-9]*"[^>]*>[^<]*(Iceraven)' "$english"; then
  fail "Iceraven remains in strings.xml"
fi
echo "brand-strings: OK"
