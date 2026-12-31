#!/bin/bash
# Prueba de humo: la versión de los clientes, con datos, se actualiza encima a la nueva.
PKG=com.mauricio.cinecasa; TV=$1; OUT=salida; mkdir -p $OUT; MAL=0
bien(){ echo "BIEN  $1"; }; mal(){ echo "MAL   $1"; MAL=1; }
shot(){ adb exec-out screencap -p > $OUT/$1.png; }
ui(){ for i in 1 2 3; do adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1 && adb shell cat /sdcard/u.xml > $OUT/$1.xml && [ -s $OUT/$1.xml ] && break; sleep 2; done; }
hay(){ grep -qi "$2" $OUT/$1.xml; }
cayo(){ adb logcat -d -b crash > $OUT/crash-$1.txt; if grep -q "$PKG" $OUT/crash-$1.txt; then mal "$1: la app se cerró"; grep -m12 -A12 "FATAL" $OUT/crash-$1.txt; else bien "$1: sin cierres"; fi; }
abre(){ adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; }
toca(){ ui t; python3 - "$1" <<'P'
import re,sys,subprocess
t=open('salida/t.xml',encoding='utf8').read(); q=sys.argv[1]
for m in re.finditer(r'<node[^>]*>',t):
    n=m.group(0)
    if re.search(r'(text|content-desc)="'+re.escape(q)+'"',n):
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]*)"',n).group(1))))
        subprocess.run(['adb','shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)]); print('toque:',q); break
else: print('no encontré:',q)
P
sleep 4; }

adb root >/dev/null; sleep 4; adb wait-for-device; adb reverse tcp:8099 tcp:8099
adb shell getprop ro.build.version.release
adb install -r vieja.apk || mal "instalar la vieja"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
U=$(adb shell stat -c %u /data/data/$PKG | tr -d '\r')
python3 semilla.py
adb shell mkdir -p /data/data/$PKG/shared_prefs
for f in prefs/*.xml; do adb push $f /data/data/$PKG/shared_prefs/ >/dev/null; done
adb shell chown -R $U:$U /data/data/$PKG/shared_prefs; adb shell chmod 660 /data/data/$PKG/shared_prefs/*.xml; adb shell restorecon -R /data/data/$PKG
adb logcat -c; adb logcat -b crash -c
abre; sleep 35; shot 1-vieja; ui 1-vieja
hay 1-vieja "Mar de fondo\|Continuar" && bien "la versión de los clientes abre con sus datos" || mal "la vieja no abrió con datos"
cayo vieja
adb shell input keyevent HOME; sleep 2
adb logcat -b crash -c
adb install -r nueva.apk && bien "se instala encima (misma firma)" || mal "NO se instala encima"
adb shell dumpsys package $PKG | grep -m1 versionName
abre; sleep 40; shot 2-nueva; ui 2-nueva
hay 2-nueva "Mar de fondo\|Continuar" && bien "la nueva abre con sesión, perfil y avance" || mal "la nueva no abrió con datos"
hay 2-nueva "activaci\|código" && mal "pide activación otra vez" || bien "no vuelve a pedir activación"
cayo nueva
for f in cinecasa cloud profiles library_p1; do adb shell cat /data/data/$PKG/shared_prefs/$f.xml > $OUT/despues-$f.xml; done
grep -q "CC-TEST-0001" $OUT/despues-cloud.xml && bien "conserva la licencia" || mal "perdió la licencia"
grep -q 'id&quot;: *503' $OUT/despues-library_p1.xml && grep -q "101" $OUT/despues-library_p1.xml && bien "conserva lista, avance y canales favoritos" || mal "perdió la lista"
if [ $TV = 0 ]; then
  for s in "Mi espacio" "Deportes" "En vivo" "Más"; do toca "$s"; sleep 3; shot "3-$(echo $s | tr ' ' '_')"; done
  toca "Peleas: UFC y box"; sleep 12; shot 3-Peleas; ui peleas; hay peleas "UFC" && bien "Peleas abre" || mal "Peleas no abre"
  adb shell input keyevent BACK; sleep 2
  toca "Inicio"; toca "Continuar"; sleep 12; shot 4-video
else
  # Recorre el menú con el control: a la izquierda y bajando
  for s in 1 2 3 4 5 6 7 8 9; do adb shell input keyevent DPAD_LEFT; adb shell input keyevent DPAD_LEFT; sleep 1; adb shell input keyevent DPAD_DOWN; sleep 1; adb shell input keyevent DPAD_CENTER; sleep 9; shot 3-menu$s; done
  toca "Inicio"; sleep 4; adb shell input keyevent DPAD_RIGHT; sleep 1; toca "Continuar"; sleep 12; shot 4-video
fi
adb shell dumpsys media.metrics 2>/dev/null | tail -3 > $OUT/metricas.txt
adb logcat -d | grep -iE "MediaCodec|ExoPlayer|c2\.|OMX" | tail -40 > $OUT/video.txt
grep -qiE "c2\.|OMX|avc" $OUT/video.txt && bien "se abrió el decodificador de video" || mal "no hubo video"
cayo video
adb shell input keyevent BACK; sleep 2; adb shell input keyevent BACK; sleep 2
# Aviso con la app cerrada
adb shell input keyevent HOME; sleep 2; adb shell am force-stop $PKG
python3 semilla.py aviso; adb push prefs/avisos_app.xml /data/data/$PKG/shared_prefs/ >/dev/null; adb shell chown $U:$U /data/data/$PKG/shared_prefs/avisos_app.xml; adb shell chmod 660 /data/data/$PKG/shared_prefs/avisos_app.xml; adb shell restorecon -R /data/data/$PKG
abre; sleep 12; adb shell input keyevent HOME; sleep 6; adb shell am kill $PKG; sleep 3
adb shell pidof $PKG >/dev/null && echo "(la app seguía viva)" || echo "(app cerrada de verdad)"
sleep 125; adb shell dumpsys notification --noredact > $OUT/notif.txt
N=$(grep -c "NotificationRecord.*$PKG" $OUT/notif.txt)
if [ $TV = 0 ]; then [ "$N" -ge 1 ] && bien "el aviso salió con la app cerrada" || mal "el aviso no salió"; fi
adb shell cat /data/data/$PKG/shared_prefs/avisos_app.xml | grep -o "posted[^,}]*" 
adb shell dumpsys alarm | grep -c "com.mauricio.cinecasa.AVISAR" | sed 's/^/alarmas de aviso que quedan: /'
shot 5-aviso; cayo aviso
# Botones al azar
abre; sleep 10
if [ $TV = 1 ]; then adb shell monkey -p $PKG --throttle 120 --pct-touch 0 --pct-motion 0 --pct-trackball 0 --pct-syskeys 0 --pct-appswitch 2 --pct-anyevent 0 --pct-nav 55 --pct-majornav 43 --ignore-security-exceptions -s 7 2500 > $OUT/monkey.txt 2>&1
else adb shell monkey -p $PKG --throttle 120 --pct-syskeys 0 --pct-anyevent 0 -s 7 2500 > $OUT/monkey.txt 2>&1; fi
tail -2 $OUT/monkey.txt; grep -q "Events injected: 2500" $OUT/monkey.txt && bien "2,500 toques al azar" || mal "los toques al azar se detuvieron"
grep -q "ANR in\|NOT RESPONDING" $OUT/monkey.txt && mal "se congeló"
shot 6-azar; cayo azar
[ $MAL = 0 ] && echo "TODO BIEN" || echo "HAY FALLAS"
exit $MAL
