FROM eclipse-temurin:21-jre

ARG JMETER_VERSION=5.6.3
ENV JMETER_HOME=/opt/apache-jmeter-${JMETER_VERSION}
ENV PATH=${JMETER_HOME}/bin:${PATH}
ENV JVM_ARGS="-Xms512m -Xmx1g"

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates tar gzip \
    && rm -rf /var/lib/apt/lists/* \
    && curl -fsSL "https://archive.apache.org/dist/jmeter/binaries/apache-jmeter-${JMETER_VERSION}.tgz" -o /tmp/jmeter.tgz \
    && curl -fsSL "https://archive.apache.org/dist/jmeter/binaries/apache-jmeter-${JMETER_VERSION}.tgz.sha512" -o /tmp/jmeter.tgz.sha512 \
    && EXPECTED_SHA512=$(awk '{print $1}' /tmp/jmeter.tgz.sha512) \
    && echo "${EXPECTED_SHA512}  /tmp/jmeter.tgz" | sha512sum -c - \
    && mkdir -p /opt \
    && tar -xzf /tmp/jmeter.tgz -C /opt \
    && rm -f /tmp/jmeter.tgz /tmp/jmeter.tgz.sha512 \
    && groupadd --system appgroup \
    && useradd --system --gid appgroup --create-home --shell /usr/sbin/nologin appuser \
    && chown -R appuser:appgroup "${JMETER_HOME}"

USER appuser
WORKDIR /work

ENTRYPOINT ["jmeter"]
