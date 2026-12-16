#!/bin/sh
# Entry of the installer image (requirements 080, 084): copies the package into the mounted folder /out and gives
# the copied files the owner of that folder.
set -eu
if [ ! -d /out ]; then
    # shellcheck disable=SC2016 # the command is shown, not run
    echo 'Mount a folder with -v, e.g. docker run --rm -v "$PWD:/out" <installer image>' >&2
    exit 1
fi
owner=$(stat -c %u:%g /out)
cp -R /package/. /out/
for entry in /package/* /package/.env.example; do
    chown -R "$owner" "/out/${entry#/package/}"
done
echo "Installation package $(cat /package/VERSION) written to the mounted folder."
