#!/usr/bin/env bash
# List every Zeno hook in upstream (Iceraven/Fenix) files.
# Run after a rebase to see where conflicts are likely and what to re-check.
cd "$(dirname "$0")/../.."
git grep -n "ZENO-HOOK" -- . ':!automation/zeno' ':!docs/zeno-hooks.md' ':!AGENTS.md'
