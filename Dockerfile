# syntax=docker/dockerfile:1.7
# Builds the Jarvis Android app and serves the APK on a small download page.
#   docker compose up --build   →   http://localhost:8080

# ---- 1. Build the APK -------------------------------------------------------
FROM eclipse-temurin:21-jdk AS builder

ARG CMDLINE_TOOLS=commandlinetools-linux-16111833_latest.zip
ENV ANDROID_HOME=/opt/android-sdk
ENV PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools

# No apt needed: the JDK image has curl, and its `jar` tool unzips.
RUN mkdir -p $ANDROID_HOME/cmdline-tools && cd /tmp \
 && curl -fsSL https://dl.google.com/android/repository/$CMDLINE_TOOLS -o tools.zip \
 && jar xf tools.zip && rm tools.zip \
 && mv cmdline-tools $ANDROID_HOME/cmdline-tools/latest && chmod +x $ANDROID_HOME/cmdline-tools/latest/bin/* \
 && yes | sdkmanager --licenses > /dev/null \
 && sdkmanager "platforms;android-37.2" "build-tools;36.0.0" "platform-tools" > /dev/null

WORKDIR /src
COPY . .

# Phones are arm64; add x86_64 to also run on an emulator (see .env.example).
ARG ABIS=arm64-v8a
# gradle.properties pins a JDK path on the developer's machine; use the image's JDK instead.
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon -Dorg.gradle.java.home=$JAVA_HOME assembleDebug -Pabis=$ABIS \
 && cp app/build/outputs/apk/debug/app-debug.apk /jarvis.apk

# ---- 2. Serve it ------------------------------------------------------------
FROM nginx:1.27-alpine AS web
COPY docker/ /usr/share/nginx/html/
COPY --from=builder /jarvis.apk /usr/share/nginx/html/jarvis.apk
RUN printf 'types { application/vnd.android.package-archive apk; }\n' > /etc/nginx/conf.d/apk-types.conf
EXPOSE 80
HEALTHCHECK --interval=30s --timeout=3s CMD wget -qO- http://localhost/ > /dev/null || exit 1
