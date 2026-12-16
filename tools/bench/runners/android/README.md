# Android device probe

`bench.py device` scores results collected on an attached Android device; it does not run a
host adapter. The device probe is a plain `AndroidJUnitRunner` test (not a Compose test), so it
is not blocked by the MIUI Compose test-host limitation.

The opt-in probe is:

```text
app/src/androidTest/java/com/universaldocumentstudio/app/bench/BenchmarkDeviceProbeTest.kt
```

It requires `-e benchRequest <json>` with a request produced by `bench.py device --emit-request`
and writes a schema-v1 result file to `-e benchResponse <path>`. Without those arguments it is
skipped. The probe runs the production layout analyzer on the requested image samples and
reports measured wall time and peak PSS. It compiles in `:app:assembleDebugAndroidTest`; P2.16
did not execute it because no device or emulator was attached, so no Android latency, memory
or accuracy result is claimed.
