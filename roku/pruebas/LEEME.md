# Pruebas de la Roku en simulador

Se prueba la app de Roku sin tele real, con el simulador `brs-node` (npm) y un servidor falso.

1. `npm i brs-node` en una carpeta `rokusim` (aquí se usan rutas `/home/claude/rokusim`, y `rokusim/shots` debe existir).
2. `python3 mock.py &` — nube, deportes, peleas (ESPN, TheSportsDB y Wikipedia con `muestras/`), proveedor Xtream y traductor de prueba en `127.0.0.1:8099`.
3. `./build_test.sh` — arma `/tmp/rokutest.zip` apuntando al servidor falso y cambia la letra del sistema por una que trae el simulador (solo en la copia de prueba).
4. `python3 drive.py pasos-capturas.txt` — maneja el control (`k down*3 ok`, `w 2` espera, `s nombre` captura, `modo x` cambia el servidor). El registro queda en `rokusim/console.log`: buscar `ERROR` y `STOP`.

Teclas válidas: up down left right ok back options play (una tecla desconocida detiene el guion).

Guiones: `pasos-capturas.txt` (12 pantallas), `pasos-recorrido.txt`, `pasos-reproductor.txt`, `pasos-estados.txt`, `pasos-criticos*.txt` (casos del crítico), `pasos-cuenta.txt` (con `SIN_DATOS=1`: prueba gratis y QR), `pasos-sincroniza.txt`.
Teclas al azar 5 minutos (falla si la app se cierra): `./build_test.sh && python3 azar.py 300 1`.
`SIN_DATOS=1 python3 drive.py ...` arranca como tele recién instalada (activación y prueba gratis).

Modos del servidor (`/tmp/mockmode`): vacio, error, largo, miles, sinred, sinperfil, lento, sininfo, sinseries, aprobar.

Peleas: `python3 peleas_test.py` compara `PeleasLib.brs` con lo que da `transforma.ts` (debe decir TODO BIEN).
`python3 imagenes.py` regenera las imágenes de la interfaz.

Compilación estricta: `npx bsc --project ../bsconfig.json`.

El simulador no reproduce video (sale transparente) ni carga escudos reales; el servidor falso genera imágenes de relleno.
