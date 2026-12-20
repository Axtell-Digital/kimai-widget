# Build environment for Timesheet Widget for Kimai.
# JDK 17 + Android SDK (pinned command-line tools, platform 35, build-tools 35.0.0)
# + Gradle 8.11.1 (only used to (re)generate the wrapper; builds use ./gradlew).
#
# Build:  docker build -t kimai-widget-build:1 docker/
# Use:    docker/build.sh assembleRelease   (see README.md)
FROM eclipse-temurin:17-jdk-jammy@sha256:163b4478e9f04b27dfa6e0c598fe27727b7bf79b75acd2638cff9d264c258735

ENV ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    GRADLE_HOME=/opt/gradle \
    LANG=C.UTF-8 \
    TZ=UTC
ENV PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$GRADLE_HOME/bin

RUN apt-get update \
 && apt-get install -y --no-install-recommends unzip curl ca-certificates git fontconfig fonts-dejavu-core \
 && rm -rf /var/lib/apt/lists/*

# Android command-line tools 12.0 (build 11076708), checked by SHA-1 from Google's repository2-3.xml.
ARG CMDLINE=commandlinetools-linux-11076708_latest.zip
ARG CMDLINE_SHA1=d313adb7aedccf6cf0cfca51ec180f0059f5f8f8
RUN mkdir -p $ANDROID_HOME/cmdline-tools \
 && curl -fsSL -o /tmp/cl.zip https://dl.google.com/android/repository/$CMDLINE \
 && echo "$CMDLINE_SHA1  /tmp/cl.zip" | sha1sum -c - \
 && unzip -q /tmp/cl.zip -d $ANDROID_HOME/cmdline-tools \
 && mv $ANDROID_HOME/cmdline-tools/cmdline-tools $ANDROID_HOME/cmdline-tools/latest \
 && rm /tmp/cl.zip

RUN yes | sdkmanager --licenses >/dev/null \
 && sdkmanager --install "platforms;android-35" "build-tools;35.0.0" "platform-tools" >/dev/null

# Gradle 8.11.1, checked by SHA-256 from services.gradle.org.
ARG GRADLE_VER=8.11.1
ARG GRADLE_SHA256=f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6
RUN curl -fsSL -o /tmp/g.zip https://services.gradle.org/distributions/gradle-$GRADLE_VER-bin.zip \
 && echo "$GRADLE_SHA256  /tmp/g.zip" | sha256sum -c - \
 && unzip -q /tmp/g.zip -d /opt && mv /opt/gradle-$GRADLE_VER $GRADLE_HOME && rm /tmp/g.zip

# Builds run as the host user (docker run -u), so make the SDK readable and the HOME writable.
RUN chmod -R a+rX $ANDROID_HOME $GRADLE_HOME && mkdir -p /home/builder && chmod 1777 /home/builder
ENV HOME=/home/builder
WORKDIR /src
