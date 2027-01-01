#!/bin/bash
# The project's own installer tests (test/test_wlcp.sh) on the tree /card. Arguments: what that script takes.
# The container starts as root and goes on as a normal user (root can write to a read-only folder, which hides two checks).
set -e
if [ "$(id -u)" = 0 ]; then exec setpriv --reuid=1000 --regid=1000 --clear-groups env HOME=/tmp bash "$0" "$@"; fi
cp -R /card /tmp/w; cd /tmp/w; rm -rf .git
# (upstream's own stand-ins test descriptor 7 in a subshell since 4fa189a: nothing to change here any more)
git init -q .; git add -A; git -c user.name=build -c user.email=build@localhost commit -qm tree
# the tests try the Mac's "stat -f" first; the Linux one prints something for it as well as failing
mkdir /tmp/bin; printf '#!/bin/sh\n[ "$1" = -f ] && exit 1\nexec /usr/bin/stat "$@"\n' > /tmp/bin/stat; chmod 755 /tmp/bin/stat; PATH=/tmp/bin:$PATH
# the helper for the size of airplayd's /info answer, with Ubuntu's libraries in place of the project's downloads
L=/tmp/libs; mkdir -p $L/lib $L/include/faad
ln -s $(dpkg -L libsodium-dev libopus-dev libfaad-dev | grep '\.a$') $L/lib/; ln -s $L/lib/*.a $L/
ln -s /usr/include/opus $L/include/opus; ln -s /usr/include/faad.h /usr/include/neaacdec.h $L/include/faad/
make -s -j4 -C airplayd "$PWD/airplayd/build/bplist_tool" SODIUM=$L CODECS=$L SAN= CC="cc -D_DEFAULT_SOURCE"
set +e
# not the last command of this script, so that bash does not turn into it: one test sends a signal to process 1
bash test/test_wlcp.sh "$@"; r=$?
exit $r
