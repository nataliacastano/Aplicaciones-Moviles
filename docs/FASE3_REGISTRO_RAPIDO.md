# Fase 3 — Publicación y aceptación de Registro rápido

**Estado:** reglas de Firestore y Hosting publicados con autorización explícita el 10/12/2026. La prueba real Android → ordenador → Android sigue pendiente porque el Vivo no estaba conectado a ADB.

## Auditoría del estado previo

- Android usa el proyecto Firebase `gestor-empresa-74d8b`, indicado por `app/google-services.json`.
- Firebase CLI identifica el proyecto `gestor-empresa-74d8b` y tiene un sitio Hosting predeterminado disponible en `https://gestor-empresa-74d8b.web.app`.
- Firebase registra la app Android `com.example.gestorempresa` y la app Web `Gestipro Registro rápido` (`1:75572280899:web:881e6874279b278b795ef6`). Su configuración cliente oficial está en `tools/quick-registration-poc/web/firebase-config.js`.
- La web diferencia loopback (emuladores) de Hosting (Firebase real); la configuración real coincide con el proyecto y con la app Web registrada.
- Android Release usa Firebase real y Registro rápido está habilitado por defecto con la URL oficial HTTPS. Release nunca selecciona emuladores. Debug usa el emulador únicamente si se pasa `-PfirebaseAuthEmulatorHost=...`; ya no lee ese ajuste de `local.properties`.
- `firestore.rules` conserva los bloques publicados de perfiles, registros sincronizados y conflictos: se compararon con `C:\Users\natal\Documents\reglas-firebase-actuales.txt`. Se restauró expresamente la condición de propietario original (`request.auth.uid == uid/companyUid`), sin añadir el requisito de correo verificado a permisos preexistentes. Los permisos de Protocolo B están añadidos solo en el archivo local, con autorización verificada separada para el alta rápida. La lista de tipos de sincronización añade `shift`, `weeklyTime`, `projectBudget` y `attachment`, que ya utiliza `HomeCloudSync`; no amplía acceso a cuentas anónimas ni a otras empresas.
- La copia de reglas exportada por la usuaria desde Firebase Console coincidió byte por byte con el respaldo original (SHA-256 `7D80A608A4728BB040FFFBAE6CB55F949CF3530180FB62F988AD8C26E8AC08C6`). Tras esa revisión, se desplegó la candidata. El plan Spark fue confirmado por la usuaria antes de publicar.

## Archivos preparados

- `firebase.json`: hosting estático desde `tools/quick-registration-poc/web`, cabeceras básicas y preflight de configuración.
- `tools/quick-registration-poc/web/firebase-runtime.js`: distingue localhost y valida proyecto, appId, sender ID, bucket y dominio de Firebase; rechaza valores de ejemplo.
- `tools/quick-registration-poc/web/firebase-config.js`: configuración Web oficial sin Analytics. Es pública para el cliente y se incluye desde el directorio de Hosting.
- `tools/quick-registration-poc/web/firebase-config.example.js`: plantilla sin credenciales privadas.
- `tools/quick-registration-poc/verify-hosting-config.mjs`: impide preparar Hosting si falta configuración válida.
- Android: `BuildConfig` recibe los campos públicos desde el cliente Android de `google-services.json`; los emuladores son opt-in solo para Debug y la tarea `verifyFirebaseVariantIsolation` verifica que Release use el proyecto real, HTTPS y ningún emulador.
- `firestore.rules`: reglas combinadas desplegadas en Cloud Firestore `(default)`.

La configuración Web contiene un API key de cliente, `appId`, `projectId` y `authDomain`; no debe incluir cuentas de servicio, tokens administrativos ni secretos. La seguridad depende de Authentication y Firestore Rules, no de ocultar esa configuración.

## Seguridad propuesta para Firestore

Las reglas de Registro rápido:

- Exigen cuenta administradora verificada y perfil de empresa para crear invitaciones o administrar sesiones.
- Permiten a la identidad anónima reclamar solo una invitación cuyo código exacto conoce.
- Exigen aprobación explícita desde Android para crear la sesión activa.
- Verifican el bloqueo de sesión activa, propietario/empresa, UID anónimo, caducidad, cierre y revocación en las escrituras.
- Limitan sesiones a 30, 60 o 120 minutos y a 200 altas. La escritura de la bandeja y el incremento del contador deben ocurrir en el mismo batch.
- Solo permiten `employee`, `subcontractor`, `supplier`, `material`, `service` y `project`; los datos se validan por tipo.
- Dan al navegador lectura mínima de catálogos con nombres, nunca acceso al almacén actual de empleados, salarios, movimientos, perfiles o registros existentes.
- No permiten al navegador listar invitaciones, cambiar estados de revisión, editar/eliminar altas ni borrar registros.
- Requieren que el proveedor de material exista en `quickSupplierReferences` de la misma empresa.

### Límites que no puede resolver el cliente gratuito

Las reglas bloquean lecturas/escrituras no autorizadas, pero no son un limitador global de facturación por IP ni un servicio antiabuso. Un administrador puede aprobar sesiones sucesivas; el tope de 200 es por sesión, no un presupuesto diario de la empresa. Deben revisarse las cuotas de Spark y el uso de Firebase. Spark no factura automáticamente: al agotar las cuotas gratuitas, el servicio afectado puede dejar de responder hasta el siguiente ciclo. No activar Blaze ni vincular una cuenta de facturación.

La solución de Registro rápido no requiere Cloud Functions, Cloud Storage, App Hosting ni otros productos de pago. Hosting y Firestore tienen cuotas gratuitas publicadas; Firestore también cobra lecturas realizadas por reglas cuando se usa un plan con facturación, por lo que las comprobaciones de `get/exists/getAfter` deben mantenerse acotadas.

## Estado comprobado en Firebase Console

La app Web ya está registrada. La usuaria confirmó el plan Spark, Authentication anónima, dominio autorizado, Firestore activo y la restricción de la Browser API key. No se modificaron estos ajustes.

1. En **Authentication → Método de acceso**, confirma Email/Password y habilita **Anónimo** para el navegador.
2. En **Authentication → Configuración → Dominios autorizados**, confirma que `gestor-empresa-74d8b.web.app` está autorizado.
3. La copia original y la copia candidata están en `docs/backups/`; no se publicaron Storage ni Functions.

Firebase CLI confirma ambas apps, el sitio Hosting y la base `(default)`. No se consultaron ni modificaron usuarios de Authentication. No hay credenciales privadas en la web.

## Validación técnica y comprobaciones pendientes

Se ejecutó la validación técnica desde una Emulator Suite aislada, proyecto `demo-registro-rapido`, Authentication en `9198` y Firestore en `8188`; las pruebas cargaron la candidata `firestore.rules` antes del despliegue.

- Protocolo B, incluida autorización, seis categorías, aislamiento, expiración, revocación, límite, catálogos mínimos, reintentos y denegaciones: **44/44**.
- Compatibilidad heredada de perfiles/registros/conflictos y permisos de propietario: **8/8**. Total Firestore: **52/52**.
- Web: **34/34** pruebas y preflight de Hosting correcto para la configuración oficial.
- Android: **129/129** pruebas unitarias locales, 0 fallos. `assembleDebug`, `assembleRelease`, `assembleDebugAndroidTest` y `verifyFirebaseVariantIsolation` compilaron correctamente. El APK Release firmado se generó en `app/build/outputs/apk/release/app-release.apk`; su SHA-256 de certificado es `fbb8fcbc1827fee453b2c5f4efac249d0adadb3a04b24f07b95b984c614c3a39`, coincidente con la firma instalada que se había leído previamente.
- La prueba instrumentada de accesos en el Vivo sí llegó a ejecutarse, pero falló por `No compose hierarchies found in the app` al usar el test harness Compose. No se instaló ni sustituyó el paquete principal; no se borraron datos.
- La usuaria confirmó en Firebase Console Spark, Auth anónima, dominio autorizado y Firestore `(default)` activo. El estado remoto no se ha modificado ni se pudo volver a leer por CLI.

La compilación y los emuladores no prueban el flujo real. La web y las reglas ya están publicadas, pero no se ha probado una sesión real ni se importaron registros de prueba en Room. Falta el recorrido de aceptación en Vivo + navegador.

## Resultados comprobados el 10/12/2026

- Suite web: **34/34** pruebas pasaron.
- Firestore Emulator Suite aislada, proyecto `demo-registro-rapido`, Authentication en `9198` y Firestore en `8188`, cargando el archivo local `firestore.rules`: **44/44** casos de Protocolo B y **8/8** regresiones heredadas (**52/52**). `PERMISSION_DENIED` aparece únicamente en los casos negativos esperados; no se debilitaron reglas.
- Android: informe local de **129** pruebas unitarias, **0** fallos. Para Robolectric, `java.io.tmpdir` se configuró solo en la sesión de Gradle bajo `C:\Users\natal\Documents\Codex\.gestor-sqlite-tmp`; no se desactivaron pruebas ni se cambiaron migraciones. `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` y `:app:verifyFirebaseVariantIsolation` finalizaron correctamente.
- Release por defecto se genera con `QUICK_REGISTRATION_ENABLED=true`, URL `https://gestor-empresa-74d8b.web.app`, Firebase `gestor-empresa-74d8b` y `AUTH_EMULATOR_HOST` vacío. El artefacto `app-release.apk` se firmó localmente con la misma identidad ya instalada en el Vivo. La clave permanece en `%USERPROFILE%\.android\debug.keystore`, fuera del repositorio. Es una firma de instalación privada, no una identidad apta para Google Play.
- El certificado SHA-256 del Release es `fbb8fcbc1827fee453b2c5f4efac249d0adadb3a04b24f07b95b984c614c3a39`, coincidente con la firma instalada que se había leído previamente. No se instaló el Release.
- La prueba instrumentada del acceso de catálogos falló en el Vivo con `No compose hierarchies found in the app`; por tanto, la visibilidad en pantalla no se declara verificada en dispositivo.
- El preflight de Hosting validó la configuración Web oficial, sin Analytics; también rechaza configuraciones ausentes o que no correspondan a esta app.
- La copia facilitada de las reglas se comparó íntegramente con `firestore.rules`: `authProfiles` y `conflicts` conservan sus permisos y validaciones; `records` conserva esquema, propiedad, revisiones y borrado lógico, y añade `shift`, `weeklyTime`, `projectBudget` y `attachment` a la lista de tipos que ya existían. El resto de reglas son las nuevas restricciones de Registro rápido. La copia original está en `docs/backups/firestore.rules.production-before-quick-registration-2026-12-10.txt` (SHA-256 `7D80A608A4728BB040FFFBAE6CB55F949CF3530180FB62F988AD8C26E8AC08C6`).
- Firebase CLI confirmó el único sitio `gestor-empresa-74d8b` y Firestore `(default)`. La usuaria confirmó Spark antes del despliegue.
- `firebase.json` no configura emuladores y los comandos indicados excluyen Storage y Functions. La configuración local se separó en `web/local-emulator-runtime.js`, excluido del paquete Hosting; `app.js` solo lo importa en loopback. Las pruebas web confirman que Hosting usa el proyecto real y no consulta el centro local. `firebase-config.js` contiene la configuración pública de la aplicación Web (incluida su API key pública), no una clave privada ni credenciales administrativas.
- Después de publicar, la página raíz, `firebase-config.js` y `app.js` respondieron HTTP 200; la configuración pública incluye el proyecto `gestor-empresa-74d8b`. `local-emulator-runtime.js` devuelve HTTP 404. El JavaScript publicado no contiene endpoints ni configuración de Emulator Suite.
- Firestore Rules: compilación correcta y salida CLI `released rules` para `gestor-empresa-74d8b`.
- Hosting: predeploy correcto, 9 archivos publicados y `release complete` en `https://gestor-empresa-74d8b.web.app`.
- No se hizo commit, push ni merge. No se borraron documentos ni se instaló/desinstaló Gestipro.
## Firma local de Release

`app/build.gradle.kts` acepta firma mediante las variables de entorno `GESTIPRO_RELEASE_STORE_FILE`, `GESTIPRO_RELEASE_STORE_PASSWORD`, `GESTIPRO_RELEASE_KEY_ALIAS` y `GESTIPRO_RELEASE_KEY_PASSWORD` de la sesión actual. Sin ninguna, Release queda unsigned; si se configura solo parte, Gradle falla. Para la actualización privada preparada ahora se usó el keystore local existente `%USERPROFILE%\.android\debug.keystore`, cuya firma coincide con la instalación del Vivo; conserva ese archivo en privado y con copia de seguridad. Esta identidad es solo para sideload interno, no para Google Play. Una clave Release nueva tendrá otra firma y exige una copia/migración de datos verificada antes de reemplazar la app. No guardes contraseñas en archivos del proyecto ni en Git.

Con las cuatro variables presentes, compila `:app:assembleRelease`; el APK firmado se llamará `app-release.apk`. Solo usa `adb install -r app/build/outputs/apk/release/app-release.apk` si la firma coincide con la app que ya está instalada. Si las firmas no coinciden, no instales ni desinstales: Android no puede actualizar el paquete con otra clave sin una migración de datos verificada.

El proyecto Spark permite Hosting y Firestore dentro de sus cuotas sin coste, pero al alcanzar el límite en Spark el servicio puede quedar desactivado hasta el siguiente ciclo, en vez de facturar el exceso. Cuotas oficiales vigentes: [Firebase Spark y reglas de facturación](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans), [cuotas de Firestore](https://firebase.google.com/docs/firestore/pricing), [cuotas de Hosting](https://firebase.google.com/docs/hosting/usage-quotas-pricing?hl=es). No vincular una cuenta de facturación.

## Despliegue realizado

Sitio publicado: **https://gestor-empresa-74d8b.web.app**.

Con la autorización de la usuaria y su confirmación de Spark, se ejecutaron desde la raíz del repositorio, en este orden:

```powershell
firebase.cmd deploy --only firestore:rules --project gestor-empresa-74d8b
firebase.cmd deploy --only hosting --project gestor-empresa-74d8b
```

Las reglas se desplegaron en `gestor-empresa-74d8b/(default)` antes que Hosting. Ambos comandos finalizaron correctamente. Después, `/`, `/firebase-config.js` y `/app.js` respondieron HTTP 200; el archivo exclusivo de emulador `/local-emulator-runtime.js` respondió HTTP 404. La configuración pública corresponde al proyecto real. No se desplegó Storage ni Functions. Spark no requiere vincular facturación para Hosting y Firestore dentro de sus cuotas; al agotarlas el servicio puede pausarse hasta el siguiente ciclo.

Build de Android con Registro rápido real, después de que Hosting y reglas estén publicados (ambas opciones ya tienen esos valores por defecto; se muestran para hacer explícita la configuración):

```powershell
.\gradlew.bat :app:assembleRelease `
  -PquickRegistrationEnabled=true `
  -PquickRegistrationWebBaseUrl=https://gestor-empresa-74d8b.web.app
```

Release también se puede desactivar explícitamente con `-PquickRegistrationEnabled=false`. El build local no cambia servicios remotos.

## Reversión prevista

La copia local de reglas anteriores se preparó en `docs/backups/firestore.rules.production-before-quick-registration-2026-12-10.txt`; el candidato desplegado también está respaldado en `docs/backups/firestore.rules.quick-registration-candidate-2026-12-10.txt`. Antes de revertir, revisar la versión activa en Firebase Console y anotar el ID de la versión de Hosting que se va a restaurar. Si el flujo falla:

1. Revertir Hosting desde Firebase Console, en el historial de versiones del sitio; o clonar la versión anterior guardada usando `firebase.cmd hosting:clone gestor-empresa-74d8b:gestor-empresa-74d8b@<VERSION_ANTERIOR> gestor-empresa-74d8b:gestor-empresa-74d8b:live --project=gestor-empresa-74d8b`.
2. Copiar la regla anterior a `firestore.rules` y desplegar únicamente Firestore:
   `Copy-Item -LiteralPath 'docs\backups\firestore.rules.production-before-quick-registration-2026-12-10.txt' -Destination 'firestore.rules' -Force`
   `firebase.cmd deploy --only firestore:rules --project gestor-empresa-74d8b`
3. Si después hay que reanudar el candidato local, copiar `docs\backups\firestore.rules.quick-registration-candidate-2026-12-10.txt` a `firestore.rules`. Verificar el proyecto antes de cada comando.
4. No desinstalar Gestipro ni borrar sus datos. Actualizar solo si la firma coincide; si no coincide, detener la prueba y preparar primero una migración/exportación verificable.

La copia anterior está guardada en `docs/backups/firestore.rules.production-before-quick-registration-2026-12-10.txt`, contrastada con la exportación de Firebase Console antes del despliegue. Para revertir, primero revisar el estado activo y autorizar explícitamente la reversión. `git` por sí solo no prueba qué versión está activa en Firebase.

## Prueba manual agrupada en Vivo y ordenador

Con Hosting y reglas publicados, y solo con una versión Android Release firmada con la identidad compatible:

1. En Vivo Y31 5G, inicia sesión con la cuenta de empresa verificada, abre Registro rápido y crea una invitación de 30 minutos.
2. En un ordenador con Internet, abre la URL HTTPS recibida, introduce el código y pulsa **Solicitar acceso**. Confirma la solicitud en Android.
3. Envía un registro ficticio de cada categoría en una sola sesión; comprueba contador y recepción en la bandeja Android. Revisa y acepta; verifica una sola fila en Room. Reintenta el mismo envío y confirma que no duplica.
4. Cierra la siguiente sesión desde Android y confirma que la página deja de enviar. Para caducidad, crea otra sesión corta y comprueba el rechazo tras su expiración.

No usar datos personales reales durante la primera prueba.
