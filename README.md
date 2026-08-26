# Monitor LN — cliente LocoNet over TCP/IP para Android

Monitor del bus **LocoNet** para el bolsillo: app Android **nativa** que se
conecta a cualquier servidor **LocoNet over TCP/IP** (protocolo de Stefan
Bormann, modo texto LBServer) y muestra el tráfico del bus **decodificado y en
vivo** — sin PC intermedio: el teléfono habla directamente con la central.

Hermana de [monitor_cliente_ln_over_tcp](https://github.com/albertocavia/monitor_cliente_ln_over_tcp)
(el monitor de escritorio multiplataforma con panel web), con el mismo
decodificador validado caso a caso contra el LoconetMonitor clásico.

| Log en vivo | Slots | Créditos |
|---|---|---|
| ![log](capturas/log.png) | ![slots](capturas/slots.png) | ![créditos](capturas/creditos.png) |

## 📲 Descarga e instalación

**[⬇ Descargar la última APK](../../releases/latest)** (Android 7.0 o superior)

1. Descargar el `.apk` desde la página de releases al teléfono.
2. Abrirlo y aceptar la instalación de orígenes desconocidos si Android lo
   pide (la app está firmada con clave de desarrollo, no viene de Play Store).
3. Conectar el teléfono a la **misma red WiFi** que el servidor LNoverTCP
   (por ejemplo, el punto de acceso de la central).
4. Abrir la app, tocar el **engranaje ⚙** y poner la IP y el puerto del
   servidor. Guardado queda para siempre.

## Funciones (v0.2)

- **Conexión y reconexión automática** al servidor (host/puerto configurables
  desde el engranaje ⚙, persistidos).
- **Log en vivo** con las tramas decodificadas: hora con milisegundos, hex
  crudo, opcode y parámetros, coloreado por tipo (locos, desvíos, sensores,
  potencia, reloj, programación...).
- **Pestaña SLOTS** — Slot Monitor **activo**: la tabla se llena con el
  tráfico y, si un slot aparece incompleto, la app pide sus datos a la
  central (`OPC_RQ_SL_DATA`, máx. 1 petición / 15 s por slot): dirección de
  loco, velocidad, sentido, funciones, pasos y estado de uso.
- **Pestaña ACCES** — estado de los desvíos según llegan las órdenes
  (`SW_REQ`/`SW_ACK`/`SW_REP`): **recto** (closed/verde) o **desviado**
  (thrown/rojo), salida y opcode de origen. Check **"Modo Access. Roco (+1)"**
  en el engranaje: las centrales Roco numeran los accesorios con +1 respecto
  a la dirección del protocolo (address 4 del bus = desvío 5 en Roco).
- **Pestaña SENS** — sensores de ocupación (`INPUT_REP`) con su número de
  contacto (2·address + I + 1), ACTIVO/libre.
- **Reloj rápido** (fast clock, slot 123) extrapolado en la cabecera, si
  circula por el bus.
- La sesión (log y tablas) **sobrevive al botón atrás** y a los giros: el
  cliente vive fuera de la pantalla.
- Pantalla siempre encendida mientras la app está visible.

## Servidores compatibles

Cualquier servidor LocoNetOverTCP en modo texto (LBServer):

- [Z21_CENTRAL_ESP8266](https://github.com/albertocavia/Z21_CENTRAL_ESP8266)
  v6.05+ — central DCC con servidor LNoverTCP integrado (activable por web).
- Pasarelas LocoNet-a-TCP (LOI25/LOI26/EZI18, LbServer, JMRI como servidor...).

## Arquitectura

**Kotlin puro, cero dependencias** (ni AndroidX): tres ficheros.

| Fichero | Papel |
|---------|-------|
| `Decodificador.kt` | Decodificador LocoNet completo (porte fiel del monitor de escritorio) |
| `ClienteLN.kt` | Cliente TCP: parser de líneas `RECEIVE`, cola de envío `SEND`, reconexión |
| `Nucleo.kt` | Estado retenido: log, slots, accesorios, sensores, fast clock |
| `MainActivity.kt` | Interfaz: cabecera con reloj y ⚙, pestañas, listas |

### Compilar desde el código

Solo hacen falta el JDK 17 y el SDK de Android (línea de comandos, sin
Android Studio):

```bash
git clone https://github.com/albertocavia/monitor_ln_android.git
cd monitor_ln_android
# apuntar local.properties al SDK:  sdk.dir=/ruta/al/Android/sdk
gradle assembleDebug
# APK en app/build/outputs/apk/debug/app-debug.apk
```

## Versiones

| Versión | Contenido |
|---------|-----------|
| **0.2** | Núcleo retenido (la sesión sobrevive al botón atrás); configuración en diálogo con engranaje ⚙; pestañas LOG / SLOTS / ACCES / SENS; Slot Monitor activo (`OPC_RQ_SL_DATA`); modo Roco (+1) para accesorios; fast clock en cabecera; popup de créditos e icono propio. |
| **0.1** | Cliente LNoverTCP con reconexión, decodificador completo y log en vivo coloreado. |

## Créditos y licencia

© 2026 **Alberto Cavia** (ACZ) — desarrollado con **Ana**.
Protocolo LocoNetOverTCP de **Stefan Bormann**. Interfaz y decodificador
herederos del LoconetMonitor clásico.

Licencia **GPL-3.0** — ver [LICENSE](LICENSE).
