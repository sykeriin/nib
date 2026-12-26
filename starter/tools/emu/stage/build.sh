#!/bin/bash
# Builds the stand-in apps that show any text you give them, for trying what Nib notices by itself (Git Bash on Windows).
#   bash build.sh && adb -e install out/messages.apk && adb -e install out/torch.apk
#   adb -e shell am start -n t.stage.messages/t.stage.Main --es b64 "'$(printf 'Papa / kal subah 6 baje aana' | base64 -w0)'"
#   adb -e shell am start -n t.stage.torch/t.stage.Main --es ask android.permission.READ_CONTACTS
set -e; cd "$(dirname "$0")"; mkdir -p out
SDK="$LOCALAPPDATA/Android/Sdk"; BT="$SDK/build-tools/36.1.0"; JH="/c/Program Files/Android/Android Studio/jbr"; JAR="$SDK/platforms/android-36/android.jar"
"$JH/bin/javac.exe" -nowarn --release 11 -cp "$JAR" -d out Main.java 2>/dev/null
"$JH/bin/java.exe" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 29 --output out out/t/stage/Main.class
make() { # package, label, file name
  cat > out/AndroidManifest.xml <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$1" android:versionCode="1"><uses-sdk android:minSdkVersion="29" android:targetSdkVersion="34"/><uses-permission android:name="android.permission.READ_CONTACTS"/><application android:label="$2"><activity android:name="t.stage.Main" android:exported="true" android:launchMode="singleTask"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>
XML
  "$BT/aapt2.exe" link -o "out/$3.un.apk" -I "$JAR" --manifest out/AndroidManifest.xml
  (cd out && "$JH/bin/jar.exe" uf "$3.un.apk" classes.dex)
  "$BT/zipalign.exe" -f 4 "out/$3.un.apk" "out/$3.al.apk"
  "$JH/bin/java.exe" -jar "$BT/lib/apksigner.jar" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --out "out/$3.apk" "out/$3.al.apk"
}
make t.stage.messages Messages messages; make t.stage.torch "Super Torch" torch
