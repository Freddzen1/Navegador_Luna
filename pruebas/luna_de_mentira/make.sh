#!/bin/bash
# Arma una app Luna de mentira, solo para la prueba: habla el mismo idioma que la de verdad.
# Uso: make.sh <salida.apk>
set -e
OUT=$(realpath -m "$1"); cd "$(dirname "$0")"; W=$(mktemp -d)
BT=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1); JAR=$(ls -d $ANDROID_HOME/platforms/android-*/android.jar | sort -V | tail -1)
javac -nowarn --release 11 -cp $JAR -d $W/c $(find src -name '*.java')
$BT/d8 --min-api 26 --lib $JAR --output $W $(find $W/c -name '*.class')
cat > $W/M.xml <<X
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.freddzen.luna" android:versionCode="1" android:versionName="1">
<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
<application android:label="Luna de mentira" android:hasCode="true">
<activity android:name="prueba.Pantalla" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity>
<service android:name="prueba.Puente" android:exported="true"><intent-filter><action android:name="com.freddzen.luna.action.PUENTE"/></intent-filter></service>
</application></manifest>
X
$BT/aapt2 link -I $JAR --manifest $W/M.xml -o $W/a.apk
(cd $W && zip -q a.apk classes.dex); $BT/zipalign -f 4 $W/a.apk $W/b.apk
$BT/apksigner sign --ks ../../signing/debug.keystore --ks-pass pass:android --out $OUT $W/b.apk; ls -la $OUT
