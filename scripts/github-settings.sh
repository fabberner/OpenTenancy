#!/bin/sh
# Settings of the public repository (requirement 106, decision 324), run once at the switch (docs/publication.md)
# and again whenever they should be restored. Needs the GitHub CLI logged in as an administrator of the repository.
#   scripts/github-settings.sh [--dry-run] [OWNER/REPO]      default: fabberner/OpenTenancy
# GitHub Pages of the product website are set in its own repository (ADR-065), WEBSITE_REPO, default
# fabberner/OpenTenancyWebsite. That repository stays private, so its Pages need GitHub Pro.
# Discussion categories cannot be set through the API; docs/publication.md lists them.
set -eu

dry_run=no
if [ "${1:-}" = --dry-run ]; then
    dry_run=yes
    shift
fi
repo=${1:-fabberner/OpenTenancy}
website_repo=${WEBSITE_REPO:-fabberner/OpenTenancyWebsite}
domain=opentenancy.org
root=$(cd "$(dirname "$0")/.." && pwd)

api() {
    # api METHOD PATH [JSON]
    if [ "$dry_run" = yes ]; then
        printf '%s %s %s\n' "$1" "$2" "${3:-}"
        return 0
    fi
    if [ -n "${3:-}" ]; then
        printf '%s' "$3" | gh api --method "$1" "$2" --input - > /dev/null
    else
        gh api --method "$1" "$2" > /dev/null
    fi
}

echo "Repository $repo"
# Features and the merge button: merge commits only (the history keeps the pull requests), branches deleted after
# the merge, issues and discussions on, wiki and projects off.
api PATCH "repos/$repo" '{"has_issues":true,"has_discussions":true,"has_wiki":false,"has_projects":false,
"allow_merge_commit":true,"allow_squash_merge":false,"allow_rebase_merge":false,"delete_branch_on_merge":true,
"allow_auto_merge":false,"web_commit_signoff_required":false}'
# Security reports in private (SECURITY.md) and Dependabot security updates.
api PUT "repos/$repo/private-vulnerability-reporting"
api PUT "repos/$repo/vulnerability-alerts"
api PUT "repos/$repo/automated-security-fixes"
# Workflows of outside contributors start only after approval (decision 324); forks never get secrets.
api PUT "repos/$repo/actions/permissions/fork-pr-contributor-approval" '{"approval_policy":"all_external_contributors"}'

echo "Labels"
grep -v '^#' "$root/.github/labels.tsv" | while IFS="$(printf '\t')" read -r name color description; do
    [ -n "$name" ] || continue
    body=$(printf '{"name":"%s","color":"%s","description":"%s"}' "$name" "$color" "$description")
    encoded=$(printf '%s' "$name" | sed 's/ /%20/g; s/:/%3A/g')
    if [ "$dry_run" = no ] && gh api "repos/$repo/labels/$encoded" > /dev/null 2>&1; then
        api PATCH "repos/$repo/labels/$encoded" "$body"
    else
        api POST "repos/$repo/labels" "$body"
    fi
done

echo "Pages on $domain ($website_repo)"
api POST "repos/$website_repo/pages" '{"build_type":"workflow"}' || true
# Without Pages the rest (branch protection) is still set.
if api PUT "repos/$website_repo/pages" "{\"cname\":\"$domain\",\"https_enforced\":true}"; then
    api PATCH "repos/$website_repo/actions/variables/WEBSITE_PAGES" '{"name":"WEBSITE_PAGES","value":"true"}' \
        || api POST "repos/$website_repo/actions/variables" '{"name":"WEBSITE_PAGES","value":"true"}'
else
    echo "Pages not set: a private repository needs GitHub Pro, and HTTPS the DNS records (docs/publication.md)." >&2
    echo "Run this script again afterwards." >&2
fi

echo "Branch protection of main"
# One check per workflow that always runs (requirement 106): "CI · result" sums up ci.yml, whose jobs run only for
# the changed areas; the CLA, the secret scan, the dependency scan (skipped without dependency changes) and the
# docs checks. Administrators may bypass, nobody may force-push or delete main.
api PUT "repos/$repo/branches/main/protection" '{
  "required_status_checks": {"strict": false, "contexts": [
    "CI · result", "CLA · signed", "Security · secrets", "Security · dependencies",
    "Help updated with the user interface", "Website updated with \"What'"'"'s new\""]},
  "enforce_admins": false,
  "required_pull_request_reviews": {"required_approving_review_count": 0},
  "restrictions": null,
  "allow_force_pushes": false,
  "allow_deletions": false
}'
echo "Done. Discussion categories (Q&A, Ideas, Announcements) are set by hand: Settings › Discussions."
