#!/bin/sh
# Creates the test databases once: the one of the monolith, and then one copy for each process (service.sql).
set -e
mkdir -p /data/services /data/run
sed 's#/setup/#/monolith/#' /monolith/prepare.sh > /tmp/monolith.sh
sh /tmp/monolith.sh
for service in users authors genres books readers lending; do
  for role in command query; do
    name="$service-$role"
    [ -f "/data/services/$name.mv.db" ] && continue
    rm -f /data/services/new.*
    cp /data/seeded.mv.db /data/services/new.mv.db
    [ $role = query ] && query=TRUE || query=FALSE
    { echo "SET @SERVICE = '$service'; SET @QUERY = $query;"; cat /setup/service.sql; } > /tmp/service.sql
    java -Dloader.main=org.h2.tools.RunScript -cp app.jar org.springframework.boot.loader.launch.PropertiesLauncher \
      -url 'jdbc:h2:file:/data/services/new;IGNORECASE=TRUE' -user "$SPRING_DATASOURCE_USERNAME" \
      -password "$SPRING_DATASOURCE_PASSWORD" -script /tmp/service.sql
    mv /data/services/new.mv.db "/data/services/$name.mv.db"
    echo "Database of $name created"
  done
done
