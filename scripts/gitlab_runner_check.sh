#!/bin/bash
# The Mac runners' pre_build_script: refuses every job but the owner's on a protected branch or tag of
# pokedaisy/pokedaisy (GitLab's twin of scripts/runner_job_check.sh, which did this for GitHub's ROM runner).
#
# The runners are registered as protected runners already (they only take protected refs, which only maintainers push);
# this is the second lock, in case a setting changes. It runs before the job's own script, so a job can't skip it.
# Install (scripts/gitlab_setup.sh does it): copy it out of the checkout, where a job could rewrite it,
#   cp scripts/gitlab_runner_check.sh ~/.gitlab-runner/pokedaisy_job_check.sh
# and name it as each runner's pre_build_script in ~/.gitlab-runner/config.toml:
#   pre_build_script = "bash ~/.gitlab-runner/pokedaisy_job_check.sh"   (the Docker runner: the file is mounted in, see
#   gitlab_setup.sh; inside a container the script is read from /pokedaisy_job_check.sh)
set -u

PROJECT=pokedaisy/pokedaisy
OWNERS=" ${POKEDAISY_RUNNER_OWNERS:-lidor-pokedaisy} "

refuse() {
    echo "This runner only takes the owner's jobs on $PROJECT's protected branches and tags: $1"
    exit 1
}

[ "${CI_PROJECT_PATH:-}" = "$PROJECT" ] || refuse "project ${CI_PROJECT_PATH:-?}"
[ "${CI_COMMIT_REF_PROTECTED:-}" = true ] || refuse "ref ${CI_COMMIT_REF_NAME:-?} isn't protected"
[ "${CI_PIPELINE_SOURCE:-}" != merge_request_event ] || refuse "a merge request pipeline"
case "$OWNERS" in
    *" ${GITLAB_USER_LOGIN:-?} "*) ;;
    *) refuse "started by ${GITLAB_USER_LOGIN:-?}" ;;
esac
exit 0
