#!/bin/sh
set -e
sh /c/check-fork.sh > /dev/null
for v in music full; do echo "== $v"; sh /c/abi-check.sh /tmp/out/$v-classes; done
