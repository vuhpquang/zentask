d=$(mktemp -d) || exit 1
trap 'rm -rf "$d"' EXIT
cp -- "$1" "$d/zentask.deb" && printf '%s  %s\n' "$2" "$d/zentask.deb" | sha256sum -c --status - && apt-get install -y "$d/zentask.deb"
