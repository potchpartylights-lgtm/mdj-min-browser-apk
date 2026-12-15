#!/usr/bin/env bash
set -euo pipefail

# Official Release Build Script for MDJ Mini Browser
# Only execute when explicitly authorized via `BUILD MY NEW APK`.

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VERSION_FILE="$ROOT_DIR/version.properties"
HISTORY_FILE="$ROOT_DIR/release-history.json"
APK_DIR="$ROOT_DIR/APK"
RELEASE_APK_RAW="$ROOT_DIR/app/build/outputs/apk/release/app-release.apk"

if [[ ! -f "$VERSION_FILE" ]]; then
  echo "ERROR: Missing version.properties at $VERSION_FILE" >&2
  exit 1
fi

# 1. Verify toolchain
if [[ -z "${ANDROID_SDK_ROOT:-}" ]] || [[ ! -d "$ANDROID_SDK_ROOT/build-tools" ]]; then
  echo "ERROR: ANDROID_SDK_ROOT or Android SDK build-tools missing." >&2
  exit 1
fi
BUILD_TOOLS="$(ls -d "$ANDROID_SDK_ROOT"/build-tools/* | sort -V | tail -n 1)"
AAPT2="$BUILD_TOOLS/aapt2"
APKSIGNER="$BUILD_TOOLS/apksigner"

# 2. Verify original release signing keystore & credentials (never auto-generate!)
KEYSTORE_FILE="${KEYSTORE_PATH:-$ROOT_DIR/my-upload-key.jks}"
if [[ ! -f "$KEYSTORE_FILE" ]]; then
  echo "ERROR: Original release keystore not found at: $KEYSTORE_FILE" >&2
  echo "Set KEYSTORE_PATH or place my-upload-key.jks (alias: upload) in the project root." >&2
  exit 2
fi
if [[ -z "${STORE_PASSWORD:-}" ]] || [[ -z "${KEY_PASSWORD:-}" ]]; then
  echo "ERROR: Release signing credentials missing (STORE_PASSWORD and/or KEY_PASSWORD not set)." >&2
  exit 2
fi

# 3. Calculate next versionCode and versionName (1.0 -> 1.01 -> 1.02 ...)
PREV_CODE="$(grep -E '^VERSION_CODE=' "$VERSION_FILE" | cut -d'=' -f2 | tr -d '[:space:]')"
PREV_NAME="$(grep -E '^VERSION_NAME=' "$VERSION_FILE" | cut -d'=' -f2 | tr -d '[:space:]')"
NEXT_CODE=$((PREV_CODE + 1))

NEXT_NAME="$(python3 - "$PREV_NAME" <<'PY'
import sys
v = sys.argv[1].strip()
parts = v.split(".")
major = int(parts[0]) if parts and parts[0].isdigit() else 1
if len(parts) < 2 or not parts[1].isdigit():
    minor = 1
elif parts[1] == "0":
    minor = 1
else:
    minor = int(parts[1]) + 1
print(f"{major}.{minor:02d}")
PY
)"

cleanup_on_failure() {
  cat > "$VERSION_FILE" <<EOF
# Managed official release version sequence for MDJ Mini Browser.
# Updated only during authorized \`BUILD MY NEW APK\` official releases.
VERSION_CODE=$PREV_CODE
VERSION_NAME=$PREV_NAME
EOF
}
trap cleanup_on_failure ERR

cat > "$VERSION_FILE" <<EOF
# Managed official release version sequence for MDJ Mini Browser.
# Updated only during authorized \`BUILD MY NEW APK\` official releases.
VERSION_CODE=$NEXT_CODE
VERSION_NAME=$NEXT_NAME
EOF

# 4. Build release APK
gradle :app:assembleRelease

if [[ ! -s "$RELEASE_APK_RAW" ]]; then
  echo "ERROR: Release APK not produced at $RELEASE_APK_RAW" >&2
  exit 3
fi

# 5. Verify APK signature, Application ID, versionCode, and versionName
"$APKSIGNER" verify --print-certs "$RELEASE_APK_RAW"
BADGING_FULL="$("$AAPT2" dump badging "$RELEASE_APK_RAW")"
IFS= read -r BADGING <<< "$BADGING_FULL"
echo "$BADGING"
echo "$BADGING" | grep -q "name='com.mdj.minibrowser'"
echo "$BADGING" | grep -q "versionCode='$NEXT_CODE'"
echo "$BADGING" | grep -q "versionName='$NEXT_NAME'"

# 6. Export into PROJECT ROOT/APK/
mkdir -p "$APK_DIR"
TARGET_NAME="MDJ-Mini-Browser-v${NEXT_NAME}.apk"
TARGET_APK="$APK_DIR/$TARGET_NAME"
cp "$RELEASE_APK_RAW" "$TARGET_APK"

if [[ ! -s "$TARGET_APK" ]]; then
  echo "ERROR: Exported APK is missing or empty at $TARGET_APK" >&2
  exit 4
fi

# Verify exported APK directly
"$APKSIGNER" verify "$TARGET_APK"

# 7. Cleanup previous APKs in APK/ ONLY after verification & export succeeded
find "$APK_DIR" -maxdepth 1 -type f -name '*.apk' ! -name "$TARGET_NAME" -delete

# 8. Persist release history independently of APK files
CERT_SHA256="$("$APKSIGNER" verify --print-certs "$TARGET_APK" | awk -F': ' '/SHA-256 digest:/ {print $2; exit}')"
APK_BYTES="$(wc -c < "$TARGET_APK" | tr -d '[:space:]')"
python3 - "$HISTORY_FILE" "$NEXT_CODE" "$NEXT_NAME" "$TARGET_NAME" "$APK_BYTES" "$CERT_SHA256" <<'PY'
import json, sys, datetime
path, code, name, filename, size, sha256 = sys.argv[1:7]
with open(path, "r", encoding="utf-8") as f:
    data = json.load(f)
data["currentVersionCode"] = int(code)
data["currentVersionName"] = name
data.setdefault("releases", []).append({
    "versionCode": int(code),
    "versionName": name,
    "filename": filename,
    "sizeBytes": int(size),
    "certSha256": sha256,
    "builtAtUtc": datetime.datetime.now(datetime.timezone.utc).isoformat()
})
with open(path, "w", encoding="utf-8") as f:
    json.dump(data, f, indent=2)
    f.write("\n")
PY

trap - ERR
echo "SUCCESS: Built and exported $TARGET_APK ($APK_BYTES bytes)"
