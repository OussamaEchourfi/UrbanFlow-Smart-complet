FROM jenkins/jenkins:2.580.3-lts-jdk21

USER root

ARG MAVEN_VERSION=3.9.16
ARG NODE_VERSION=v22.24.0
ARG JMETER_VERSION=5.6.3

# Outils système + dépôt officiel Docker (docker-ce-cli + docker-compose-plugin >= 2.24)
RUN apt-get update \
    && apt-get install -y --no-install-recommends \
       ca-certificates curl gnupg git unzip jq openssl python3 python3-venv xz-utils \
    && install -m 0755 -d /etc/apt/keyrings \
    && curl -fsSL https://download.docker.com/linux/debian/gpg | gpg --dearmor -o /etc/apt/keyrings/docker.gpg \
    && chmod a+r /etc/apt/keyrings/docker.gpg \
    && . /etc/os-release \
    && echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/debian ${VERSION_CODENAME} stable" > /etc/apt/sources.list.d/docker.list \
    && apt-get update \
    && apt-get install -y --no-install-recommends docker-ce-cli docker-compose-plugin \
    && rm -rf /var/lib/apt/lists/*

# Environnement virtuel Python avec numpy pour les scripts de seed/smoke/e2e/bench
RUN python3 -m venv /opt/venv \
    && /opt/venv/bin/pip install --no-cache-dir --upgrade pip numpy

# Maven 3.9.x (archive officielle + vérification SHA-512)
RUN curl -fsSL "https://archive.apache.org/dist/maven/maven-3/${MAVEN_VERSION}/binaries/apache-maven-${MAVEN_VERSION}-bin.tar.gz" -o /tmp/maven.tar.gz \
    && curl -fsSL "https://archive.apache.org/dist/maven/maven-3/${MAVEN_VERSION}/binaries/apache-maven-${MAVEN_VERSION}-bin.tar.gz.sha512" -o /tmp/maven.tar.gz.sha512 \
    && EXPECTED_MVN_SHA=$(awk '{print $1}' /tmp/maven.tar.gz.sha512) \
    && echo "${EXPECTED_MVN_SHA}  /tmp/maven.tar.gz" | sha512sum -c - \
    && mkdir -p /opt/maven \
    && tar -xzf /tmp/maven.tar.gz -C /opt/maven --strip-components=1 \
    && rm -f /tmp/maven.tar.gz /tmp/maven.tar.gz.sha512

# Node.js 22 LTS (archive officielle + vérification SHA-256) + newman@6
RUN curl -fsSL "https://nodejs.org/dist/${NODE_VERSION}/node-${NODE_VERSION}-linux-x64.tar.xz" -o /tmp/node.tar.xz \
    && curl -fsSL "https://nodejs.org/dist/${NODE_VERSION}/SHASUMS256.txt" -o /tmp/SHASUMS256.txt \
    && EXPECTED_NODE_SHA=$(grep "node-${NODE_VERSION}-linux-x64.tar.xz\$" /tmp/SHASUMS256.txt | awk '{print $1}') \
    && echo "${EXPECTED_NODE_SHA}  /tmp/node.tar.xz" | sha256sum -c - \
    && mkdir -p /opt/node \
    && tar -xJf /tmp/node.tar.xz -C /opt/node --strip-components=1 \
    && rm -f /tmp/node.tar.xz /tmp/SHASUMS256.txt \
    && PATH="/opt/node/bin:${PATH}" /opt/node/bin/npm install -g newman@6

# Apache JMeter 5.6.3 (archive officielle + vérification SHA-512)
RUN curl -fsSL "https://archive.apache.org/dist/jmeter/binaries/apache-jmeter-${JMETER_VERSION}.tgz" -o /tmp/jmeter.tgz \
    && curl -fsSL "https://archive.apache.org/dist/jmeter/binaries/apache-jmeter-${JMETER_VERSION}.tgz.sha512" -o /tmp/jmeter.tgz.sha512 \
    && EXPECTED_JM_SHA=$(awk '{print $1}' /tmp/jmeter.tgz.sha512) \
    && echo "${EXPECTED_JM_SHA}  /tmp/jmeter.tgz" | sha512sum -c - \
    && mkdir -p /opt/jmeter \
    && tar -xzf /tmp/jmeter.tgz -C /opt/jmeter --strip-components=1 \
    && rm -f /tmp/jmeter.tgz /tmp/jmeter.tgz.sha512

ENV MAVEN_HOME=/opt/maven \
    NODE_HOME=/opt/node \
    JMETER_HOME=/opt/jmeter \
    PATH="/opt/venv/bin:/opt/maven/bin:/opt/node/bin:/opt/jmeter/bin:${PATH}"

# CSP relâchée UNIQUEMENT pour afficher les rapports HTML de JMeter en laboratoire local
ENV JAVA_OPTS="-Xmx1g -Djenkins.install.runSetupWizard=false -Dhudson.model.DirectoryBrowserSupport.CSP="

COPY plugins.txt /usr/share/jenkins/ref/plugins.txt
RUN jenkins-plugin-cli --plugin-file /usr/share/jenkins/ref/plugins.txt
