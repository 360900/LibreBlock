#!/bin/sh
# <prefix>/bin/libreblock: runs <prefix>/lib/libreblock with its bundled runtime
lib=$(dirname "$(readlink -f "$0")")/../lib/libreblock
JAVA_HOME=$lib/runtime exec "$lib/bin/libreblock" "$@"
