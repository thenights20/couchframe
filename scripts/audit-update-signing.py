"""Read-only audit of released APK identities; never reads or prints the private keystore."""
import json
import os
import pathlib
import re
import subprocess
import tempfile

REPO = "thenights20/couchframe"
sdk = pathlib.Path(os.environ["ANDROID_HOME"]) / "build-tools" / "35.0.0"
def cmd(*args):
    return subprocess.check_output([str(a) for a in args], text=True)
def inspect(apk):
    certs = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})", cmd(sdk/"apksigner", "verify", "--print-certs", apk))
    assert len(certs) == 1, "Expected exactly one verified signer"
    package = re.search(r"package: name='([^']+)' versionCode='(\d+)'", cmd(sdk/"aapt", "dump", "badging", apk))
    assert package, "Missing package/version"
    return certs[0].lower(), package.group(1), int(package.group(2))

latest = "v2.0.33-ptbr"
listing = json.loads(cmd("gh","release","list","-R",REPO,"--limit","40","--json","tagName,name"))
beta4 = [r["tagName"] for r in listing if re.search(r"beta[ ._-]*4\b",r["tagName"]+" "+r["name"],re.I)][:4]
tags = list(dict.fromkeys([latest, "v2.0.31-beta5-test","v2.0.25-beta5-test"] + beta4))
current = inspect(pathlib.Path("app/build/outputs/apk/release/app-release.apk"))
with tempfile.TemporaryDirectory() as root:
    for n, tag in enumerate(tags):
        release = json.loads(cmd("gh","release","view",tag,"-R",REPO,"--json","assets,body"))
        apk_names = [a["name"] for a in release["assets"] if a["name"].lower().endswith(".apk")]
        if len(apk_names)!=1:
            print(f"UPDATE_AUDIT {tag}: no unique APK",flush=True)
            if tag == latest: raise AssertionError("Missing official APK")
            continue
        folder = pathlib.Path(root)/str(n)
        folder.mkdir()
        cmd("gh","release","download",tag,"-R",REPO,"--pattern",apk_names[0],"--dir",folder)
        signer, package, version = inspect(folder/apk_names[0])
        print(f"UPDATE_AUDIT {tag}: package={package} versionCode={version} certPrefix={signer[:16]} sameAsCurrent={signer==current[0]}",flush=True)
        if tag==latest:
            advertised = re.search(r"(?m)^android-certificate-sha256: ([a-fA-F0-9]{64})\s*$",release["body"])
            advertised_version = re.search(r"(?m)^android-version-code: (\d+)\s*$",release["body"])
            assert advertised and advertised.group(1).lower()==signer, "Official release certificate metadata mismatch"
            assert advertised_version and int(advertised_version.group(1))==version, "Official release version metadata mismatch"
            assert signer==current[0], "New build is not signed by same key as existing permanent release"
            assert package==current[1] and current[2]>version, "New build must preserve package and increment version"
            print("UPDATE_AUDIT official release metadata, APK signer and next build identity match",flush=True)
if not beta4:
    print("UPDATE_AUDIT no historical Beta 4 labeled release found; installed TV certificate still needs inspection",flush=True)
