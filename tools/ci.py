#!/usr/bin/env python3
"""Статус CI по коммиту: python3 ci.py <sha> [--wait] [--log job-substr]. Анонимно через api.github.com."""
import json, sys, time, urllib.request, re, ssl
R = "xgeorgeramirez-git/android_block"
def get(url, raw=False):
    req = urllib.request.Request(url, headers={"Accept": "application/vnd.github+json", "User-Agent": "ci-py"})
    with urllib.request.urlopen(req, timeout=60) as r:
        d = r.read()
    return d if raw else json.loads(d)
sha = sys.argv[1]; wait = "--wait" in sys.argv
logjob = sys.argv[sys.argv.index("--log") + 1] if "--log" in sys.argv else None
while True:
    runs = [r for r in get(f"https://api.github.com/repos/{R}/actions/runs?head_sha={sha}&per_page=5")["workflow_runs"]]
    if not runs:
        print("нет прогонов"); 
        if wait: time.sleep(30); continue
        sys.exit(1)
    run = runs[0]
    jobs = get(f"https://api.github.com/repos/{R}/actions/runs/{run['id']}/jobs")["jobs"]
    done = all(j["status"] == "completed" for j in jobs) and run["status"] == "completed"
    if done or not wait:
        break
    time.sleep(60)
print(f"run {run['id']} {run['status']} {run['conclusion']}")
for j in jobs:
    failed_steps = [s["name"] for s in j.get("steps", []) if s.get("conclusion") == "failure"]
    print(f"  {j['name']}: {j['status']} {j['conclusion']} {('упал шаг: ' + ', '.join(failed_steps)) if failed_steps else ''}")
for j in jobs:
    if j["conclusion"] in ("failure",) or (logjob and logjob in j["name"]):
        try:
            log = get(f"https://api.github.com/repos/{R}/actions/jobs/{j['id']}/logs", raw=True).decode("utf-8", "replace")
        except Exception as e:
            print("лог недоступен:", e); continue
        keep = []
        for line in log.splitlines():
            l = re.sub(r"^\S+Z ", "", line)
            if re.search(r"ИТОГО|^e: |error:|FAIL |FAILED|Exception|AssertionError|expected|What went wrong|> Task.*FAILED|Lint found|SCHEMA_FILE|^\s+at ru\.atlas|Error:|warning: \[|ABMETRIC", l):
                keep.append(l[:400])
        print(f"--- {j['name']} ({len(keep)} строк) ---")
        print("\n".join(keep[:150]))
