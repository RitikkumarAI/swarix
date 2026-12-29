#!/usr/bin/env python3
import os
import re
import sys
import shutil
import zipfile
import subprocess
import base64


def read_gradle_version():
    gradle_file = "app/build.gradle.kts"
    if not os.path.exists(gradle_file):
        return "35", "3.15"
    with open(gradle_file, "r", encoding="utf-8") as f:
        text = f.read()
    code_match = re.search(r"versionCode\s*=\s*(\d+)", text)
    name_match = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    return (
        code_match.group(1) if code_match else "35",
        name_match.group(1) if name_match else "3.15",
    )


def add_dir_to_zip(zip_path, base_dir):
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as zipf:
        for root, _, files in os.walk(base_dir):
            for file in files:
                file_path = os.path.join(root, file)
                if os.path.islink(file_path) and not os.path.exists(file_path):
                    continue
                arcname = os.path.relpath(file_path, base_dir)
                try:
                    info = zipfile.ZipInfo.from_file(file_path, arcname)
                    if os.access(file_path, os.X_OK):
                        info.external_attr = (0o755 & 0xFFFF) << 16
                    with open(file_path, "rb") as src_f:
                        zipf.writestr(info, src_f.read())
                except Exception as ze:
                    print(f"Warning: skipped {file_path} in zip: {ze}")


def main():
    dist_dir = "dist"
    os.makedirs(dist_dir, exist_ok=True)
    v_code, v_name = read_gradle_version()

    # 1. Prepare Android APKs: swarix.apk
    apk_release_dir = "app/build/outputs/apk/release"
    release_apks = (
        [os.path.join(apk_release_dir, f) for f in os.listdir(apk_release_dir) if f.endswith(".apk")]
        if os.path.exists(apk_release_dir)
        else []
    )

    if release_apks:
        source_apk = release_apks[0]
        for out_name in ("swarix.apk", "Swarix.apk", "Swarix-for-Android.apk"):
            shutil.copyfile(source_apk, os.path.join(dist_dir, out_name))
        print(f"Copied {source_apk} to swarix.apk, Swarix.apk, Swarix-for-Android.apk")
    else:
        print("Warning: No release APK found in app/build/outputs/apk/release")

    # 2. Package Swarix for Mac: Native Swift WKWebView Swarix.app + swarix.dmg
    mac_dir = os.path.join(dist_dir, "Swarix-for-Mac")
    if os.path.exists(mac_dir):
        shutil.rmtree(mac_dir)
    os.makedirs(mac_dir, exist_ok=True)

    app_dir = os.path.join(mac_dir, "Swarix.app")
    contents_dir = os.path.join(app_dir, "Contents")
    macos_dir = os.path.join(contents_dir, "MacOS")
    resources_dir = os.path.join(contents_dir, "Resources")
    desktop_res_dir = os.path.join(resources_dir, "desktop")
    os.makedirs(macos_dir, exist_ok=True)
    os.makedirs(desktop_res_dir, exist_ok=True)

    info_plist = f"""<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleExecutable</key>
    <string>Swarix</string>
    <key>CFBundleIconFile</key>
    <string>AppIcon</string>
    <key>CFBundleIdentifier</key>
    <string>com.swarix.music.macos</string>
    <key>CFBundleName</key>
    <string>Swarix</string>
    <key>CFBundleDisplayName</key>
    <string>Swarix</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>CFBundleShortVersionString</key>
    <string>{v_name}</string>
    <key>CFBundleVersion</key>
    <string>{v_code}</string>
    <key>LSMinimumSystemVersion</key>
    <string>12.0</string>
    <key>NSHighResolutionCapable</key>
    <true/>
    <key>LSApplicationCategoryType</key>
    <string>public.app-category.music</string>
    <key>NSAppTransportSecurity</key>
    <dict>
        <key>NSAllowsArbitraryLoads</key>
        <true/>
        <key>NSAllowsLocalNetworking</key>
        <true/>
    </dict>
</dict>
</plist>
"""
    with open(os.path.join(contents_dir, "Info.plist"), "w", encoding="utf-8") as f:
        f.write(info_plist)

    with open(os.path.join(contents_dir, "PkgInfo"), "w", encoding="utf-8") as f:
        f.write("APPLSWAR")

    # Copy shared Desktop UI assets inside Swarix.app/Contents/Resources/desktop
    for src_dir in ("resources/desktop", "docs"):
        idx_src = os.path.join(src_dir, "index.html")
        logo_src = os.path.join(src_dir, "logo.png")
        if os.path.exists(idx_src) and not os.path.exists(os.path.join(desktop_res_dir, "index.html")):
            shutil.copyfile(idx_src, os.path.join(desktop_res_dir, "index.html"))
        if os.path.exists(logo_src) and not os.path.exists(os.path.join(desktop_res_dir, "logo.png")):
            shutil.copyfile(logo_src, os.path.join(desktop_res_dir, "logo.png"))

    # Copy or compile native universal Swift binary
    prebuilt_mac_bin = "resources/mac/Swarix"
    dest_mac_bin = os.path.join(macos_dir, "Swarix")
    swift_src = "desktop/mac/SwarixMacMain.swift"

    compiled_native = False
    if os.path.exists(prebuilt_mac_bin):
        shutil.copyfile(prebuilt_mac_bin, dest_mac_bin)
        os.chmod(dest_mac_bin, 0o755)
        compiled_native = True
        print(f"Embedded native universal macOS binary from {prebuilt_mac_bin}")
    elif sys.platform == "darwin" and shutil.which("swiftc") and os.path.exists(swift_src):
        try:
            subprocess.run(
                ["swiftc", "-O", "-framework", "Cocoa", "-framework", "WebKit", swift_src, "-o", dest_mac_bin],
                check=True,
            )
            os.chmod(dest_mac_bin, 0o755)
            compiled_native = True
            print(f"Compiled native macOS binary directly into {dest_mac_bin}")
        except Exception as e:
            print(f"Swift compile fallback triggered: {e}")

    if not compiled_native:
        launcher_sh = """#!/bin/bash
DIR="$(cd "$(dirname "$0")/../Resources/desktop" && pwd)"
URL="file://$DIR/index.html"
if [ -d "/Applications/Google Chrome.app" ]; then
    open -na "/Applications/Google Chrome.app" --args --app="$URL" &
elif [ -d "/Applications/Microsoft Edge.app" ]; then
    open -na "/Applications/Microsoft Edge.app" --args --app="$URL" &
else
    open "$URL" &
fi
"""
        with open(dest_mac_bin, "w", encoding="utf-8") as f:
            f.write(launcher_sh)
        os.chmod(dest_mac_bin, 0o755)

    icns_src = "resources/mac/AppIcon.icns"
    if os.path.exists(icns_src):
        shutil.copyfile(icns_src, os.path.join(resources_dir, "AppIcon.icns"))

    if sys.platform == "darwin" and os.path.exists("/Applications"):
        try:
            os.symlink("/Applications", os.path.join(mac_dir, "Applications"))
        except Exception as e:
            print(f"Notice on symlink: {e}")

    mac_readme = """===========================================================
SWARIX MUSIC PLAYER FOR MAC (v{v_name})
===========================================================

EASY INSTALLATION:
1. Drag "Swarix.app" into "Applications".
2. Launch "Swarix" from Launchpad, Spotlight, or Applications!

First-time unsigned app prompt on macOS:
Right-click Swarix.app -> Open (or run: xattr -cr /Applications/Swarix.app)
""".format(v_name=v_name)
    with open(os.path.join(mac_dir, "README-MAC.txt"), "w", encoding="utf-8") as f:
        f.write(mac_readme)

    dmg_path = os.path.join(dist_dir, "swarix.dmg")
    if os.path.exists(dmg_path):
        if os.path.isdir(dmg_path):
            shutil.rmtree(dmg_path)
        else:
            os.remove(dmg_path)

    dmg_created = False
    if shutil.which("hdiutil"):
        try:
            subprocess.run(
                ["hdiutil", "create", "-volname", "Swarix Music", "-srcfolder", mac_dir, "-ov", "-format", "UDZO", dmg_path],
                check=True,
            )
            dmg_created = True
            print(f"Created {dmg_path} using hdiutil")
        except Exception as e:
            print(f"hdiutil failed: {e}")

    if not dmg_created and shutil.which("genisoimage"):
        try:
            subprocess.run(
                ["genisoimage", "-D", "-V", "Swarix Music", "-no-pad", "-r", "-apple", "-file-mode", "0777", "-o", dmg_path, mac_dir],
                check=True,
            )
            dmg_created = True
            print(f"Created {dmg_path} using genisoimage")
        except Exception as e:
            print(f"genisoimage failed: {e}")

    if not dmg_created and shutil.which("mkisofs"):
        try:
            subprocess.run(["mkisofs", "-D", "-V", "Swarix Music", "-no-pad", "-r", "-apple", "-o", dmg_path, mac_dir], check=True)
            dmg_created = True
        except Exception as e:
            print(f"mkisofs failed: {e}")

    mac_zip_path = os.path.join(dist_dir, "Swarix-for-Mac.zip")
    add_dir_to_zip(mac_zip_path, mac_dir)
    print(f"Created {mac_zip_path}")

    if not dmg_created:
        shutil.copyfile(mac_zip_path, dmg_path)
        print(f"Packaged {dmg_path}")

    # 3. Package Swarix for Windows: Borderless Edge/Chrome App + Local Range/DES Proxy
    win_dir = os.path.join(dist_dir, "Swarix-for-Windows")
    if os.path.exists(win_dir):
        shutil.rmtree(win_dir)
    win_desktop_dir = os.path.join(win_dir, "desktop")
    os.makedirs(win_desktop_dir, exist_ok=True)

    for fname in ("index.html", "logo.png"):
        src = os.path.join("resources/desktop", fname)
        if not os.path.exists(src):
            src = os.path.join("docs", fname)
        if os.path.exists(src):
            shutil.copyfile(src, os.path.join(win_desktop_dir, fname))

    for win_script in ("Swarix-Desktop.ps1", "Launch-Swarix.vbs"):
        src_ws = os.path.join("desktop/win", win_script)
        if os.path.exists(src_ws):
            shutil.copyfile(src_ws, os.path.join(win_dir, win_script))

    win_launcher = """@echo off
title Swarix Music Player for Windows
set "DIR=%~dp0"
if /I "%~1"=="wsa" goto INSTALL_WSA
if exist "%DIR%Launch-Swarix.vbs" (
    wscript.exe "%DIR%Launch-Swarix.vbs"
    exit /b 0
)
:INSTALL_WSA
where adb >nul 2>nul
if %ERRORLEVEL% equ 0 (
    adb install -r "%DIR%swarix.apk"
    adb shell monkey -p com.aistudio.swarix.musply -c android.intent.category.LAUNCHER 1
) else (
    start https://ritikkumarai.github.io/swarix/
)
"""
    with open(os.path.join(win_dir, "Swarix-Launcher.bat"), "w", encoding="utf-8") as f:
        f.write(win_launcher)

    win_readme = f"""===========================================================
SWARIX MUSIC PLAYER FOR WINDOWS (v{v_name})
===========================================================

HOW TO RUN ON WINDOWS 10 / 11:
1. Extract this folder anywhere on your PC.
2. Double-click "Launch-Swarix.vbs" (or "Swarix-Launcher.bat")!
   -> Opens Swarix 8K Desktop Player in a clean borderless app window
   with live Hindi/Haryanvi/Punjabi/Global search, synced lyrics & 10-band EQ.

Optional Android / WSA Install:
Run: Swarix-Launcher.bat wsa
"""
    with open(os.path.join(win_dir, "README-WINDOWS.txt"), "w", encoding="utf-8") as f:
        f.write(win_readme)

    if os.path.exists(os.path.join(dist_dir, "swarix.apk")):
        shutil.copyfile(os.path.join(dist_dir, "swarix.apk"), os.path.join(win_dir, "swarix.apk"))

    win_exe_path = os.path.join(dist_dir, "swarix.exe")
    win_zip_path = os.path.join(dist_dir, "Swarix-for-Windows.zip")
    add_dir_to_zip(win_zip_path, win_dir)
    print(f"Created {win_zip_path}")

    exe_created = False
    if shutil.which("7z"):
        try:
            sfx_module = "/usr/lib/p7zip/7zCon.sfx"
            if not os.path.exists(sfx_module):
                sfx_module = "/usr/lib/p7zip/7z.sfx"
            if os.path.exists(sfx_module):
                subprocess.run(["7z", "a", f"-sfx{sfx_module}", win_exe_path, f"{win_dir}/*"], check=True)
                exe_created = True
                print(f"Created {win_exe_path} using 7z SFX")
        except Exception as e:
            print(f"7z SFX failed: {e}")

    if not exe_created:
        shutil.copyfile(win_zip_path, win_exe_path)
        print(f"Packaged {win_exe_path}")

    # 4. Package Swarix for iOS: swarix-ios.mobileconfig
    logo_base64 = ""
    logo_file = "app/src/main/res/drawable/official_swarix_logo.png"
    if os.path.exists(logo_file):
        with open(logo_file, "rb") as lf:
            logo_base64 = base64.b64encode(lf.read()).decode("utf-8")

    ios_mobileconfig = f"""<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>PayloadContent</key>
    <array>
        <dict>
            <key>FullScreen</key>
            <true/>
            <key>Icon</key>
            <data>
{logo_base64}
            </data>
            <key>IsRemovable</key>
            <true/>
            <key>Label</key>
            <string>Swarix</string>
            <key>PayloadDescription</key>
            <string>Swarix High-Fidelity Music Player</string>
            <key>PayloadDisplayName</key>
            <string>Swarix</string>
            <key>PayloadIdentifier</key>
            <string>com.ritikkumar.swarix.webclip</string>
            <key>PayloadType</key>
            <string>com.apple.webClip.managed</string>
            <key>PayloadUUID</key>
            <string>76D3899A-38DE-4F03-9A26-118CE5F70659</string>
            <key>PayloadVersion</key>
            <integer>1</integer>
            <key>Precomposed</key>
            <true/>
            <key>URL</key>
            <string>https://ritikkumarai.github.io/swarix/</string>
        </dict>
    </array>
    <key>PayloadDisplayName</key>
    <string>Swarix Music Player for iOS</string>
    <key>PayloadIdentifier</key>
    <string>com.ritikkumar.swarix</string>
    <key>PayloadOrganization</key>
    <string>Ritik Kumar</string>
    <key>PayloadRemovalDisallowed</key>
    <false/>
    <key>PayloadType</key>
    <string>Configuration</string>
    <key>PayloadUUID</key>
    <string>9F7395BC-54A8-433E-BDC7-93108E41334E</string>
    <key>PayloadVersion</key>
    <integer>1</integer>
</dict>
</plist>
"""
    ios_path = os.path.join(dist_dir, "swarix-ios.mobileconfig")
    with open(ios_path, "w", encoding="utf-8") as f:
        f.write(ios_mobileconfig)
    print(f"Created {ios_path}")

    print("Multi-platform packaging finished successfully.")


if __name__ == "__main__":
    main()
