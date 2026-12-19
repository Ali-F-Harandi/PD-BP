#!/bin/bash
# Sets up gitlab.com/pokedaisy/pokedaisy the way the GitHub repo was guarded (docs/RELEASING.md, "Collaborators"), and
# registers the three CI runners on this Mac (.gitlab-ci.yml). Safe to run again: each step checks what's there first.
#
# Run it yourself, in your own terminal, with a personal access token that has the `api` scope
# (gitlab.com > Preferences > Access tokens; give it a short expiry and revoke it after):
#   read -rs GITLAB_TOKEN && export GITLAB_TOKEN    # paste the token, then Enter
#   scripts/gitlab_setup.sh                          # everything
#   scripts/gitlab_setup.sh protect                  # only the protections
#   scripts/gitlab_setup.sh runners                  # only the runners
# Needs gitlab-runner (brew install gitlab-runner) for the runners, and Docker Desktop running for the Docker one.
#
# What it sets (GitLab Free; the parts marked Premium are tried and skipped when the plan doesn't have them):
#   - main, dev and ci/*: protected, push and merge for Maintainers only (collaborators get Developer: they push their
#     own branches and open merge requests, never merge), no force pushes; Premium: code owner approval on main / dev.
#   - every tag protected, created by Maintainers only (a v* tag starts a release).
#   - no shared runners (no job may run on GitLab's machines, nor spend its minutes), pipeline variables by Maintainers
#     only, the job token reaching this project only.
#   - the production environment (PUBLISH) deployable by Maintainers only (Premium: protected environments).
#   - two protected runners on this Mac: pokedaisy-mac (shell) and pokedaisy-docker (Docker), each refusing every job
#     scripts/gitlab_runner_check.sh doesn't pass.
set -euo pipefail

PROJECT_PATH="${GITLAB_PROJECT:-pokedaisy/pokedaisy}"
API="${GITLAB_API:-https://gitlab.com/api/v4}"
: "${GITLAB_TOKEN:?export GITLAB_TOKEN first (a personal access token with the api scope)}"
REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RUNNER_DIR="$HOME/.gitlab-runner"
CHECK="$RUNNER_DIR/pokedaisy_job_check.sh"
ROM_DIR="${POKEDAISY_ROM_DIR:-$HOME/Downloads/Game ROMs & Emulation/gba}"
what="${1:-all}"

pid="$(python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1],safe=""))' "$PROJECT_PATH")"

# api METHOD PATH [curl args...]: prints the body, fails on an HTTP error unless TOLERATE=1.
api() {
    local method="$1" path="$2"; shift 2
    local out code
    out="$(mktemp)"
    code="$(curl -sS -o "$out" -D "$out.h" -w '%{http_code}' -X "$method" -H "PRIVATE-TOKEN: $GITLAB_TOKEN" "$API$path" "$@")"
    if [ "$code" = 429 ]; then
        # GitLab counts a request whose token it doesn't accept as unauthenticated traffic from this address.
        echo "!! GitLab's rate limit ($(sed -n 's/^ratelimit-name: //Ip' "$out.h" | tr -d '\r'), resets $(sed -n 's/^ratelimit-resettime: //Ip' "$out.h" | tr -d '\r')). If it says unauthenticated, GitLab didn't take the token." >&2
        rm -f "$out" "$out.h"; exit 1
    fi
    rm -f "$out.h"
    if [ "${code:0:1}" != 2 ] && [ "${TOLERATE:-0}" != 1 ]; then
        echo "!! $method $path: HTTP $code: $(head -c 300 "$out")" >&2
        rm -f "$out"; return 1
    fi
    cat "$out"; rm -f "$out"
    [ "${code:0:1}" = 2 ]
}

protect_branch() {
    local name="$1" enc
    enc="$(python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1],safe=""))' "$name")"
    TOLERATE=1 api DELETE "/projects/$pid/protected_branches/$enc" >/dev/null || true
    api POST "/projects/$pid/protected_branches" \
        --data-urlencode "name=$name" -d push_access_level=40 -d merge_access_level=40 \
        -d unprotect_access_level=40 -d allow_force_push=false >/dev/null
    echo "protected branch $name: push and merge by Maintainers, no force push"
    if [ "$name" = main ] || [ "$name" = dev ]; then
        if TOLERATE=1 api PATCH "/projects/$pid/protected_branches/$enc" -d code_owner_approval_required=true >/dev/null 2>&1; then
            echo "  code owner approval required (Premium)"
        else
            echo "  code owner approval: not on this plan (Premium), skipped"
        fi
    fi
}

check_token() {
    local who
    local code
    code="$(curl -s -o /dev/null -w '%{http_code}' -H "PRIVATE-TOKEN: $GITLAB_TOKEN" "$API/user")"
    case "$code" in
        200) ;;
        401) echo "GitLab answered 401: it doesn't know this token (mistyped, revoked or expired). Make a personal access token"
             echo "under Preferences > Access tokens, signed in as the project's owner, with the api scope."; exit 1 ;;
        403) echo "GitLab answered 403: the token is valid but lacks the api scope. Make one with the api scope."; exit 1 ;;
        429) echo "GitLab's rate limit (429): wait a few minutes and run this again."; exit 1 ;;
        *) echo "GitLab answered $code to the token check"; exit 1 ;;
    esac
    case "$GITLAB_TOKEN" in glpat-*) ;; *) echo "(the token doesn't start with glpat-: it may not be a personal access token)";; esac
    who="$(api GET /user)"
    echo "signed in as $(printf '%s' "$who" | python3 -c 'import json,sys;print(json.load(sys.stdin)["username"])')"
    api GET "/projects/$pid" >/dev/null || { echo "can't read $PROJECT_PATH with this token"; exit 1; }
}

protect() {
    for b in main dev 'ci/*'; do protect_branch "$b"; done

    TOLERATE=1 api DELETE "/projects/$pid/protected_tags/%2A" >/dev/null || true
    api POST "/projects/$pid/protected_tags" -d 'name=*' -d create_access_level=40 >/dev/null
    echo "protected tags *: created by Maintainers only"

    api PUT "/projects/$pid" -d shared_runners_enabled=false -d restrict_user_defined_variables=true \
        -d ci_pipeline_variables_minimum_override_role=maintainer -d auto_cancel_pending_pipelines=enabled \
        -d ci_forward_deployment_enabled=true -d keep_latest_artifact=true -d visibility=public >/dev/null
    echo "project: no shared runners, pipeline variables by Maintainers only, older deploy jobs refused"
    TOLERATE=1 api PATCH "/projects/$pid/job_token_scope" -H 'Content-Type: application/json' \
        --data '{"enabled":true}' >/dev/null && echo "job token: this project only" || echo "job token scope: left as it is"

    TOLERATE=1 api POST "/projects/$pid/environments" -d name=production -d external_url=https://pokedaisy.com >/dev/null || true
    if TOLERATE=1 api POST "/projects/$pid/protected_environments" -H 'Content-Type: application/json' \
        --data '{"name":"production","deploy_access_levels":[{"access_level":40}]}' >/dev/null 2>&1; then
        echo "environment production: deployed by Maintainers only (Premium)"
    else
        echo "environment production: protected environments are Premium, skipped (PUBLISH is still a manual job on a protected tag)"
    fi
}

# register NAME EXECUTOR TAGS [gitlab-runner register args...]
register() {
    local name="$1" executor="$2" tags="$3"; shift 3
    if [ -f "$RUNNER_DIR/config.toml" ] && grep -q "name = \"$name\"" "$RUNNER_DIR/config.toml"; then
        echo "runner $name: already in $RUNNER_DIR/config.toml"; return
    fi
    local created token
    created="$(api POST /user/runners -d runner_type=project_type -d "project_id=$(api GET "/projects/$pid" | python3 -c 'import json,sys;print(json.load(sys.stdin)["id"])')" \
        --data-urlencode "description=$name" --data-urlencode "tag_list=$tags" -d run_untagged=false -d locked=true \
        -d access_level=ref_protected -d maximum_timeout=10800)"
    token="$(printf '%s' "$created" | python3 -c 'import json,sys;print(json.load(sys.stdin)["token"])')"
    gitlab-runner register --non-interactive --url https://gitlab.com --token "$token" --name "$name" \
        --executor "$executor" "$@" >/dev/null
    echo "runner $name: registered ($executor, tags $tags, protected refs only)"
}

runners() {
    command -v gitlab-runner >/dev/null || { echo "install gitlab-runner first: brew install gitlab-runner"; exit 1; }
    mkdir -p "$RUNNER_DIR"
    cp "$REPO_ROOT/scripts/gitlab_runner_check.sh" "$CHECK" && chmod 755 "$CHECK"
    [ -d "$ROM_DIR" ] || echo "!! $ROM_DIR doesn't exist: the release's ROM tests will fail until POKEDAISY_ROM_DIR is right"

    register pokedaisy-mac shell pokedaisy-mac \
        --shell bash --builds-dir "$HOME/gitlab-builds" --cache-dir "$HOME/gitlab-builds/.cache" \
        --env "POKEDAISY_ROM_DIR=$ROM_DIR" --env "PATH=/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin" \
        --pre-build-script "bash $CHECK"
    # The iOS simulator's own runner (ios-launch): a simulator boot never queues behind, or beside, a build on pokedaisy-mac.
    register pokedaisy-sim shell pokedaisy-sim \
        --shell bash --builds-dir "$HOME/gitlab-builds" --cache-dir "$HOME/gitlab-builds/.cache" \
        --env "PATH=/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin" \
        --pre-build-script "bash $CHECK"
    register pokedaisy-docker docker pokedaisy-docker \
        --docker-image ubuntu:24.04 --docker-volumes "$CHECK:/pokedaisy_job_check.sh:ro" \
        --pre-build-script "bash /pokedaisy_job_check.sh"

    # One job at a time per runner, all of them at once (the Mac is also where everything else gets built). Never
    # lowered: the config can hold other projects' runners too (the cloud repo's), each needing its own place.
    python3 - "$RUNNER_DIR/config.toml" <<'PY'
import re, sys
p = sys.argv[1]; s = open(p).read()
m = re.search(r'(?m)^concurrent = (\d+)', s)
want = max(3, len(re.findall(r'(?m)^\[\[runners\]\]', s)), int(m.group(1)) if m else 0)
s = re.sub(r'(?m)^concurrent = \d+', f'concurrent = {want}', s)
s = re.sub(r'(?m)^(\[\[runners\]\]\n)(?!  limit)', r'\1  limit = 1\n', s)
open(p, 'w').write(s)
PY
    brew services restart gitlab-runner >/dev/null 2>&1 || gitlab-runner restart || true
    echo "runners started (brew services). Give gitlab-runner Full Disk Access in System Settings > Privacy & Security,"
    echo "or the ROM tests can't read $ROM_DIR (macOS keeps background services out of Downloads)."
}

check_token
case "$what" in
    all) protect; runners ;;
    protect) protect ;;
    runners) runners ;;
    *) echo "usage: $0 [all|protect|runners]"; exit 1 ;;
esac
