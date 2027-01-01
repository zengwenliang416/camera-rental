#!/usr/bin/env bash

is_http_status_acceptable() {
  local mode="$1"
  local status="$2"

  case "${mode}" in
    reachable)
      [[ "${status}" =~ ^[1-4][0-9][0-9]$ ]]
      ;;
    success)
      [[ "${status}" =~ ^[23][0-9][0-9]$ ]]
      ;;
    *)
      echo "[deploy][error] unknown health check mode: ${mode}" >&2
      return 2
      ;;
  esac
}

admin_entry_script() {
  local index_file="$1"

  sed -nE 's#.*src="(/admin/assets/[0-9a-f]{12}/[^"]+\.js)".*#\1#p' "${index_file}" \
    | head -n 1
}

validate_admin_index_markup() {
  local index_file="$1"
  local release_sha="${2:-}"
  local entry_script

  [ -f "${index_file}" ] || return 1
  ! grep -q '%VITE_' "${index_file}" || return 1
  grep -q 'src="/admin/logo.gif"' "${index_file}" || return 1
  entry_script="$(admin_entry_script "${index_file}")"
  [ -n "${entry_script}" ] || return 1
  if [ -n "${release_sha}" ]; then
    [[ "${entry_script}" == "/admin/assets/${release_sha:0:12}/"* ]] || return 1
  fi
}

validate_admin_artifact() {
  local index_file="$1"
  local release_sha="${2:-}"
  local artifact_dir
  local entry_script
  local entry_file

  validate_admin_index_markup "${index_file}" "${release_sha}" || return 1
  artifact_dir="$(cd "$(dirname "${index_file}")" && pwd)"
  entry_script="$(admin_entry_script "${index_file}")"
  entry_file="${artifact_dir}/${entry_script#/admin/}"
  [ -f "${entry_file}" ] && [ -f "${artifact_dir}/logo.gif" ]
}

validate_staff_artifact() {
  local artifact_dir="$1"
  local index_file="${artifact_dir}/index.html"
  local references
  local reference
  local relative_path
  local status=0

  if [ ! -f "${index_file}" ]; then
    echo "[deploy][error] staff artifact has no index.html: ${index_file}" >&2
    return 1
  fi
  references="$(
    grep -oE '(src|href)="[^"]*"' "${index_file}" \
      | sed -E 's/^(src|href)="(.*)"$/\2/' || true
  )"
  if [ -z "${references}" ]; then
    echo "[deploy][error] staff index.html references no local files: ${index_file}" >&2
    return 1
  fi
  while IFS= read -r reference; do
    if [[ "${reference}" != /staff/* ]]; then
      echo "[deploy][error] staff index.html references ${reference} outside /staff/; build the staff H5 with VITE_APP_PUBLIC_BASE=/staff/" >&2
      status=1
      continue
    fi
    relative_path="${reference#/staff/}"
    if [ ! -f "${artifact_dir}/${relative_path}" ]; then
      echo "[deploy][error] staff index.html references ${reference}, but ${relative_path} is missing from the artifact; rebuild the staff H5 and copy all of dist/build/h5" >&2
      status=1
    fi
  done <<< "${references}"
  return "${status}"
}

verify_return_registration_artifact() {
  local application_jar="$1"
  local rental_paths
  local rental_count
  local rental_path
  local ai_paths
  local ai_count
  local ai_path
  local verification_dir
  local rental_jar
  local ai_jar

  application_jar="$(
    cd "$(dirname "${application_jar}")"
    printf '%s/%s\n' "$(pwd)" "$(basename "${application_jar}")"
  )"
  rental_paths="$(
    jar tf "${application_jar}" \
      | grep -E '^BOOT-INF/lib/yudao-module-rental-biz-.*\.jar$' || true
  )"
  rental_count="$(
    printf '%s\n' "${rental_paths}" | sed '/^$/d' | wc -l | tr -d ' '
  )"
  if [ "${rental_count}" -ne 1 ]; then
    echo "[deploy][error] expected one rental module JAR, found ${rental_count}" >&2
    return 1
  fi
  ai_paths="$(
    jar tf "${application_jar}" \
      | grep -E '^BOOT-INF/lib/yudao-module-ai-.*\.jar$' || true
  )"
  ai_count="$(
    printf '%s\n' "${ai_paths}" | sed '/^$/d' | wc -l | tr -d ' '
  )"
  if [ "${ai_count}" -ne 1 ]; then
    echo "[deploy][error] expected one AI module JAR, found ${ai_count}" >&2
    return 1
  fi

  rental_path="${rental_paths}"
  ai_path="${ai_paths}"
  if ! zipinfo -l "${application_jar}" "${rental_path}" \
    | grep -Eq '[[:space:]]stor[[:space:]]'; then
    echo "[deploy][error] rental module JAR must be stored without compression" >&2
    return 1
  fi
  if ! zipinfo -l "${application_jar}" "${ai_path}" \
    | grep -Eq '[[:space:]]stor[[:space:]]'; then
    echo "[deploy][error] AI module JAR must be stored without compression" >&2
    return 1
  fi
  verification_dir="$(mktemp -d /tmp/camera-rental-jar-check.XXXXXX)"
  (
    cd "${verification_dir}"
    jar xf "${application_jar}" "${rental_path}" "${ai_path}"
  )
  rental_jar="${verification_dir}/${rental_path}"
  ai_jar="${verification_dir}/${ai_path}"

  if ! jar tf "${rental_jar}" \
    | grep -F 'AppReturnRegistrationController.class' >/dev/null; then
    rm -rf "${verification_dir}"
    echo "[deploy][error] customer return controller is missing from backend artifact" >&2
    return 1
  fi
  if ! jar tf "${rental_jar}" \
    | grep -F 'SellerRemarkAiFallbackService.class' >/dev/null; then
    rm -rf "${verification_dir}"
    echo "[deploy][error] seller remark AI fallback is missing from backend artifact" >&2
    return 1
  fi
  if ! jar tf "${ai_jar}" \
    | grep -F 'AiApiKeyController.class' >/dev/null; then
    rm -rf "${verification_dir}"
    echo "[deploy][error] AI module controllers are missing from backend artifact" >&2
    return 1
  fi

  rm -rf "${verification_dir}"
  echo "[deploy] customer return and AI backend artifacts verified"
}

verify_rental_routes() {
  local base_url="${1:-http://127.0.0.1:48080}"
  local public_status
  local admin_status

  public_status="$(
    curl -sS -o /dev/null -w '%{http_code}' --max-time 5 \
      -H 'Content-Type: application/json' \
      -X POST "${base_url}/app-api/rental/return-registration/simple-submit" \
      --data '{"orderNo":"","mobileLast4":"","machineCode":"","waybillNo":""}' || true
  )"
  admin_status="$(
    curl -sS -o /dev/null -w '%{http_code}' --max-time 5 \
      "${base_url}/admin-api/rental/xianyu/order/page?pageNo=1&pageSize=1" || true
  )"
  if [ "${public_status}" = "404" ] || [ "${admin_status}" = "404" ]; then
    echo "[deploy][error] rental routes are not registered" >&2
    return 1
  fi
  echo "[deploy] rental routes registered (public=${public_status}, admin=${admin_status})"
}

verify_static_frontend_route() {
  local url="$1"
  local resolve="${2:-}"
  local curl_args=(
    -k
    -sS
    -o /dev/null
    -w '%{http_code}'
    --max-time 10
  )
  local status

  if [ -n "${resolve}" ]; then
    curl_args+=(--resolve "${resolve}")
  fi
  status="$(curl "${curl_args[@]}" "${url}" || true)"
  if ! is_http_status_acceptable success "${status}"; then
    echo "[deploy][error] static frontend failed health check: ${url} (${status:-no response})" >&2
    return 1
  fi
  echo "[deploy] static frontend healthy (${status}): ${url}"
}

verify_admin_frontend_route() {
  local url="$1"
  local resolve="${2:-}"
  local html_file
  local entry_script
  local origin
  local html_status
  local asset_status
  local curl_args=(
    -k
    -sS
    --max-time 10
  )

  if [ -n "${resolve}" ]; then
    curl_args+=(--resolve "${resolve}")
  fi
  html_file="$(mktemp /tmp/camera-rental-admin-index.XXXXXX)"
  html_status="$(
    curl "${curl_args[@]}" -o "${html_file}" -w '%{http_code}' "${url}" || true
  )"
  if ! is_http_status_acceptable success "${html_status}" \
    || ! validate_admin_index_markup "${html_file}"; then
    rm -f "${html_file}"
    echo "[deploy][error] admin frontend HTML failed validation: ${url} (${html_status:-no response})" >&2
    return 1
  fi

  entry_script="$(admin_entry_script "${html_file}")"
  origin="$(printf '%s' "${url}" | sed -E 's#^(https?://[^/]+).*$#\1#')"
  asset_status="$(
    curl "${curl_args[@]}" -o /dev/null -w '%{http_code}' "${origin}${entry_script}" || true
  )"
  rm -f "${html_file}"
  if ! is_http_status_acceptable success "${asset_status}"; then
    echo "[deploy][error] admin entry asset failed health check: ${entry_script} (${asset_status:-no response})" >&2
    return 1
  fi
  echo "[deploy] admin frontend and entry asset healthy (${html_status}/${asset_status})"
}

release_link_target() {
  local current_link="$1"

  [ -e "${current_link}" ] || [ -L "${current_link}" ] || return 1
  readlink -f "${current_link}"
}

atomic_switch_release_link() {
  local current_link="$1"
  local release_dir="$2"
  local next_link="${current_link}.next.$$"

  if [ ! -d "${release_dir}" ]; then
    echo "[deploy][error] release directory not found: ${release_dir}" >&2
    return 1
  fi
  release_dir="$(cd "${release_dir}" && pwd -P)" || return 1

  unlink "${next_link}" >/dev/null 2>&1 || true
  ln -s "${release_dir}" "${next_link}" || return 1
  if mv -Tf "${next_link}" "${current_link}" 2>/dev/null; then
    return 0
  fi
  if mv -fh "${next_link}" "${current_link}" 2>/dev/null; then
    return 0
  fi

  unlink "${next_link}" >/dev/null 2>&1 || true
  echo "[deploy][error] failed to switch release link: ${current_link}" >&2
  return 1
}

restore_previous_release_link() {
  local current_link="$1"
  local previous_release_dir="$2"
  local failed_release_dir="$3"
  local active_release_dir

  if [ -z "${previous_release_dir}" ] || [ ! -d "${previous_release_dir}" ]; then
    echo "[deploy][error] no valid previous release is available for rollback" >&2
    return 1
  fi
  previous_release_dir="$(cd "${previous_release_dir}" && pwd -P)" || return 1
  failed_release_dir="$(cd "${failed_release_dir}" && pwd -P)" || return 1
  if [ "${previous_release_dir}" = "${failed_release_dir}" ]; then
    echo "[deploy][error] previous release matches the failed release" >&2
    return 1
  fi

  active_release_dir="$(release_link_target "${current_link}" 2>/dev/null || true)"
  if [ "${active_release_dir}" != "${failed_release_dir}" ]; then
    echo "[deploy][error] current release changed during rollback; refusing to overwrite it" >&2
    return 1
  fi

  atomic_switch_release_link "${current_link}" "${previous_release_dir}"
}

restart_release_services() {
  local release_dir="$1"
  local server_service="$2"
  local web_service="$3"
  local require_web_service="${4:-true}"

  if ! systemctl list-unit-files "${server_service}" >/dev/null 2>&1; then
    echo "[deploy][error] ${server_service} not found" >&2
    return 1
  fi
  echo "[deploy] restart ${server_service}"
  systemctl restart "${server_service}" || return 1

  if [ ! -f "${release_dir}/web/server/index.mjs" ]; then
    echo "[deploy] skip ${web_service}; web artifact not included"
    return 0
  fi
  if systemctl list-unit-files "${web_service}" >/dev/null 2>&1; then
    echo "[deploy] restart ${web_service}"
    systemctl restart "${web_service}" || return 1
    return 0
  fi
  if [ "${require_web_service}" = true ]; then
    echo "[deploy][error] ${web_service} not found" >&2
    return 1
  fi

  echo "[deploy][warn] skip ${web_service}; service not found during rollback" >&2
}

run_release_activation_with_rollback() {
  local current_link="$1"
  local previous_release_dir="$2"
  local release_dir="$3"
  local activation_callback="$4"
  local rollback_callback="$5"
  local activation_status=0
  local rollback_status=0

  if ! declare -F "${activation_callback}" >/dev/null; then
    echo "[deploy][error] activation callback not found: ${activation_callback}" >&2
    return 2
  fi
  if ! declare -F "${rollback_callback}" >/dev/null; then
    echo "[deploy][error] rollback callback not found: ${rollback_callback}" >&2
    return 2
  fi

  atomic_switch_release_link "${current_link}" "${release_dir}" || return
  "${activation_callback}" || activation_status=$?
  if [ "${activation_status}" -eq 0 ]; then
    echo "[deploy] release activation verified"
    return 0
  fi

  echo "[deploy][error] release activation failed with status ${activation_status}; restoring previous release" >&2
  restore_previous_release_link \
    "${current_link}" \
    "${previous_release_dir}" \
    "${release_dir}" || rollback_status=$?
  if [ "${rollback_status}" -eq 0 ]; then
    "${rollback_callback}" || rollback_status=$?
  fi

  if [ "${rollback_status}" -eq 0 ]; then
    echo "[deploy][rollback] previous release restored and verified"
  else
    echo "[deploy][rollback][error] failed release and rollback both require investigation" >&2
  fi
  return "${activation_status}"
}

dump_service_diagnostics() {
  local service="$1"

  systemctl --no-pager --full status "${service}" >&2 || true
  journalctl -u "${service}" -n 60 --no-pager >&2 || true
}

wait_for_service_http() {
  local service="$1"
  local url="$2"
  local mode="$3"
  local attempts="${4:-60}"
  local interval_seconds="${5:-2}"
  local stabilize_seconds="${6:-5}"
  local attempt
  local status

  for ((attempt = 1; attempt <= attempts; attempt++)); do
    if systemctl is-active --quiet "${service}"; then
      status="$(curl -sS -o /dev/null -w '%{http_code}' --max-time 5 "${url}" || true)"
      if is_http_status_acceptable "${mode}" "${status}"; then
        if [ "${stabilize_seconds}" != "0" ]; then
          sleep "${stabilize_seconds}"
        fi
        if systemctl is-active --quiet "${service}"; then
          status="$(curl -sS -o /dev/null -w '%{http_code}' --max-time 5 "${url}" || true)"
          if is_http_status_acceptable "${mode}" "${status}"; then
            echo "[deploy] ${service} healthy (${status})"
            return 0
          fi
        fi
      fi
    fi
    if [ "${attempt}" -lt "${attempts}" ]; then
      sleep "${interval_seconds}"
    fi
  done

  echo "[deploy][error] ${service} failed health check: ${url}" >&2
  dump_service_diagnostics "${service}"
  return 1
}
