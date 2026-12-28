#!/usr/bin/env python3
import os
import re
import sys
import json
import time
import urllib.request
import urllib.error


def read_gradle_version():
    """Extracts (versionCode, versionName) from app/build.gradle.kts."""
    gradle_file = "app/build.gradle.kts"
    if not os.path.exists(gradle_file):
        return None, None
    with open(gradle_file, "r", encoding="utf-8") as f:
        text = f.read()
    code_match = re.search(r"versionCode\s*=\s*(\d+)", text)
    name_match = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    v_code = int(code_match.group(1)) if code_match else None
    v_name = name_match.group(1) if name_match else None
    return v_code, v_name


def request_with_retry(req_factory, retries=3, delay=2.0):
    """Executes an HTTP request with retry for transient 5xx/409/network failures."""
    last_err = None
    for attempt in range(1, retries + 1):
        try:
            with urllib.request.urlopen(req_factory()) as resp:
                raw = resp.read()
                return resp.status, json.loads(raw.decode("utf-8")) if raw else {}
        except urllib.error.HTTPError as e:
            if e.code in (409, 500, 502, 503, 504) and attempt < retries:
                time.sleep(delay * attempt)
                last_err = e
                continue
            raise
        except urllib.error.URLError as e:
            if attempt < retries:
                time.sleep(delay * attempt)
                last_err = e
                continue
            raise
    raise last_err


def get_release_by_tag(repo, tag, headers):
    url = f"https://api.github.com/repos/{repo}/releases/tags/{tag}"
    try:
        _, data = request_with_retry(lambda: urllib.request.Request(url, headers=headers))
        return data
    except urllib.error.HTTPError as e:
        if e.code == 404:
            return None
        raise


def main():
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    repo = os.environ.get("GITHUB_REPOSITORY", "RitikkumarAI/swarix")
    gradle_code, gradle_name = read_gradle_version()
    default_tag = f"v{gradle_name}" if gradle_name else "v3.12"
    tag = os.environ.get("RELEASE_TAG") or default_tag
    name = f"Swarix Music Player {tag} (Official Multi-Platform)"

    if not token:
        print("Error: GITHUB_TOKEN not set!")
        sys.exit(1)

    headers = {
        "Authorization": f"Bearer {token}",
        "Accept": "application/vnd.github+json",
        "User-Agent": "Swarix-Publisher",
    }

    # 1. Read release notes
    notes_file = "dist/RELEASE_NOTES.md"
    body = "Swarix High-Fidelity Music Player"
    if os.path.exists(notes_file):
        with open(notes_file, "r", encoding="utf-8") as f:
            body = f.read()

    # 2. Update docs/version.json for OTA in-app auto-update
    version_clean = tag.lstrip("v")
    try:
        os.makedirs("docs", exist_ok=True)
        v_data = {}
        if os.path.exists("docs/version.json"):
            with open("docs/version.json", "r", encoding="utf-8") as f:
                v_data = json.load(f)
        if gradle_code is not None:
            v_data["versionCode"] = gradle_code
        v_data["versionName"] = version_clean
        v_data["apkUrl"] = f"https://github.com/{repo}/releases/download/{tag}/swarix.apk"
        v_data["releasePageUrl"] = f"https://github.com/{repo}/releases/tag/{tag}"
        with open("docs/version.json", "w", encoding="utf-8") as f:
            json.dump(v_data, f, indent=2)
        print(f"Updated docs/version.json for OTA version {version_clean} (code={v_data.get('versionCode')})")
    except Exception as e:
        print(f"Failed to write version.json: {e}")

    # 3. Reuse & update existing release in-place (never delete mid-flight), or create if absent
    print(f"Checking existing release for tag {tag} in {repo}...")
    existing_release = get_release_by_tag(repo, tag, headers)
    payload = json.dumps({
        "tag_name": tag,
        "name": name,
        "body": body,
        "draft": False,
        "prerelease": False,
        "make_latest": "true",
    }).encode("utf-8")

    if existing_release and existing_release.get("id"):
        release_id = existing_release["id"]
        print(f"Updating existing release {release_id} for tag {tag} in-place...")
        patch_url = f"https://api.github.com/repos/{repo}/releases/{release_id}"
        _, release_data = request_with_retry(
            lambda: urllib.request.Request(
                patch_url,
                data=payload,
                headers={**headers, "Content-Type": "application/json"},
                method="PATCH",
            )
        )
    else:
        print(f"Creating release {tag}...")
        create_url = f"https://api.github.com/repos/{repo}/releases"
        try:
            _, release_data = request_with_retry(
                lambda: urllib.request.Request(
                    create_url,
                    data=payload,
                    headers={**headers, "Content-Type": "application/json"},
                )
            )
        except urllib.error.HTTPError as e:
            err_msg = e.read().decode("utf-8", errors="replace")
            if e.code == 422:
                print(f"Release {tag} already exists (422), fetching to update in-place...")
                release_data = get_release_by_tag(repo, tag, headers)
                if not release_data:
                    print(f"Create release failed HTTP {e.code}: {err_msg}")
                    sys.exit(1)
            else:
                print(f"Create release failed HTTP {e.code}: {err_msg}")
                sys.exit(1)

    release_id = release_data["id"]
    upload_url_template = release_data["upload_url"]
    base_upload_url = upload_url_template.split("{")[0]
    existing_assets = {a["name"]: a["id"] for a in release_data.get("assets", []) if a.get("name") and a.get("id")}
    print(f"Using release {tag} (ID: {release_id}, existing assets: {len(existing_assets)})")

    # 4. Upload / replace release assets cleanly without dropping the release itself
    files_to_upload = [
        "dist/swarix.apk",
        "dist/swarix.dmg",
        "dist/swarix.exe",
        "dist/swarix-ios.mobileconfig",
        "dist/Swarix-for-Mac.zip",
        "dist/Swarix-for-Windows.zip",
    ]

    for file_path in files_to_upload:
        if not os.path.exists(file_path):
            print(f"Warning: File {file_path} does not exist, skipping.")
            continue

        file_name = os.path.basename(file_path)
        if file_name in existing_assets:
            old_asset_id = existing_assets[file_name]
            del_asset_url = f"https://api.github.com/repos/{repo}/releases/assets/{old_asset_id}"
            try:
                request_with_retry(lambda u=del_asset_url: urllib.request.Request(u, headers=headers, method="DELETE"))
                print(f"Replaced stale asset {file_name} (ID: {old_asset_id}).")
            except urllib.error.HTTPError as e:
                if e.code != 404:
                    print(f"Warning removing old asset {file_name}: HTTP {e.code}")

        file_size = os.path.getsize(file_path)
        print(f"Uploading {file_name} ({round(file_size / (1024 * 1024), 2)} MB)...")

        target_upload_url = f"{base_upload_url}?name={file_name}"
        with open(file_path, "rb") as f:
            file_bytes = f.read()

        upload_headers = {
            "Authorization": f"Bearer {token}",
            "Content-Type": "application/octet-stream",
            "Content-Length": str(len(file_bytes)),
            "User-Agent": "Swarix-Publisher",
        }

        try:
            status, _ = request_with_retry(
                lambda: urllib.request.Request(target_upload_url, data=file_bytes, headers=upload_headers)
            )
            print(f"✓ Uploaded {file_name}: HTTP {status}")
        except urllib.error.HTTPError as e:
            print(f"✗ Failed to upload {file_name}: HTTP {e.code}")
            sys.exit(1)
        except Exception as e:
            print(f"✗ Failed to upload {file_name}: {e}")
            sys.exit(1)

    print("All release assets uploaded successfully!")


if __name__ == "__main__":
    main()
