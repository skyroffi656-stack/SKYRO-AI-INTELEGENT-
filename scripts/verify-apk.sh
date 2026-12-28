#!/usr/bin/env bash
set -euo pipefail

# Verifies an Android APK file exists, checks its digital signature via apksigner,
# validates package ID and release certificate (when requested), and prints
# structured metadata (plus writes to $GITHUB_OUTPUT when present).

APK_PATH="${1:-}"
shift || true

EXPECTED_PACKAGE=""
REQUIRE_RELEASE_CERT=false

while [[ $# -gt 0 ]]; do
  case "$1" in
    --expected-package)
      EXPECTED_PACKAGE="${2:-}"
      shift 2
      ;;
    --require-release-cert)
      REQUIRE_RELEASE_CERT=true
      shift
      ;;
    *)
      echo "ERROR: Unknown argument: $1" >&2
      exit 2
      ;;
  esac
done

if [[ -z "$APK_PATH" || ! -f "$APK_PATH" ]]; then
  echo "ERROR: APK file not found at '${APK_PATH:-<empty>}'." >&2
  exit 1
fi

SIZE_BYTES="$(wc -c < "$APK_PATH" | tr -d ' ')"
if [[ "$SIZE_BYTES" -le 0 ]]; then
  echo "ERROR: APK file '${APK_PATH}' is empty (0 bytes)." >&2
  exit 1
fi

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK_ROOT" || ! -d "$SDK_ROOT" ]]; then
  echo "ERROR: Neither ANDROID_HOME nor ANDROID_SDK_ROOT points to a valid Android SDK directory." >&2
  exit 1
fi

BUILD_TOOLS_DIR="$(find "$SDK_ROOT/build-tools" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort -V | tail -n 1 || true)"
if [[ -z "$BUILD_TOOLS_DIR" ]]; then
  echo "ERROR: No Android build-tools installed under '$SDK_ROOT/build-tools'." >&2
  exit 1
fi

APKSIGNER="$BUILD_TOOLS_DIR/apksigner"
AAPT2="$BUILD_TOOLS_DIR/aapt2"

if [[ ! -x "$APKSIGNER" ]]; then
  echo "ERROR: apksigner not found or not executable at '$APKSIGNER'." >&2
  exit 1
fi

if [[ ! -x "$AAPT2" ]]; then
  echo "ERROR: aapt2 not found or not executable at '$AAPT2'." >&2
  exit 1
fi

echo "==> Verifying APK signature with apksigner..."
VERIFY_OUT="$("$APKSIGNER" verify --verbose --print-certs "$APK_PATH" 2>&1)" || {
  echo "ERROR: APK signature verification FAILED!" >&2
  echo "$VERIFY_OUT" >&2
  exit 1
}

echo "$VERIFY_OUT"

CERT_DN="$(printf '%s\n' "$VERIFY_OUT" | grep -m1 -E 'certificate DN:' | sed 's/^.*certificate DN: *//' || true)"
CERT_SHA256="$(printf '%s\n' "$VERIFY_OUT" | grep -m1 -E 'certificate SHA-256 digest:' | sed 's/^.*certificate SHA-256 digest: *//' || true)"

if [[ "$REQUIRE_RELEASE_CERT" == "true" ]]; then
  if [[ -z "$CERT_DN" ]]; then
    echo "ERROR: Could not read signing certificate DN from apksigner output." >&2
    exit 1
  fi
  if printf '%s' "$CERT_DN" | grep -qi 'CN=Android Debug'; then
    echo "ERROR: APK is signed with a DEBUG certificate ($CERT_DN), not a Release keystore!" >&2
    exit 1
  fi
fi

echo "==> Reading APK manifest metadata with aapt2..."
BADGING="$("$AAPT2" dump badging "$APK_PATH" 2>&1)" || {
  echo "ERROR: Failed to read APK metadata with aapt2." >&2
  echo "$BADGING" >&2
  exit 1
}

PACKAGE_LINE="$(printf '%s\n' "$BADGING" | grep -m1 '^package: ' || true)"
PACKAGE_ID="$(printf '%s' "$PACKAGE_LINE" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")"
VERSION_CODE="$(printf '%s' "$PACKAGE_LINE" | sed -n "s/.* versionCode='\([^']*\)'.*/\1/p")"
VERSION_NAME="$(printf '%s' "$PACKAGE_LINE" | sed -n "s/.* versionName='\([^']*\)'.*/\1/p")"

if [[ -z "$PACKAGE_ID" ]]; then
  echo "ERROR: Could not extract package ID from APK." >&2
  exit 1
fi

if [[ -n "$EXPECTED_PACKAGE" && "$PACKAGE_ID" != "$EXPECTED_PACKAGE" ]]; then
  echo "ERROR: Package ID mismatch! Expected '$EXPECTED_PACKAGE' but got '$PACKAGE_ID'." >&2
  exit 1
fi

SIZE_MIB="$(awk -v b="$SIZE_BYTES" 'BEGIN { printf "%.2f MiB", b / 1048576 }')"
SIZE_MB="$(awk -v b="$SIZE_BYTES" 'BEGIN { printf "%.2f MB", b / 1000000 }')"
BUILD_DATE_UTC="$(date -u '+%Y-%m-%d %H:%M UTC')"
SHA256_SUM="$(sha256sum "$APK_PATH" | awk '{print $1}')"

echo ""
echo "=== APK VERIFICATION PASSED ==="
echo "File:           $APK_PATH"
echo "Package ID:     $PACKAGE_ID"
echo "Version Name:   ${VERSION_NAME:-unknown}"
echo "Version Code:   ${VERSION_CODE:-unknown}"
echo "File Size:      $SIZE_MIB ($SIZE_MB / $SIZE_BYTES bytes)"
echo "Build Date:     $BUILD_DATE_UTC"
echo "APK SHA-256:    $SHA256_SUM"
echo "Cert DN:        ${CERT_DN:-unknown}"
echo "Cert SHA-256:   ${CERT_SHA256:-unknown}"

if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
  {
    echo "package_id=$PACKAGE_ID"
    echo "version_name=${VERSION_NAME:-unknown}"
    echo "version_code=${VERSION_CODE:-unknown}"
    echo "size_bytes=$SIZE_BYTES"
    echo "size_mib=$SIZE_MIB"
    echo "size_mb=$SIZE_MB"
    echo "build_date_utc=$BUILD_DATE_UTC"
    echo "sha256=$SHA256_SUM"
    echo "cert_sha256=${CERT_SHA256:-unknown}"
  } >> "$GITHUB_OUTPUT"
fi
