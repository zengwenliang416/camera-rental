#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=../deployment-runtime-lib.sh
source "${script_dir}/../deployment-runtime-lib.sh"
# shellcheck source=../incremental-build-lib.sh
source "${script_dir}/../incremental-build-lib.sh"

test_dir="$(mktemp -d /tmp/camera-rental-incremental-test.XXXXXX)"
trap 'rm -rf "${test_dir}"' EXIT

assert_success() {
  local message="$1"
  shift
  if ! "$@"; then
    echo "FAIL: ${message}" >&2
    exit 1
  fi
}

assert_failure() {
  local message="$1"
  shift
  if "$@"; then
    echo "FAIL: ${message}" >&2
    exit 1
  fi
}

stderr_to() {
  local stderr_file="$1"
  shift
  "$@" 2> "${stderr_file}"
}

changed_files="${test_dir}/changed-files.txt"
cat > "${changed_files}" <<'EOF'
camera-rental-admin/src/App.vue
docs/deployment.md
EOF

assert_success "admin changes should trigger the admin build" \
  component_changed admin "${changed_files}"
assert_failure "server should remain reusable for admin-only changes" \
  component_changed server "${changed_files}"
assert_failure "source-only changes should not invalidate dependencies" \
  dependency_inputs_changed admin "${changed_files}"

global_changed_files="${test_dir}/global-changed-files.txt"
cat > "${global_changed_files}" <<'EOF'
ops/github-deploy/server-build-deploy.sh
EOF
assert_success "build script changes should invalidate admin artifacts" \
  component_changed admin "${global_changed_files}"
assert_success "build script changes should invalidate schedule center artifacts" \
  component_changed schedule-center "${global_changed_files}"
assert_success "build script changes should invalidate server artifacts" \
  component_changed server "${global_changed_files}"

cat >> "${changed_files}" <<'EOF'
camera-rental-admin/pnpm-lock.yaml
EOF
assert_success "lockfile changes should invalidate dependencies" \
  dependency_inputs_changed admin "${changed_files}"

schedule_changed_files="${test_dir}/schedule-changed-files.txt"
cat > "${schedule_changed_files}" <<'EOF'
camera-rental-schedule-center/pnpm-lock.yaml
EOF
assert_success "schedule center pnpm lockfile changes should invalidate dependencies" \
  dependency_inputs_changed schedule-center "${schedule_changed_files}"

release_dir="${test_dir}/release"
mkdir -p "${release_dir}/server"
touch "${release_dir}/server/yudao-server.jar"
assert_success "server artifact should be detected" \
  component_artifact_available "${release_dir}" server
assert_failure "missing web artifact should force a web build" \
  component_artifact_available "${release_dir}" web

project_dir="${test_dir}/camera-rental-admin"
mkdir -p "${project_dir}/node_modules"
printf '{"name":"admin"}\n' > "${project_dir}/package.json"
printf 'lockfileVersion: 9\n' > "${project_dir}/pnpm-lock.yaml"

assert_failure "dependencies without a fingerprint stamp are not reusable" \
  dependencies_are_current "${project_dir}" admin
write_dependency_stamp "${project_dir}" admin
assert_success "matching dependency fingerprints should be reusable" \
  dependencies_are_current "${project_dir}" admin
printf '{"name":"admin","version":"2"}\n' > "${project_dir}/package.json"
assert_failure "manifest changes should invalidate dependency reuse" \
  dependencies_are_current "${project_dir}" admin

artifact_dir="${test_dir}/admin-artifact"
mkdir -p "${artifact_dir}/assets/0123456789ab"
touch "${artifact_dir}/assets/0123456789ab/index-good.js" "${artifact_dir}/logo.gif"
cat > "${artifact_dir}/index.html" <<'EOF'
<title>相机租赁管理后台</title>
<script type="module" src="/admin/assets/0123456789ab/index-good.js"></script>
<img src="/admin/logo.gif" alt="Logo" />
EOF
assert_success "release-scoped admin artifact should pass validation" \
  validate_admin_artifact "${artifact_dir}/index.html" "0123456789abcdef0123456789abcdef01234567"
release_dir="${test_dir}/release"
mkdir -p "${release_dir}/admin"
cp -R "${artifact_dir}/." "${release_dir}/admin/"
assert_success "valid admin artifacts should be reusable" \
  component_artifact_available "${release_dir}" admin

cat > "${artifact_dir}/index.html" <<'EOF'
<title>相机租赁管理后台</title>
<script type="module" src="/admin/assets/index-stale.js"></script>
<img src="/admin/logo.gif" alt="Logo" />
EOF
assert_failure "unversioned admin artifact should fail release validation" \
  validate_admin_artifact "${artifact_dir}/index.html" "0123456789abcdef0123456789abcdef01234567"
cp "${artifact_dir}/index.html" "${release_dir}/admin/index.html"
assert_failure "invalid admin artifacts must not be reused" \
  component_artifact_available "${release_dir}" admin

cat > "${artifact_dir}/index.html" <<'EOF'
<title>%VITE_APP_TITLE%</title>
<script type="module" src="/assets/index-bad.js"></script>
<img src="/logo.gif" alt="Logo" />
EOF
assert_failure "root-scoped admin artifact should fail validation" \
  validate_admin_artifact "${artifact_dir}/index.html" "0123456789abcdef0123456789abcdef01234567"

cat > "${artifact_dir}/index.html" <<'EOF'
<title>相机租赁管理后台</title>
<script type="module" src="/admin/assets/0123456789ab/missing.js"></script>
<img src="/admin/logo.gif" alt="Logo" />
EOF
assert_failure "missing admin entry assets should fail validation" \
  validate_admin_artifact "${artifact_dir}/index.html" "0123456789abcdef0123456789abcdef01234567"

staff_dir="${test_dir}/staff-artifact"
mkdir -p "${staff_dir}/assets"
touch "${staff_dir}/assets/uni.0a1b2c3d.css" "${staff_dir}/assets/favicon-Ab12.ico" \
  "${staff_dir}/assets/index-Cd34.js" "${staff_dir}/assets/index-Ef56.css"
cat > "${staff_dir}/index.html" <<'EOF'
<link rel="stylesheet" href="/staff/assets/uni.0a1b2c3d.css">
<link rel="shortcut icon" href="/staff/assets/favicon-Ab12.ico" type="image/x-icon" />
<script type="module" crossorigin src="/staff/assets/index-Cd34.js"></script>
<link rel="stylesheet" crossorigin href="/staff/assets/index-Ef56.css">
EOF
assert_success "staff artifact scoped to /staff/ should pass validation" \
  validate_staff_artifact "${staff_dir}"
mkdir -p "${release_dir}/staff"
cp -R "${staff_dir}/." "${release_dir}/staff/"
assert_success "valid staff artifacts should be reusable" \
  component_artifact_available "${release_dir}" staff

cat > "${staff_dir}/index.html" <<'EOF'
<link rel="stylesheet" href="/assets/uni.0a1b2c3d.css">
<script type="module" crossorigin src="/assets/index-Cd34.js"></script>
EOF
assert_failure "root-scoped staff artifact should fail validation" \
  stderr_to "${test_dir}/staff-error.txt" validate_staff_artifact "${staff_dir}"
grep -q 'VITE_APP_PUBLIC_BASE=/staff/' "${test_dir}/staff-error.txt" || {
  echo "FAIL: root-scoped staff error should say how to fix the build" >&2
  exit 1
}
cp "${staff_dir}/index.html" "${release_dir}/staff/index.html"
assert_failure "root-scoped staff artifacts must not be reused" \
  component_artifact_available "${release_dir}" staff

cat > "${staff_dir}/index.html" <<'EOF'
<link rel="stylesheet" href="/staff/assets/uni.0a1b2c3d.css">
<script type="module" crossorigin src="/staff/assets/index-missing.js"></script>
EOF
assert_failure "staff artifact missing a referenced file should fail validation" \
  stderr_to /dev/null validate_staff_artifact "${staff_dir}"

echo "incremental build helper tests passed"
