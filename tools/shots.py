#!/usr/bin/env python3
"""Снимки S-сценариев из лога e2e: python3 shots.py <run_id> <job-substr> <outdir>"""
import json,sys,urllib.request,re,base64,os
R="xgeorgeramirez-git/android_block"
def get(u,raw=False):
    with urllib.request.urlopen(urllib.request.Request(u,headers={"User-Agent":"x"}),timeout=90) as r: d=r.read()
    return d if raw else json.loads(d)
run,sub,out=sys.argv[1],sys.argv[2],sys.argv[3]
os.makedirs(out,exist_ok=True)
jobs=get(f"https://api.github.com/repos/{R}/actions/runs/{run}/jobs")["jobs"]
j=[j for j in jobs if sub in j["name"]][0]
log=get(f"https://api.github.com/repos/{R}/actions/jobs/{j['id']}/logs",raw=True).decode("utf-8","replace")
parts={}
for m in re.finditer(r"ABSHOT\s*: ([^|]+)\|(\d+)\|(\d+)\|(\S+)",log):
    parts.setdefault(m.group(1),{})[int(m.group(2))]=(int(m.group(3)),m.group(4))
for name,ch in parts.items():
    n=next(iter(ch.values()))[0]
    if len(ch)!=n: print("неполный",name,len(ch),n); continue
    open(f"{out}/{name}.jpg","wb").write(base64.b64decode("".join(ch[i][1] for i in range(n))))
    print("ok",name)
