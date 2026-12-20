FROM mibdev
RUN apt-get update && apt-get install -y --no-install-recommends openjdk-17-jdk-headless gawk make git shellcheck libssl-dev libsodium-dev libopus-dev libfaad-dev && rm -rf /var/lib/apt/lists/*
ENV JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
