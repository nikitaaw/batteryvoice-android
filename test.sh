#!/bin/sh
# Compiles the pure model classes and runs the threshold-manager checks.
set -e
cd "$(dirname "$0")"
rm -rf build/test-classes
mkdir -p build/test-classes
javac -encoding UTF-8 -d build/test-classes \
      src/com/example/batteryvoice/model/SpeechAction.java \
      src/com/example/batteryvoice/model/BatteryThresholdManager.java \
      tests/BatteryThresholdManagerTest.java
java -cp build/test-classes BatteryThresholdManagerTest
