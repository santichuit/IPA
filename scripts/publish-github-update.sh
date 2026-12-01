#!/usr/bin/env bash
set -euo pipefail

repo="${IPTV_GITHUB_REPO:-santichuit/IPA}"
apk_path="${2:-app/build/outputs/apk/debug/app-debug.apk}"
dry_run=false
if [[ "${1:-}" == "--dry-run" ]]; then dry_run=true; elif [[ -n "${1:-}" ]]; then apk_path="$1"; fi

if [[ ! "$repo" =~ ^[A-Za-z0-9_-]+/[A-Za-z0-9_.-]+$ ]]; then echo "Invalid GitHub repository" >&2; exit 1; fi
if [[ ! -f "$apk_path" ]]; then echo "APK not found: $apk_path" >&2; exit 1; fi
if [[ -z "${ANDROID_HOME:-}" ]]; then echo "Set ANDROID_HOME" >&2; exit 1; fi
aapt_bin="$(find "$ANDROID_HOME/build-tools" -maxdepth 2 -name aapt -type f | sort -V | tail -n 1)"
apksigner_bin="$(find "$ANDROID_HOME/build-tools" -maxdepth 2 -name apksigner -type f | sort -V | tail -n 1)"
signing_output="$("$apksigner_bin" verify --print-certs "$apk_path")"
signer_sha="$(sed -n -E 's/^(Signer #[0-9]+|V[0-9]+ Signer):? certificate SHA-256 digest: //p' <<< "$signing_output" | sort -u)"
expected_signer_sha="${IPTV_EXPECTED_SIGNER_SHA256:-59ca4041bfcbe09f6a9bfa2dd56f5d756beaef7f845041e15748927ebc5f2864}"
if [[ "$signer_sha" != "$expected_signer_sha" ]]; then echo "APK signing certificate differs from the installed app" >&2; exit 1; fi

badge="$("$aapt_bin" dump badging "$apk_path")"
badge="${badge%%$'\n'*}"
package_name="$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<< "$badge")"
version_code="$(sed -n "s/.*versionCode='\([^']*\)'.*/\1/p" <<< "$badge")"
version_name="$(sed -n "s/.*versionName='\([^']*\)'.*/\1/p" <<< "$badge")"
if [[ "$package_name" != "dev.personaliptv" || ! "$version_code" =~ ^[0-9]+$ ]]; then
  echo "Unexpected APK package or version" >&2; exit 1
fi

tag="v$version_code"
asset_name="personal-iptv-v${version_code}.apk"
manifest_dir="$(mktemp -d)"
manifest_file="$manifest_dir/latest.json"
trap 'rm -rf "$manifest_dir"' EXIT
python3 - "$apk_path" "$repo" "$tag" "$asset_name" "$version_code" "$version_name" "$manifest_file" <<'PY'
import hashlib, json, pathlib, sys
apk, repo, tag, asset, code, name, destination = sys.argv[1:]
path = pathlib.Path(apk)
digest = hashlib.sha256()
with path.open('rb') as source:
    for chunk in iter(lambda: source.read(1024 * 1024), b''):
        digest.update(chunk)
manifest = {
    'packageName': 'dev.personaliptv',
    'versionCode': int(code),
    'versionName': name,
    'apkUrl': f'https://github.com/{repo}/releases/download/{tag}/{asset}',
    'sha256': digest.hexdigest(),
    'sizeBytes': path.stat().st_size,
}
pathlib.Path(destination).write_text(json.dumps(manifest, indent=2) + '\n')
PY

echo "Repository: $repo"
echo "Release: $tag"
cat "$manifest_file"
if $dry_run; then exit 0; fi
if gh release view "$tag" --repo "$repo" >/dev/null 2>&1; then
  echo "Release $tag already exists; bump versionCode before publishing" >&2; exit 1
fi
cp "$apk_path" "$manifest_dir/$asset_name"
gh release create "$tag" "$manifest_dir/$asset_name" "$manifest_file" \
  --repo "$repo" --title "Personal IPTV $version_name" \
  --notes "${IPTV_RELEASE_NOTES:-Personal IPTV version $version_name (version code $version_code).}" --latest
echo "Published: https://github.com/$repo/releases/latest/download/latest.json"
