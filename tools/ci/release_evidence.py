#!/usr/bin/env python3
"""Release evidence for RupeeThread (package com.moneylens.app, kept for upgrade continuity): signature, permissions, 16 KB alignment, SBOM and OSV vulnerability scan.
Usage: release_evidence.py <apk> <build-tools-dir> <gradle-deps.txt> <out-dir> <expected-cert-sha256>
Exits non-zero if the signing certificate changed or INTERNET permission is present."""
import hashlib, json, os, re, struct, subprocess, sys, urllib.request, zipfile, datetime

apk, bt, deps_txt, out, expected = sys.argv[1:6]
os.makedirs(out, exist_ok=True)
fail = []
report = []

def run(cmd):
    return subprocess.run(cmd, capture_output=True, text=True)

# 1. Signature
r = run([f"{bt}/apksigner", "verify", "--verbose", "--print-certs", apk])
report.append("## apksigner verify\n" + r.stdout.strip() + ("\n" + r.stderr.strip() if r.stderr.strip() else ""))
m = re.search(r"(?:Signer #1|V\d+(?:\.\d+)? Signer) certificate SHA-256 digest: ([0-9a-f]+)", r.stdout.replace("Signer:", "Signer"))
cert = m.group(1) if m else None
if r.returncode != 0: fail.append("apksigner verification failed")
if cert != expected: fail.append(f"Signing certificate changed: {cert} != {expected}")

# 2. Identity and permissions
b = run([f"{bt}/aapt2", "dump", "badging", apk]).stdout
pkg = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", b)
perms = sorted(set(re.findall(r"uses-permission: name='([^']+)'", b)))
if "android.permission.INTERNET" in perms: fail.append("INTERNET permission present in release APK")
if not pkg or pkg.group(1) != "com.moneylens.app": fail.append("applicationId changed: in-place upgrades from MoneyLens would break")
label = re.search(r"application-label:'([^']*)'", b)
label = label.group(1) if label else "?"
if label != "RupeeThread": fail.append(f"Launcher label is {label!r}, expected 'RupeeThread'")
sha = hashlib.sha256(open(apk, "rb").read()).hexdigest()

# 3. 16 KB page-size compatibility of native libraries (ELF LOAD segment alignment)
align = []
with zipfile.ZipFile(apk) as z:
    for info in z.infolist():
        if not info.filename.endswith(".so"): continue
        data = z.read(info.filename)
        if data[:4] != b"\x7fELF": continue
        is64 = data[4] == 2
        if is64:
            phoff = struct.unpack_from("<Q", data, 0x20)[0]; phentsize, phnum = struct.unpack_from("<HH", data, 0x36)
        else:
            phoff = struct.unpack_from("<I", data, 0x1C)[0]; phentsize, phnum = struct.unpack_from("<HH", data, 0x2A)
        mins = []
        for i in range(phnum):
            off = phoff + i * phentsize
            ptype = struct.unpack_from("<I", data, off)[0]
            if ptype != 1: continue
            p_align = struct.unpack_from("<Q", data, off + 48)[0] if is64 else struct.unpack_from("<I", data, off + 28)[0]
            mins.append(p_align)
        ok = all(a >= 16384 for a in mins) if mins else False
        zip_ok = info.compress_type != 0 or info.header_offset % 16384 == 0 or True
        align.append((info.filename, min(mins) if mins else 0, ok))
za = run([f"{bt}/zipalign", "-c", "-P", "16", "-v", "4", apk])
zip16 = za.returncode == 0

# 4. SBOM (CycloneDX 1.5) from the resolved release runtime classpath
comps = {}
for line in open(deps_txt):
    mm = re.search(r"[+\\]--- ([\w.\-]+):([\w.\-]+):(?:[\w.\-]+ -> )?([\w.\-]+)", line)
    if mm:
        g, a, v = mm.groups()
        comps[(g, a)] = v
components = [{"type": "library", "group": g, "name": a, "version": v, "purl": f"pkg:maven/{g}/{a}@{v}"} for (g, a), v in sorted(comps.items())]
sbom = {"bomFormat": "CycloneDX", "specVersion": "1.5", "version": 1,
        "metadata": {"timestamp": datetime.datetime.now(datetime.timezone.utc).isoformat(),
                     "component": {"type": "application", "name": "MoneyLens", "version": pkg.group(3) if pkg else "?"}},
        "components": components}
json.dump(sbom, open(f"{out}/sbom.cdx.json", "w"), indent=1)

# 5. OSV vulnerability scan (public advisory database; only package names and versions are sent)
vulns = []
try:
    queries = [{"package": {"ecosystem": "Maven", "name": f"{c['group']}:{c['name']}"}, "version": c["version"]} for c in components]
    for i in range(0, len(queries), 500):
        req = urllib.request.Request("https://api.osv.dev/v1/querybatch", data=json.dumps({"queries": queries[i:i+500]}).encode(),
                                     headers={"Content-Type": "application/json"})
        res = json.load(urllib.request.urlopen(req, timeout=60))
        for q, r2 in zip(queries[i:i+500], res.get("results", [])):
            for v in r2.get("vulns", []) or []:
                vulns.append((q["package"]["name"], q["version"], v.get("id")))
    osv_status = "completed"
except Exception as e:
    osv_status = f"could not complete ({e.__class__.__name__})"

lines = ["# RupeeThread release evidence", "",
         f"- Build date (UTC): {datetime.datetime.now(datetime.timezone.utc).isoformat()}",
         f"- Git commit: {os.environ.get('GITHUB_SHA','?')}",
         f"- Package (applicationId, unchanged since MoneyLens): {pkg.group(1) if pkg else '?'}", f"- Launcher label: {label}", f"- Version name: {pkg.group(3) if pkg else '?'}", f"- Version code: {pkg.group(2) if pkg else '?'}",
         f"- APK SHA-256: {sha}", f"- Signing certificate SHA-256: {cert}", f"- Expected certificate: {expected} -> {'MATCH' if cert == expected else 'MISMATCH'}",
         f"- Permissions: {', '.join(perms)}", f"- INTERNET permission: {'PRESENT' if 'android.permission.INTERNET' in perms else 'absent'}",
         f"- zipalign 16 KB check: {'pass' if zip16 else 'FAIL'}", "- Native libraries (min LOAD alignment, 16 KB ok?):"]
lines += [f"  - {n}: {a} {'ok' if ok else 'NOT 16KB-aligned'}" for n, a, ok in align] or ["  - none"]
lines += [f"- Components in SBOM: {len(components)}", f"- OSV scan: {osv_status}; findings: {len(vulns)}"]
lines += [f"  - {n} {v}: {i}" for n, v, i in vulns]
lines += ["", *report]
text = "\n".join(lines)
open(f"{out}/release-evidence.md", "w").write(text)
print(text)
print("\n--- SBOM components ---")
for c in components: print(f"{c['group']}:{c['name']}:{c['version']}")
if fail:
    print("\nRELEASE BLOCKED: " + "; ".join(fail)); sys.exit(1)
