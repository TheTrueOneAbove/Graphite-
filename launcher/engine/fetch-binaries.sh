#!/usr/bin/env bash
# Fetches the prebuilt native libraries and the LWJGL/GLFW classes jar that match the vendored C sources.
# Everything comes from one pinned PojavLauncher commit so the JNI bridge, LWJGL natives and jar stay in step.
# Output goes to engine/vendor/ (git-ignored). Without it the app still builds, but the game engine is reported missing.
set -euo pipefail

POJAV_REPO="${POJAV_REPO:-https://github.com/PojavLauncherTeam/PojavLauncher}"
POJAV_COMMIT="b12ad048157b3aa255d078c235dd4571e1900309"
# Local checkout to reuse instead of cloning (optional).
POJAV_SRC="${POJAV_SRC:-}"

here="$(cd "$(dirname "$0")" && pwd)"
out="$here/vendor"
abi="arm64-v8a"

if [ -z "$POJAV_SRC" ]; then
  tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
  git -C "$tmp" init -q src
  git -C "$tmp/src" remote add origin "$POJAV_REPO"
  GIT_LFS_SKIP_SMUDGE=1 git -C "$tmp/src" fetch -q --depth 1 origin "$POJAV_COMMIT"
  git -C "$tmp/src" checkout -q FETCH_HEAD
  POJAV_SRC="$tmp/src"
fi

app="$POJAV_SRC/app_pojavlauncher/src/main"
rm -rf "$out"; mkdir -p "$out/jniLibs/$abi" "$out/assets/components/lwjgl3"

# Only what the game needs. (Zink/Turnip libraries are left out until those renderers are wired up.)
for lib in libgl4es_114.so liblwjgl.so liblwjgl_opengl.so liblwjgl_stb.so liblwjgl_nanovg.so liblwjgl_tinyfd.so \
           libopenal.so libfreetype.so libjnidispatch.so libunpack200.so; do
  cp "$app/jniLibs/$abi/$lib" "$out/jniLibs/$abi/$lib"
done
cp "$app/assets/components/lwjgl3/lwjgl-glfw-classes.jar" "$out/assets/components/lwjgl3/"
cp "$app/assets/components/lwjgl3/version" "$out/assets/components/lwjgl3/"

# Refuse Git LFS pointer stubs: they are tiny text files that would crash at dlopen time.
for f in "$out"/jniLibs/$abi/*.so "$out"/assets/components/lwjgl3/*.jar; do
  if [ "$(stat -c %s "$f")" -lt 2000 ]; then echo "Looks like an LFS pointer, not a real file: $f" >&2; exit 1; fi
done
echo "$POJAV_COMMIT" > "$out/POJAV_COMMIT"
sha256sum "$out"/jniLibs/$abi/*.so "$out"/assets/components/lwjgl3/*.jar > "$out/SHA256SUMS"
echo "Engine binaries ready in $out"
