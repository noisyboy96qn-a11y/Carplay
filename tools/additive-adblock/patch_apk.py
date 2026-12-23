#!/usr/bin/env python3
from __future__ import annotations

import re
import sys
from pathlib import Path

if len(sys.argv) != 2:
    raise SystemExit("usage: patch_apk.py <apktool-decoded-directory>")

root = Path(sys.argv[1]).resolve()
manifest = root / "AndroidManifest.xml"
browser = root / "smali/com/otonoj1301/ytcar/ui/PlayerScreen$BrowserClient.smali"
apktool_yml = root / "apktool.yml"

for path in (manifest, browser, apktool_yml):
    if not path.is_file():
        raise SystemExit(f"Required decoded file missing: {path}")

# The source APK has no custom Application class. Refuse to replace one if that changes.
manifest_text = manifest.read_text(encoding="utf-8")
application_match = re.search(r"<application\b[^>]*>", manifest_text)
if not application_match:
    raise SystemExit("AndroidManifest.xml has no application element")
application_tag = application_match.group(0)
if re.search(r'android:name\s*=', application_tag):
    raise SystemExit("Refusing to replace an existing Application class")
if manifest_text.count("<application ") != 1:
    raise SystemExit("Unexpected application tag layout; refusing a non-deterministic patch")
manifest_text = manifest_text.replace(
    "<application ",
    '<application android:name="com.ltdat.ytcar.adblock.YTCarAdblockApplication" ',
    1,
)
manifest.write_text(manifest_text, encoding="utf-8")

# Preserve the old blocker exactly and invoke the new engine only after it returns null.
browser_text = browser.read_text(encoding="utf-8")
needle = """    :cond_0
    invoke-super {p0, p1, p2}, Landroid/webkit/WebViewClient;->shouldInterceptRequest(Landroid/webkit/WebView;Landroid/webkit/WebResourceRequest;)Landroid/webkit/WebResourceResponse;"""
replacement = """    :cond_0
    invoke-static {p1, p2}, Lcom/ltdat/ytcar/adblock/YTCarAdblockBridge;->shouldIntercept(Landroid/webkit/WebView;Landroid/webkit/WebResourceRequest;)Landroid/webkit/WebResourceResponse;

    move-result-object v0

    if-eqz v0, :ytcar_adblock_continue

    return-object v0

    :ytcar_adblock_continue
    invoke-super {p0, p1, p2}, Landroid/webkit/WebViewClient;->shouldInterceptRequest(Landroid/webkit/WebView;Landroid/webkit/WebResourceRequest;)Landroid/webkit/WebResourceResponse;"""
if browser_text.count(needle) != 1:
    raise SystemExit("Expected exactly one existing WebView fallback hook; refusing to patch")
browser.write_text(browser_text.replace(needle, replacement, 1), encoding="utf-8")

# Keep native libraries uncompressed because the original manifest has extractNativeLibs=false.
yml = apktool_yml.read_text(encoding="utf-8")
if not re.search(r"(?m)^- so\s*$", yml):
    if "doNotCompress:\n" not in yml:
        raise SystemExit("apktool.yml has no doNotCompress list")
    yml = yml.replace("doNotCompress:\n", "doNotCompress:\n- so\n", 1)
apktool_yml.write_text(yml, encoding="utf-8")

# Add one new package tree only. The original player bridge and blocker files are not edited.
(root / "smali/com/ltdat/ytcar/adblock").mkdir(parents=True, exist_ok=True)
print("Applied additive-only patch: manifest Application init + one WebView fallback call.")
