#!/bin/bash
# Arma el laboratorio del video: una app aparte para ver qué deja hacer Android antes de tocar el navegador.
# Uso: make.sh <salida.apk>
set -e
OUT=$(realpath -m "$1"); cd "$(dirname "$0")"; W=$(mktemp -d)
BT=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1); JAR=$(ls -d $ANDROID_HOME/platforms/android-*/android.jar | sort -V | tail -1)
javac -nowarn --release 11 -cp $JAR -d $W/c $(find src -name '*.java')
$BT/d8 --min-api 26 --lib $JAR --output $W $(find $W/c -name '*.class')
cat > $W/M.xml <<X
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="prueba.video" android:versionCode="1" android:versionName="1">
<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36"/>
<uses-permission android:name="android.permission.INTERNET"/><uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE"/><uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK"/>
<application android:label="Laboratorio" android:hasCode="true" android:usesCleartextTraffic="true" android:theme="@android:style/Theme.DeviceDefault.NoActionBar">
<activity android:name=".Pantalla" android:exported="true" android:launchMode="singleTask" android:supportsPictureInPicture="true" android:configChanges="orientation|screenSize|smallestScreenSize|screenLayout|keyboard|keyboardHidden|uiMode"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity>
<service android:name=".Pantalla\$Sonando" android:exported="false" android:foregroundServiceType="mediaPlayback"/>
</application></manifest>
X
mkdir -p $W/as; cp src/vigia.js $W/as/
$BT/aapt2 link -I $JAR --manifest $W/M.xml -A $W/as -o $W/a.apk
(cd $W && zip -q a.apk classes.dex); $BT/zipalign -f 4 $W/a.apk $W/b.apk
$BT/apksigner sign --ks ../../signing/debug.keystore --ks-pass pass:android --out $OUT $W/b.apk; ls -la $OUT
