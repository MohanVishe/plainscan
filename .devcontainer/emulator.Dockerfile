# Test-only image: the build image plus headless emulators using the plain
# AOSP system images (no Google apps or services). Three AVDs: a phone and a
# tablet on Android 16, and a phone on Android 5.0, the oldest version the
# app supports. Needs KVM; see README.md.
FROM plainscan-android-dev

USER root
RUN apt-get update \
    && apt-get install -y --no-install-recommends libpulse0 libnss3 libxcursor1 libxdamage1 \
       libxcomposite1 libxi6 libxtst6 libgl1 libegl1 libdbus-1-3 libxkbfile1 libasound2t64 \
    && rm -rf /var/lib/apt/lists/*
RUN sdkmanager "emulator" "system-images;android-36;default;x86_64" "system-images;android-21;default;x86_64" \
    && chown -R ubuntu:ubuntu "${ANDROID_HOME}"
USER ubuntu
RUN echo no | avdmanager create avd -n phone -k "system-images;android-36;default;x86_64" -d pixel_7 \
    && echo no | avdmanager create avd -n tablet -k "system-images;android-36;default;x86_64" -d pixel_tablet \
    && echo no | avdmanager create avd -n old -k "system-images;android-21;default;x86_64" -d pixel
ENV PATH=${PATH}:/opt/android-sdk/emulator
