#!/usr/bin/env bash
set -euo pipefail
B=https://packages.termux.dev/apt/termux-main
for pair in aarch64:arm64-v8a arm:armeabi-v7a; do
  arch=${pair%:*}; out=$PWD/app/src/main/jniLibs/${pair#*:}; t=$(mktemp -d); mkdir -p $out
  curl -fsSL $B/dists/stable/main/binary-$arch/Packages -o $t/idx
  for p in proot libtalloc libandroid-shmem; do
    read -r file sum < <(awk -v p=$p 'BEGIN{RS=""; FS="\n"} $1=="Package: "p {for(i=1;i<=NF;i++){split($i,a,": "); if(a[1]=="Filename")f=a[2]; if(a[1]=="SHA256")s=a[2]}; print f, s}' $t/idx)
    curl -fsSL $B/$file -o $t/$p.deb
    echo "$sum  $t/$p.deb" | sha256sum -c
    dpkg-deb -x $t/$p.deb $t/x
  done
  u=$t/x/data/data/com.termux/files/usr
  cp $u/bin/proot $out/libproot.so
  cp $u/libexec/proot/loader $out/libprootloader.so
  cp -L $u/lib/libtalloc.so.2 $out/libtalloc.so
  cp -L $u/lib/libandroid-shmem.so $out/
done
