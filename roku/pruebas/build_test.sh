#!/bin/bash
# Arma una copia de la app que habla con el servidor de prueba local
set -e
rm -rf /tmp/rokutest && mkdir -p /tmp/rokutest
cd "$(dirname "$(readlink -f "$0")")/.."
cp -r manifest source components images /tmp/rokutest/
find /tmp/rokutest/components -name '*.brs' -print0 | xargs -0 sed -i 's#https://wnwecaapchcfhcljsvli.supabase.co#http://127.0.0.1:8099#g; s#https://translate.googleapis.com/translate_a/single#http://127.0.0.1:8099/translate#g; s#https://site.api.espn.com#http://127.0.0.1:8099#g; s#https://www.thesportsdb.com#http://127.0.0.1:8099#g; s#https://en.wikipedia.org#http://127.0.0.1:8099#g; s#https://api.qrserver.com#http://127.0.0.1:8099#g'
find /tmp/rokutest/components \( -name '*.xml' -o -name '*.brs' \) -print0 | xargs -0 sed -i "s|font:BoldSystemFontFile|common:/Fonts/Metropolis-SemiBold.ttf|g; s|font:SystemFontFile|common:/Fonts/Metropolis-Regular.ttf|g" 
cd /tmp/rokutest && rm -f /tmp/rokutest.zip && zip -qr /tmp/rokutest.zip manifest source components images
echo built
