#!/usr/bin/env python3
"""Repeatable ADB benchmark comparing Zeno Browser vs Brave Browser on identical URLs.

Measures cold/warm start (`am start -W` TotalTime/WaitTime), URL intent-to-PageStart/PageStop
(via GeckoView FNPRMS markers on Zeno) + wall-clock activity launch latency, multi-tab load,
and `dumpsys meminfo` PSS totals without modifying either browser.
"""

import argparse
import json
import re
import statistics
import subprocess
import time

ZENO_PKG = "app.zeno.browser"
BRAVE_PKG = "com.brave.browser"

DEFAULT_URLS = [
    ("search", "https://www.google.com/search?q=icc+world+cup+2027+tickets"),
    ("heavy_js", "https://www.youtube.com/"),
    ("news_text", "https://en.wikipedia.org/wiki/Mozilla"),
    ("image_heavy", "https://unsplash.com/"),
]

AM_TOTAL_RE = re.compile(r"TotalTime:\s*(\d+)")
AM_WAIT_RE = re.compile(r"WaitTime:\s*(\d+)")
PSS_TOTAL_RE = re.compile(r"TOTAL PSS:\s*(\d+)")


def adb(args: list[str], serial: str | None = None, check: bool = True) -> str:
    cmd = ["adb"]
    if serial:
        cmd.extend(["-s", serial])
    cmd.extend(args)
    res = subprocess.run(cmd, capture_output=True, text=True, check=check)
    return res.stdout


def resolve_launcher_activity(pkg: str, serial: str | None) -> str:
    out = adb(
        ["shell", "cmd", "package", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", pkg],
        serial,
        check=False,
    )
    lines = [line.strip() for line in out.splitlines() if "/" in line]
    return lines[-1] if lines else f"{pkg}/{pkg}.App"


def force_stop(pkg: str, serial: str | None) -> None:
    adb(["shell", "am", "force-stop", pkg], serial)
    time.sleep(0.5)


def launch_url(pkg: str, activity: str, url: str | None, serial: str | None) -> dict[str, int]:
    if url:
        cmd = ["shell", "am", "start", "-W", "-a", "android.intent.action.VIEW", "-d", url, pkg]
    else:
        cmd = ["shell", "am", "start", "-W", "-n", activity]
    out = adb(cmd, serial)
    total = AM_TOTAL_RE.search(out)
    wait = AM_WAIT_RE.search(out)
    return {
        "total_ms": int(total.group(1)) if total else -1,
        "wait_ms": int(wait.group(1)) if wait else -1,
    }


def total_pss_kb(pkg: str, serial: str | None) -> int:
    out = adb(["shell", "dumpsys", "meminfo", pkg], serial, check=False)
    m = PSS_TOTAL_RE.search(out)
    return int(m.group(1)) if m else -1


def measure_zeno_pageload_markers(serial: str | None, url: str) -> dict[str, int | None]:
    adb(["logcat", "-c"], serial)
    adb(["shell", "am", "start", "-W", "-a", "android.intent.action.VIEW", "-d", url, ZENO_PKG], serial)
    time.sleep(6.0)
    logs = adb(["logcat", "-d", "-v", "epoch", "-s", "GeckoSession:I"], serial, check=False)
    start_ms = None
    stop_ms = None
    for line in logs.splitlines():
        if "GeckoView:PageStart" in line and start_ms is None:
            m = re.match(r"\s*(\d+\.\d+)", line)
            if m:
                start_ms = int(float(m.group(1)) * 1000)
        if "GeckoView:PageStop" in line and start_ms is not None and stop_ms is None:
            m = re.match(r"\s*(\d+\.\d+)", line)
            if m:
                stop_ms = int(float(m.group(1)) * 1000)
    return {
        "page_load_ms": (stop_ms - start_ms) if (start_ms and stop_ms) else None,
    }


def summarize(samples: list[int]) -> dict[str, float | int]:
    valid = [s for s in samples if s >= 0]
    if not valid:
        return {"median": -1, "min": -1, "max": -1}
    return {
        "median": round(statistics.median(valid), 1),
        "min": min(valid),
        "max": max(valid),
    }


def benchmark_browser(name: str, pkg: str, iterations: int, serial: str | None) -> dict:
    activity = resolve_launcher_activity(pkg, serial)
    cold_totals = []
    warm_totals = []
    for _ in range(iterations):
        force_stop(pkg, serial)
        cold = launch_url(pkg, activity, None, serial)
        cold_totals.append(cold["total_ms"])
        adb(["shell", "input", "keyevent", "3"], serial)
        time.sleep(0.5)
        warm = launch_url(pkg, activity, None, serial)
        warm_totals.append(warm["total_ms"])

    url_results = {}
    for label, url in DEFAULT_URLS:
        first_visits = []
        repeat_visits = []
        for _ in range(iterations):
            force_stop(pkg, serial)
            res1 = launch_url(pkg, activity, url, serial)
            first_visits.append(res1["total_ms"])
            time.sleep(3.5)
            res2 = launch_url(pkg, activity, url, serial)
            repeat_visits.append(res2["total_ms"])
            time.sleep(1.5)
        url_results[label] = {
            "url": url,
            "first_visit_am_ms": summarize(first_visits),
            "repeat_visit_am_ms": summarize(repeat_visits),
        }

    force_stop(pkg, serial)
    for _, url in DEFAULT_URLS:
        launch_url(pkg, activity, url, serial)
        time.sleep(2.5)
    pss_kb = total_pss_kb(pkg, serial)

    return {
        "package": pkg,
        "activity": activity,
        "cold_start_ms": summarize(cold_totals),
        "warm_start_ms": summarize(warm_totals),
        "urls": url_results,
        "multi_tab_total_pss_kb": pss_kb,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Repeatable Zeno vs Brave ADB benchmark")
    parser.add_argument("--serial", help="Optional ADB device serial")
    parser.add_argument("--zeno-pkg", default=ZENO_PKG)
    parser.add_argument("--brave-pkg", default=BRAVE_PKG)
    parser.add_argument("--iterations", type=int, default=3)
    parser.add_argument("--out", default="zeno_vs_brave_benchmark.json")
    args = parser.parse_args()

    results = {
        "device_model": adb(["shell", "getprop", "ro.product.model"], args.serial).strip(),
        "android_release": adb(["shell", "getprop", "ro.build.version.release"], args.serial).strip(),
        "zeno": benchmark_browser("zeno", args.zeno_pkg, args.iterations, args.serial),
        "brave": benchmark_browser("brave", args.brave_pkg, args.iterations, args.serial),
        "zeno_gecko_pageload_samples": {
            label: measure_zeno_pageload_markers(args.serial, url)
            for label, url in DEFAULT_URLS
        },
    }
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(results, f, indent=2)
    print(json.dumps(results, indent=2))


if __name__ == "__main__":
    main()
