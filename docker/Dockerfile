FROM ubuntu:22.04
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends \
    clang lld llvm binutils-arm-linux-gnueabi gcc-arm-linux-gnueabi \
    python3 python3-lzo python3-capstone python3-pyelftools \
    openjdk-8-jdk-headless file xxd ca-certificates && rm -rf /var/lib/apt/lists/*
WORKDIR /work
RUN apt-get update && apt-get install -y --no-install-recommends qemu-user && rm -rf /var/lib/apt/lists/*
RUN apt-get update && apt-get install -y --no-install-recommends libc6-dev-armel-cross && rm -rf /var/lib/apt/lists/*
# pdksh descendants (the unit's /bin/sh is QNX's pdksh-based ksh), for the installer simulation
RUN apt-get update && apt-get install -y --no-install-recommends mksh posh && rm -rf /var/lib/apt/lists/*
