#!/bin/bash
# Compile l'APK sans Android Studio (Debian/Ubuntu).
# apt install openjdk-21-jdk-headless aapt apksigner zipalign dalvik-exchange libandroid-23-java android-framework-res
set -euo pipefail
cd "$(dirname "$0")"
ANDROID=/usr/lib/android-sdk/platforms/android-23/android.jar
FRAMEWORK=/usr/share/android-framework-res/framework-res.apk
rm -rf out && mkdir -p out/{stubs,classes,gen,res} dist
compile() { $JC "$@" > out/javac.log 2>&1 || { cat out/javac.log; exit 1; }; }
JC="javac -nowarn -encoding UTF-8 -source 8 -target 8"
compile -bootclasspath $ANDROID -d out/stubs $(find stubs -name '*.java')
aapt2 compile --dir res -o out/res.zip
aapt2 link -I $FRAMEWORK --manifest AndroidManifest.xml --java out/gen -o out/base.apk out/res.zip
compile -bootclasspath out/stubs:$ANDROID -d out/classes $(find src out/gen -name '*.java') -sourcepath src:lib/jsch-src
# JSch charge ces classes par leur nom: javac ne les voit pas tout seul
compile -encoding ISO-8859-1 -bootclasspath out/stubs:$ANDROID -d out/classes $(find lib/jsch-src -name '*.java')
test -f out/classes/space/ethiam/pilote/PilotService.class
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/classes
cp out/base.apk out/raw.apk && (cd out && zip -q raw.apk classes.dex)
zipalign -f -p 4 out/raw.apk out/aligned.apk
[ -f pilote.keystore ] || keytool -genkeypair -keystore pilote.keystore -storepass pilote -alias pilote -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Pilote" 2>/dev/null
apksigner sign --ks pilote.keystore --ks-pass pass:pilote --min-sdk-version 26 --out dist/pilote.apk out/aligned.apk
apksigner verify --min-sdk-version 26 -v dist/pilote.apk | head -5
ls -la dist/pilote.apk
