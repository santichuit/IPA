#!/usr/bin/env bash
set -euo pipefail

project_id="${IPTV_GCP_PROJECT:-deep-mechanism-222015}"
bucket_name="${IPTV_UPDATE_BUCKET:-personal-iptv-updates-716268115787}"
apk_path="${2:-app/build/outputs/apk/debug/app-debug.apk}"
dry_run=false
if [[ "${1:-}" == "--dry-run" ]]; then dry_run=true; elif [[ -n "${1:-}" ]]; then apk_path="$1"; fi

if [[ ! -f "$apk_path" ]]; then echo "APK not found: $apk_path" >&2; exit 1; fi
if [[ -z "${ANDROID_HOME:-}" ]]; then echo "Set ANDROID_HOME to the Android SDK path" >&2; exit 1; fi

aapt_bin="$(find "$ANDROID_HOME/build-tools" -maxdepth 2 -name aapt -type f | sort -V | tail -n 1)"
apksigner_bin="$(find "$ANDROID_HOME/build-tools" -maxdepth 2 -name apksigner -type f | sort -V | tail -n 1)"
if [[ -z "$aapt_bin" || -z "$apksigner_bin" ]]; then echo "Android build tools are missing" >&2; exit 1; fi
signing_output="$("$apksigner_bin" verify --print-certs "$apk_path")"
signer_sha="$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' <<< "$signing_output")"
expected_signer_sha="${IPTV_EXPECTED_SIGNER_SHA256:-59ca4041bfcbe09f6a9bfa2dd56f5d756beaef7f845041e15748927ebc5f2864}"
if [[ "$signer_sha" != "$expected_signer_sha" ]]; then
  echo "APK signing certificate differs from the installed app" >&2; exit 1
fi

badge="$($aapt_bin dump badging "$apk_path")"
badge="${badge%%$'\n'*}"
package_name="$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<< "$badge")"
version_code="$(sed -n "s/.*versionCode='\([^']*\)'.*/\1/p" <<< "$badge")"
version_name="$(sed -n "s/.*versionName='\([^']*\)'.*/\1/p" <<< "$badge")"
if [[ "$package_name" != "dev.personaliptv" || ! "$version_code" =~ ^[0-9]+$ ]]; then
  echo "Unexpected APK package or version" >&2; exit 1
fi

object_name="personal-iptv-v${version_code}.apk"
manifest_file="$(mktemp)"
trap 'rm -f "$manifest_file"' EXIT
python3 - "$apk_path" "$bucket_name" "$object_name" "$version_code" "$version_name" "$manifest_file" <<'PY'
import hashlib, json, pathlib, sys
apk, bucket, object_name, code, name, destination = sys.argv[1:]
path = pathlib.Path(apk)
digest = hashlib.sha256()
with path.open('rb') as source:
    for chunk in iter(lambda: source.read(1024 * 1024), b''):
        digest.update(chunk)
manifest = {
    'packageName': 'dev.personaliptv',
    'versionCode': int(code),
    'versionName': name,
    'apkUrl': f'https://storage.googleapis.com/{bucket}/{object_name}',
    'sha256': digest.hexdigest(),
    'sizeBytes': path.stat().st_size,
}
pathlib.Path(destination).write_text(json.dumps(manifest, indent=2) + '\n')
PY

echo "Bucket: gs://$bucket_name"
echo "APK: $object_name"
cat "$manifest_file"
if $dry_run; then exit 0; fi

if ! gcloud storage buckets describe "gs://$bucket_name" --project="$project_id" >/dev/null 2>&1; then
  gcloud storage buckets create "gs://$bucket_name" --project="$project_id" \
    --location=EU --uniform-bucket-level-access --no-public-access-prevention
fi
gcloud storage buckets add-iam-policy-binding "gs://$bucket_name" \
  --member=allUsers --role=roles/storage.objectViewer --project="$project_id" >/dev/null
if gcloud storage ls "gs://$bucket_name/$object_name" >/dev/null 2>&1; then
  echo "Version $version_code already exists in the bucket; bump versionCode before publishing" >&2
  exit 1
fi
gcloud storage cp "$apk_path" "gs://$bucket_name/$object_name" --project="$project_id" \
  --content-type=application/vnd.android.package-archive \
  --cache-control='public,max-age=31536000,immutable'
gcloud storage cp "$manifest_file" "gs://$bucket_name/latest.json" --project="$project_id" \
  --content-type=application/json --cache-control='no-store'
echo "Published: https://storage.googleapis.com/$bucket_name/latest.json"
