#!/usr/bin/env bash
set -euo pipefail

app=$1
id=satteri-playground
data=${XDG_DATA_HOME:-"$HOME/.local/share"}
[[ $data = /* ]] || data="$HOME/.local/share"
target="$data/$id"
launcher="$data/applications/$id.desktop"
theme="$data/icons/hicolor"

if [[ -e $target && ! -f $target/.playground-install ]]; then
    echo "Refusing to replace unmanaged directory: $target" >&2
    exit 1
fi

mkdir -p "$target" "$data/applications"
cp -a --remove-destination "$app/." "$target/"
touch "$target/.playground-install"
install -Dm644 "$app/lib/$id.png" "$theme/512x512/apps/$id.png"

# Escape quoted Exec arguments first, then desktop-entry string escapes.
icon="$target/lib/$id.png"
exe="$target/bin/$id"
exe=${exe//\\/\\\\}
exe=${exe//\"/\\\"}
exe=${exe//\$/\\\$}
exe=${exe//\`/\\\`}
exe=${exe//%/%%}
cat > "$launcher" <<DESKTOP
[Desktop Entry]
Type=Application
Name=Satteri Playground
Comment=Preview Markdown and inspect syntax trees
Exec="${exe//\\/\\\\}"
Icon=${icon//\\/\\\\}
StartupWMClass=$id
Terminal=false
Categories=Development;
DESKTOP

if command -v gtk-update-icon-cache >/dev/null; then
    gtk-update-icon-cache -qtf "$theme"
fi
