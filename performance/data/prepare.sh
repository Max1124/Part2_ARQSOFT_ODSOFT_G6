#!/bin/sh
# Creates the test database once: empty schema from the monolith, then the test data from seed.sql.
set -e
[ -f /data/seeded.mv.db ] && { echo "Test data already exists"; exit 0; }
rm -f /data/new.*

mkdir -p /data/tls /data/uploads
cp /photos/*Test.jpg /data/uploads/
rm -f /data/tls/*
keytool -genkeypair -alias mocks -keyalg RSA -validity 3650 -dname CN=api.api-ninjas.com -ext SAN=dns:api.api-ninjas.com \
  -storetype PKCS12 -keystore /data/tls/mocks.p12 -storepass loadtest 2>/dev/null
keytool -exportcert -alias mocks -keystore /data/tls/mocks.p12 -storepass loadtest -file /data/tls/mocks.crt 2>/dev/null
keytool -importcert -noprompt -alias mocks -file /data/tls/mocks.crt -storetype PKCS12 \
  -keystore /data/tls/trust.p12 -storepass loadtest 2>/dev/null

DATABASE="jdbc:h2:file:/data/new;IGNORECASE=TRUE"
SPRING_DATASOURCE_URL="$DATABASE" java -jar app.jar > /tmp/schema.log 2>&1 &
pid=$!
tries=0
until curl -fs -o /dev/null http://localhost:8080/api-docs; do
  tries=$((tries + 1))
  if [ $tries -gt 90 ] || ! kill -0 $pid 2>/dev/null; then tail -40 /tmp/schema.log; exit 1; fi
  sleep 1
done
kill $pid
wait $pid || true

java -Dloader.main=org.h2.tools.RunScript -cp app.jar org.springframework.boot.loader.launch.PropertiesLauncher \
  -url "$DATABASE" -user "$SPRING_DATASOURCE_USERNAME" -password "$SPRING_DATASOURCE_PASSWORD" -script /setup/seed.sql
mv /data/new.mv.db /data/seeded.mv.db
echo "Test data created"
