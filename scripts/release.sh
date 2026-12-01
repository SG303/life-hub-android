#!/usr/bin/env bash
# Prepares a release on the current branch (see "Release" in AGENTS.md):
#   scripts/release.sh <major|minor|patch>  bumps lifehub.version in gradle.properties
#                                           and moves the [Unreleased] entries of
#                                           CHANGELOG.md into a dated section.
#   scripts/release.sh notes                prints the CHANGELOG.md section of the
#                                           current version (CI uses it as release notes).
# Tags and GitHub releases are created by CI after the merge, never by hand.
set -euo pipefail

cd "$(dirname "$0")/.."
repo_url="https://github.com/SG303/life-hub-android"

die() {
	echo "release.sh: $*" >&2
	exit 1
}

current=$(sed -n 's/^lifehub\.version=//p' gradle.properties)
[[ $current =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "lifehub.version in gradle.properties is not MAJOR.MINOR.PATCH"

section() {
	# Lines of one CHANGELOG.md section, without leading or trailing blank lines.
	awk -v heading="$1" '
		index($0, heading) == 1 { found = 1; next }
		found && /^## \[/ { exit }
		found { lines[++n] = $0 }
		END {
			first = 1; while (first <= n && lines[first] ~ /^[[:space:]]*$/) first++
			last = n; while (last >= first && lines[last] ~ /^[[:space:]]*$/) last--
			for (i = first; i <= last; i++) print lines[i]
		}
	' CHANGELOG.md
}

case "${1:-}" in
notes)
	notes=$(section "## [$current]")
	[[ -n $notes ]] || die "CHANGELOG.md has no section for $current"
	printf '%s\n' "$notes"
	exit 0
	;;
major | minor | patch) ;;
*)
	echo "usage: scripts/release.sh <major|minor|patch|notes>" >&2
	exit 2
	;;
esac

[[ -n $(section "## [Unreleased]") ]] || die "CHANGELOG.md has no entries under [Unreleased]"

IFS=. read -r major minor patch <<<"$current"
case "$1" in
major) next="$((major + 1)).0.0" ;;
minor) next="$major.$((minor + 1)).0" ;;
patch) next="$major.$minor.$((patch + 1))" ;;
esac
today=$(TZ=Europe/Zurich date +%F)

if [[ $current == 0.0.0 ]]; then
	next_link="[$next]: $repo_url/releases/tag/v$next"
else
	next_link="[$next]: $repo_url/compare/v$current...v$next"
fi

tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT
awk -v next_version="$next" -v today="$today" -v unreleased_link="[Unreleased]: $repo_url/compare/v$next...HEAD" -v next_link="$next_link" '
	/^\[Unreleased\]: / { next }
	/^\[[0-9]+\.[0-9]+\.[0-9]+\]: / { links[++n] = $0; next }
	{ body[++m] = $0 }
	$0 == "## [Unreleased]" { body[++m] = ""; body[++m] = "## [" next_version "] - " today }
	END {
		while (m > 0 && body[m] ~ /^[[:space:]]*$/) m--
		for (i = 1; i <= m; i++) print body[i]
		print ""
		print unreleased_link
		print next_link
		for (i = 1; i <= n; i++) print links[i]
	}
' CHANGELOG.md >"$tmp"
cat "$tmp" >CHANGELOG.md
sed -i "s/^lifehub\.version=.*/lifehub.version=$next/" gradle.properties

echo "Prepared v$next. Commit gradle.properties and CHANGELOG.md with the change."
