#!/usr/bin/env bash
set -euo pipefail
B=https://packages.termux.dev/apt/termux-main
AAPT2_VER="37.0.0"
AAPT2_BASE="https://github.com/lzhiyong/android-sdk-tools/releases/download/${AAPT2_VER}"

for pair in aarch64:arm64-v8a arm:armeabi-v7a; do
  arch=${pair%:*}
  abi=${pair#*:}
  out=$PWD/app/src/main/jniLibs/$abi
  t=$(mktemp -d)
  mkdir -p "$out"

  curl -fsSL "$B/dists/stable/main/binary-$arch/Packages" -o "$t/idx"
  for p in proot libtalloc libandroid-shmem; do
    read -r file sum < <(awk -v p=$p 'BEGIN{RS=""; FS="\n"} $1=="Package: "p {for(i=1;i<=NF;i++){split($i,a,": "); if(a[1]=="Filename")f=a[2]; if(a[1]=="SHA256")s=a[2]}; print f, s}' "$t/idx")
    curl -fsSL "$B/$file" -o "$t/$p.deb"
    echo "$sum  $t/$p.deb" | sha256sum -c
    dpkg-deb -x "$t/$p.deb" "$t/x"
  done
  u=$t/x/data/data/com.termux/files/usr
  cp "$u/bin/proot" "$out/libproot.so"
  cp "$u/libexec/proot/loader" "$out/libprootloader.so"
  cp -L "$u/lib/libtalloc.so.2" "$out/libtalloc.so"
  cp -L "$u/lib/libandroid-shmem.so" "$out/"

  # Static aapt2 binary (needed because Google Linux build-tools ship x86_64 aapt2)
  if [[ "$arch" == "aarch64" ]]; then
    aapt2_zip="android-sdk-tools-static-aarch64.zip"
    aapt2_sha="f6a4783f86e4edb164df6e5444681f817039f5a75f626299e55904e82795e234"
  else
    aapt2_zip="android-sdk-tools-static-arm.zip"
    aapt2_sha="2457193a5544107d8abbe2286bad2bf8a9ebc7e5aa1464598a827462fd1ca3d6"
  fi
  curl -fsSL "${AAPT2_BASE}/${aapt2_zip}" -o "$t/aapt2.zip"
  echo "${aapt2_sha}  $t/aapt2.zip" | sha256sum -c
  unzip -q -o "$t/aapt2.zip" "build-tools/aapt2" -d "$t/aapt2"
  install -m 0755 "$t/aapt2/build-tools/aapt2" "$out/libaapt2.so"

  rm -rf "$t"
done
ls -lh app/src/main/jniLibs/arm64-v8a/libaapt2.so app/src/main/jniLibs/armeabi-v7a/libaapt2.so
