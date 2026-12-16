#!/usr/bin/env bash
# The report of the monthly security check (.github/workflows/image-check.yml, issue #215).
#
#   image_check.sh count <trivy.json>   prints how many different problems a Trivy report holds
#   image_check.sh report               opens, updates or closes the issue that tells the owner
#
# `report` reads these environment variables:
#   LIVE_REPORT   Trivy JSON of the version that was checked
#   FRESH_REPORT  Trivy JSON of a trial image from `main` with today's updates (only read when
#                 LIVE_REPORT holds problems); empty when that build or its scan failed
#   VERSION       the version that was checked, without the v
#   IS_LIVE       `true` when that version is the live one, `false` for a trial by hand
#   OWNER         who is assigned, so that GitHub sends them an e-mail
#   REPO_URL      https://github.com/<owner>/<repo>
#
# The repo is public, so the texts hold numbers only: never a package, a CVE or the cloud project.
# Testable on purpose: ImageCheckScriptTest runs it with a stand-in for `gh`.
set -euo pipefail

TITLE="Security updates are waiting for the live app"

# One problem often touches several packages (libc6 and libc-bin, for example); count it once.
count() {
  jq '[.Results[]?.Vulnerabilities[]?.VulnerabilityID] | unique | length' "$1"
}

problems() {
  if [[ "$1" == 1 ]]; then echo "1 known problem"; else echo "$1 known problems"; fi
}

report() {
  local live fresh open body
  live=$(count "$LIVE_REPORT")
  # Outsiders can open issues in a public repo, but only the owner and workflows can label them.
  open=$(gh issue list --state open --label type:security --limit 100 --json number,title \
    --jq "[.[] | select(.title == \"$TITLE\")][0].number // empty")

  if [[ "$live" == 0 ]]; then
    echo "Version $VERSION has no known problem that is high or critical and has a fix."
    if [[ "$IS_LIVE" == true && -n "$open" ]]; then
      gh issue close "$open" --reason completed \
        --comment "Checked again: the live version (v$VERSION) has none of these problems any more."
      echo "Closed issue #$open."
    fi
    return
  fi

  if [[ -n "$FRESH_REPORT" ]]; then
    fresh=$(count "$FRESH_REPORT")
    echo "Version $VERSION: $(problems "$live"); a new build from main: $(problems "$fresh")."
  else
    fresh=unknown
    echo "Version $VERSION: $(problems "$live"); the trial build from main failed."
  fi

  body=$(mktemp)
  {
    if [[ "$IS_LIVE" == true ]]; then
      echo "The live version (v$VERSION) has **$(problems "$live")** rated high or critical for which a fix exists."
    else
      echo "**This is a trial, there is nothing to do.** Somebody started the check by hand for v$VERSION, which is not the live version. It has **$(problems "$live")** rated high or critical for which a fix exists. For the live version the text would go on like this:"
    fi
    echo
    if [[ "$fresh" == unknown ]]; then
      echo "Whether a release is enough is not known: the trial build from \`main\` failed."
    elif [[ "$fresh" == 0 ]]; then
      echo "A new build from \`main\` has none of them, so a release is all it takes."
    elif ((fresh < live)); then
      echo "A new build from \`main\` still has $(problems "$fresh"). A release helps; the rest needs a newer base image or library."
    else
      echo "**A release alone does not help:** a new build from \`main\` has $(problems "$fresh") too. They need a newer base image or library."
    fi
    echo
    echo "## What to do"
    if [[ "$fresh" == unknown ]]; then
      echo "- Run [Image check]($REPO_URL/actions/workflows/image-check.yml) again by hand. Often a download just broke off, and the next run says what to do. If it fails again, its log shows why \`main\` cannot be built."
    fi
    if [[ "$fresh" != unknown ]] && ((fresh > 0)); then
      echo "- Look through the [open Dependabot pull requests]($REPO_URL/pulls/app%2Fdependabot) and merge the ones that bring the fixes. Merging one releases the app."
    fi
    if [[ "$fresh" != unknown ]] && ((fresh < live)); then
      echo "- Open [Release]($REPO_URL/actions/workflows/release.yml), press **Run workflow**, leave the fields as they are and confirm. It rebuilds the app from \`main\` with today's updates and deploys it."
    fi
    echo "- The next monthly check closes this issue when the live version is clean. To check at once, run [Image check]($REPO_URL/actions/workflows/image-check.yml) by hand."
    echo
    echo "The details are in the [Security tab]($REPO_URL/security/code-scanning), which only people with write access can see."
  } >"$body"

  if [[ -n "$open" ]]; then
    gh issue comment "$open" --body-file "$body"
  else
    gh issue create --title "$TITLE" --assignee "$OWNER" \
      --label type:security --label area:infra --label priority:p1 --body-file "$body"
  fi
  rm -f "$body"
}

case "${1:-}" in
  count) count "$2" ;;
  report) report ;;
  *)
    echo "Usage: image_check.sh count <trivy.json> | report" >&2
    exit 2
    ;;
esac
