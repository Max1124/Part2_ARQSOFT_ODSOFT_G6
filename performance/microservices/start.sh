#!/bin/sh
# Every start restores the original test data of this process.
name="$DOMAIN_NAME-$LMS_ROLE"
rm -f "/data/run/$name".*
cp "/data/services/$name.mv.db" "/data/run/$name.mv.db"
export SPRING_PROFILES_ACTIVE="domains,$DOMAIN_NAME" FILE_UPLOAD_DIR=/data/uploads
export SPRING_DATASOURCE_URL="jdbc:h2:file:/data/run/$name;IGNORECASE=TRUE;OPTIMIZE_REUSE_RESULTS=FALSE"
exec java -Djavax.net.ssl.trustStore=/data/tls/trust.p12 -Djavax.net.ssl.trustStorePassword=loadtest -jar app.jar
