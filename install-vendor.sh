#!/bin/sh
set -eu
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
unzip -q 'vendor/tenio-core(2).zip' -d "$work/core"
unzip -q 'vendor/tenio-engine(2).zip' -d "$work/engine"
unzip -q vendor/tenio-open-world.zip -d "$work/open"
# Use a numeric ratio accepted by H2, PostgreSQL, and MySQL.
source="$work/open/src/main/java/com/tenio/openworld/WorldStore.java"
sed 's/CAST(COUNT(z.zone_id) AS DOUBLE PRECISION) \/ w.capacity/(COUNT(z.zone_id) * 1.0) \/ w.capacity/' \
    "$source" > "$source.tmp"
mv "$source.tmp" "$source"
for project in core core/integrations/spring-boot engine open; do
    mvn -B -ntp -f "$work/$project/pom.xml" -Dmaven.test.skip=true -Dgpg.skip=true \
        -Dmaven.javadoc.skip=true -Dmaven.source.skip=true -Djacoco.skip=true install
done
