#!/usr/bin/env bash
# Jenkins for Project 2 as code: credentials and the three pipeline jobs, created or updated through the Jenkins CLI.
# Safe to run again. Run it on the VM (or anywhere that reaches Jenkins).
#
#   JENKINS_USER=<user> JENKINS_TOKEN=<api token> bash jenkins/p2/bootstrap-jenkins.sh
#
# The API token is created in Jenkins: your user, Security, Add new token. Optional variables:
#   JENKINS_URL         default http://localhost:8080
#   REPO                default the GitHub repository. Before the first push use a local repository, see LOCAL_DIR.
#   LOCAL_DIR           a directory with the code (for example ~/wip): it becomes a Git repository that Jenkins can read,
#                       and REPO is set to it. For testing the pipelines before the code is on GitHub.
#   LIBRARIAN_PASSWORD  / ADMIN_PASSWORD  the demo passwords of the seeded users (the release job logs in with them)
#   RUN=1               also run the whole chain once: CI, then CD (staging and prod), then the release of staging
set -euo pipefail

JENKINS_URL="${JENKINS_URL:-http://localhost:8080}"
: "${JENKINS_USER:?Set JENKINS_USER}"
: "${JENKINS_TOKEN:?Set JENKINS_TOKEN (Jenkins, your user, Security, Add new token)}"
REPO="${REPO:-https://github.com/Max1124/Part2_ARQSOFT_ODSOFT_G6.git}"
LIBRARIAN_PASSWORD="${LIBRARIAN_PASSWORD:-DemoLocal!123}"
ADMIN_PASSWORD="${ADMIN_PASSWORD:-AdminLocal!123}"

wait_up() { # a restart takes a few seconds to start, so wait for it, then for the login page
  sleep 20
  until curl -fsS -o /dev/null "$JENKINS_URL/login"; do sleep 5; done
}

if [ -n "${LOCAL_DIR:-}" ]; then
  git -C "$LOCAL_DIR" rev-parse --git-dir >/dev/null 2>&1 || git -C "$LOCAL_DIR" init -q -b main
  git -C "$LOCAL_DIR" add -A
  git -C "$LOCAL_DIR" -c user.name=local -c user.email=local@example.com commit -q -m "local copy for Jenkins" || true
  # The jenkins user owns no file of the repository and must be allowed to read it.
  sudo git config --system --add safe.directory '*'
  chmod o+rx "$(dirname "$(readlink -f "$LOCAL_DIR")")"
  REPO="file://$(readlink -f "$LOCAL_DIR")"
  if ! systemctl show jenkins -p Environment | grep -q ALLOW_LOCAL_CHECKOUT; then
    # the Git plugin refuses file:// repositories unless this property is set
    sudo mkdir -p /etc/systemd/system/jenkins.service.d
    printf '[Service]\nEnvironment="JAVA_OPTS=-Dhudson.plugins.git.GitSCM.ALLOW_LOCAL_CHECKOUT=true"\n' | sudo tee /etc/systemd/system/jenkins.service.d/local-checkout.conf >/dev/null
    sudo systemctl daemon-reload && sudo systemctl restart jenkins
    wait_up
  fi
fi
echo "Repository: $REPO"

cli="$(mktemp -d)/jenkins-cli.jar"
curl -fsS -o "$cli" "$JENKINS_URL/jnlpJars/jenkins-cli.jar"
jcli() { java -jar "$cli" -s "$JENKINS_URL" -http -auth "$JENKINS_USER:$JENKINS_TOKEN" "$@"; }

echo "Plugins"
missing=""
installed="$(jcli list-plugins | awk '{print $1}')"
for plugin in workflow-aggregator git github junit htmlpublisher credentials-binding; do
  echo "$installed" | grep -qx "$plugin" || missing="$missing $plugin"
done
if [ -n "$missing" ]; then
  echo "Installing:$missing"
  # shellcheck disable=SC2086
  jcli install-plugin $missing
  jcli safe-restart 2>/dev/null || true   # the restart drops the connection
  wait_up
fi

credential() { # id, user name, password
  cat <<EOF
<com.cloudbees.plugins.credentials.impl.UsernamePasswordCredentialsImpl>
  <scope>GLOBAL</scope><id>$1</id><description>Project 2 pipelines</description>
  <username>$2</username><password>$3</password>
</com.cloudbees.plugins.credentials.impl.UsernamePasswordCredentialsImpl>
EOF
}
echo "Credentials"
for spec in "lms2-librarian:demo@example.com:$LIBRARIAN_PASSWORD" "lms2-admin:admin@example.com:$ADMIN_PASSWORD"; do
  id="${spec%%:*}"; rest="${spec#*:}"; user="${rest%%:*}"; password="${rest#*:}"
  if jcli get-credentials-as-xml system::system::jenkins _ "$id" >/dev/null 2>&1; then
    credential "$id" "$user" "$password" | jcli update-credentials-by-xml system::system::jenkins _ "$id"
  else
    credential "$id" "$user" "$password" | jcli create-credentials-by-xml system::system::jenkins _
  fi
done

job() { # script path, triggers (XML)
  cat <<EOF
<flow-definition plugin="workflow-job">
  <description>Project 2 ($1). Created by jenkins/p2/bootstrap-jenkins.sh; change it there, not in the UI.</description>
  <keepDependencies>false</keepDependencies>
  <definition class="org.jenkinsci.plugins.workflow.cps.CpsScmFlowDefinition" plugin="workflow-cps">
    <scm class="hudson.plugins.git.GitSCM" plugin="git">
      <configVersion>2</configVersion>
      <userRemoteConfigs><hudson.plugins.git.UserRemoteConfig><url>$REPO</url></hudson.plugins.git.UserRemoteConfig></userRemoteConfigs>
      <branches><hudson.plugins.git.BranchSpec><name>*/main</name></hudson.plugins.git.BranchSpec></branches>
      <doGenerateSubmoduleConfigurations>false</doGenerateSubmoduleConfigurations>
      <submoduleCfg class="empty-list"/>
      <extensions/>
    </scm>
    <scriptPath>$1</scriptPath>
    <lightweight>true</lightweight>
  </definition>
  <triggers>${2:-}</triggers>
  <disabled>false</disabled>
</flow-definition>
EOF
}
echo "Jobs"
for name in ci cd release; do
  trigger=""   # only CI starts by itself, on a push to GitHub (webhook); CD and release are started by hand
  [ "$name" = ci ] && trigger='<com.cloudbees.jenkins.GitHubPushTrigger plugin="github"><spec></spec></com.cloudbees.jenkins.GitHubPushTrigger>'
  if jcli get-job "lms2-$name" >/dev/null 2>&1; then
    job "jenkins/p2/Jenkinsfile.$name" "$trigger" | jcli update-job "lms2-$name"
  else
    job "jenkins/p2/Jenkinsfile.$name" "$trigger" | jcli create-job "lms2-$name"
  fi
done
echo "Jobs lms2-ci, lms2-cd and lms2-release are ready at $JENKINS_URL"

if [ "${RUN:-0}" = "1" ]; then
  echo "Running the chain"
  # The first run of a job only registers its parameters (the Jenkinsfile declares them). CD stops at once because IMAGE_TAG is empty.
  jcli build lms2-cd -s >/dev/null 2>&1 || true
  jcli build lms2-release -s >/dev/null 2>&1 || true
  jcli build lms2-ci -s -v
  tag="$(curl -fsS -u "$JENKINS_USER:$JENKINS_TOKEN" "$JENKINS_URL/job/lms2-ci/lastSuccessfulBuild/buildNumber")"
  echo "CI built images tagged $tag"
  jcli build lms2-cd -s -v -p "IMAGE_TAG=$tag" -p AUTO_PROD=true
  jcli build lms2-release -s -v -p ENVIRONMENT=staging
  echo "Release of staging finished"
fi
