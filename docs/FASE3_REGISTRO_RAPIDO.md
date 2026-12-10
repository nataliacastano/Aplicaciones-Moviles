# Fase 3 — Preparación para publicar Registro rápido

**Estado:** preparación local y pruebas aisladas completadas; publicación real bloqueada por verificaciones pendientes en Firebase Console. No se han desplegado reglas/Hosting ni modificado datos remotos.

## Auditoría del estado previo

- Android usa el proyecto Firebase `gestor-empresa-74d8b`, indicado por `app/google-services.json`.
- Firebase CLI identifica el proyecto `gestor-empresa-74d8b` y tiene un sitio Hosting predeterminado disponible en `https://gestor-empresa-74d8b.web.app`.
- Firebase registra la app Android `com.example.gestorempresa` y la app Web `Gestipro Registro rápido` (`1:75572280899:web:881e6874279b278b795ef6`). Su configuración cliente oficial está en `tools/quick-registration-poc/web/firebase-config.js`.
- La web diferencia loopback (emuladores) de Hosting (Firebase real); la configuración real coincide con el proyecto y con la app Web registrada.
- Android Release usa Firebase real y Registro rápido está habilitado por defecto con la URL oficial HTTPS. Release nunca selecciona emuladores. Debug usa el emulador únicamente si se pasa `-PfirebaseAuthEmulatorHost=...`; ya no lee ese ajuste de `local.properties`.
- `firestore.rules` conserva los bloques publicados de perfiles, registros sincronizados y conflictos: se compararon con `C:\Users\natal\Documents\reglas-firebase-actuales.txt`. Se restauró expresamente la condición de propietario original (`request.auth.uid == uid/companyUid`), sin añadir el requisito de correo verificado a permisos preexistentes. Los permisos de Protocolo B están añadidos solo en el archivo local, con autorización verificada separada para el alta rápida. La lista de tipos de sincronización añade `shift`, `weeklyTime`, `projectBudget` y `attachment`, que ya utiliza `HomeCloudSync`; no amplía acceso a cuentas anónimas ni a otras empresas.
- Firebase CLI no permite consultar las reglas publicadas ni los proveedores/dominios de Authentication. La usuaria facilitó la copia que confirmó como actual: `C:\Users\natal\Documents\reglas-firebase-actuales.txt` (SHA-256 `7D80A608A4728BB040FFFBAE6CB55F949CF3530180FB62F988AD8C26E8AC08C6`). Los tres bloques heredados se compararon íntegramente. Es una instantánea del momento de exportación; no se ha consultado ni modificado el estado remoto.

## Archivos preparados

- `firebase.json`: hosting estático desde `tools/quick-registration-poc/web`, cabeceras básicas y preflight de configuración.
- `tools/quick-registration-poc/web/firebase-runtime.js`: distingue localhost y valida proyecto, appId, sender ID, bucket y dominio de Firebase; rechaza valores de ejemplo.
- `tools/quick-registration-poc/web/firebase-config.js`: configuración Web oficial sin Analytics. Es pública para el cliente y se incluye desde el directorio de Hosting.
- `tools/quick-registration-poc/web/firebase-config.example.js`: plantilla sin credenciales privadas.
- `tools/quick-registration-poc/verify-hosting-config.mjs`: impide preparar Hosting si falta configuración válida.
- Android: `BuildConfig` recibe los campos públicos desde el cliente Android de `google-services.json`; los emuladores son opt-in solo para Debug y la tarea `verifyFirebaseVariantIsolation` verifica que Release use el proyecto real, HTTPS y ningún emulador.
- `firestore.rules`: propuesta local combinada, todavía no desplegada.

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

## Servicios que requieren comprobación en Firebase Console

La app Web ya está registrada. Antes de publicar, revisa en Firebase Console `gestor-empresa-74d8b`:

1. En **Authentication → Método de acceso**, confirma Email/Password y habilita **Anónimo** para el navegador.
2. En **Authentication → Configuración → Dominios autorizados**, confirma que `gestor-empresa-74d8b.web.app` está autorizado.
3. La copia facilitada de las reglas publicadas está en `C:\Users\natal\Documents\reglas-firebase-actuales.txt` (SHA-256 arriba). La comparación de los bloques anteriores ya se hizo; consérvala como reversión. No pulses Publicar ni ejecutes aún el despliegue.
4. Comprueba que Firestore `(default)` está activo y el proyecto sigue en Spark, sin cuenta de facturación vinculada.
5. En **Google Cloud → APIs y servicios → Credenciales**, confirma que la clave Firebase sigue limitada a APIs Firebase; no le habilites APIs ajenas como Generative Language.
6. No actives Storage ni Functions para este flujo.

Firebase CLI confirma ambas apps y el sitio Hosting. Sus comandos de Auth permiten importar/exportar cuentas, no leer proveedores ni dominios; no se usaron para evitar tocar usuarios. La CLI tampoco recupera las reglas activas. La usuaria confirmó que el proyecto sigue en Spark, Auth anónima está habilitada, el dominio está autorizado y Firestore `(default)` está activo. Falta que el equipo revise la restricción de la API key desde Console; no hay credenciales privadas en la web.

## Validación técnica y comprobaciones pendientes

Se ejecutó desde una Emulator Suite aislada, proyecto `demo-registro-rapido`, Authentication en `9099` y Firestore en `8180`:

- Protocolo B, incluida autorización, aislamiento, expiración, revocación, límite, catálogos mínimos, reintentos y denegaciones: **43/43**.
- Compatibilidad de perfiles/registros/conflictos heredados, incluida la conservación del permiso del propietario sin correo verificado: **8/8**.
- Web: **29/29**, con preflight positivo usando la configuración oficial y rechazo de configuración ausente o de otra app.
- Android: **118/118** pruebas unitarias locales pasaron en esta ejecución. `assembleDebug`, `assembleRelease`, `assembleDebugAndroidTest` y la verificación automática de aislamiento Firebase compilaron. Se intentó ejecutar el test de accesos en el Vivo, pero ADB perdió el dispositivo antes de arrancar el runner (`No connected devices`).
- La usuaria confirmó en Firebase Console Spark, Auth anónima, dominio autorizado y Firestore `(default)` activo. El estado remoto no se ha modificado ni se pudo volver a leer por CLI.

La compilación y el emulador no prueban el flujo por Internet. La copia facilitada de reglas se comparó, pero queda pendiente la sesión real después de publicar. No se ha probado una sesión real de Internet.

## Resultados comprobados el 10/12/2026

- Suite web: **29/29** pruebas pasaron.
- Firestore Emulator Suite aislada, proyecto `demo-registro-rapido`, Authentication en `9099` y Firestore en `8180`: **43/43** casos de Protocolo B y **8/8** regresiones de reglas heredadas pasaron (**51/51**). La nueva regresión comprueba permisos previos de propietario; los `PERMISSION_DENIED` son resultados esperados en casos negativos.
- Android: informe local de **118** pruebas unitarias, **0** fallos. `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` y `:app:verifyFirebaseVariantIsolation` finalizaron correctamente. Para Robolectric, `java.io.tmpdir` se configuró solo en la sesión de Gradle bajo `C:\Users\natal\Documents\Codex\.gestor-sqlite-tmp`; sin esa ruta Windows reproduce ocho `SQLiteCantOpenDatabaseException` en pruebas que crean bases temporales. No se desactivaron pruebas ni se cambiaron migraciones.
- Release por defecto se genera con `QUICK_REGISTRATION_ENABLED=true`, URL `https://gestor-empresa-74d8b.web.app`, Firebase `gestor-empresa-74d8b` y `AUTH_EMULATOR_HOST` vacío. El artefacto `app-release.apk` se firmó localmente con la misma identidad ya instalada en el Vivo. La clave permanece en `%USERPROFILE%\.android\debug.keystore`, fuera del repositorio. Es una firma de instalación privada, no una identidad apta para Google Play.
- Lectura de firma de solo lectura: paquete `com.example.gestorempresa`, certificado `Android Debug`, SHA-256 `fbb8fcbc1827fee453b2c5f4efac249d0adadb3a04b24f07b95b984c614c3a39`. La firma del nuevo Release coincide exactamente. No se instaló nada ni se accedió a los datos privados de la app.
- La prueba de interfaz de acceso de catálogo se añadió y `assembleDebugAndroidTest` compila. Su ejecución requiere dispositivo/emulador; este entorno no pudo arrancar el AVD por el error de aceleración `WHPX ... 0x80070005`.
- El preflight de Hosting validó la configuración Web oficial, sin Analytics; también rechaza configuraciones ausentes o que no correspondan a esta app.
- Firebase CLI confirmó el proyecto, las apps Android/Web y el sitio Hosting. La copia proporcionada coincide con los tres bloques heredados; su SHA-256 queda registrado arriba. La lista local de `records` amplía cuatro tipos ya utilizados por `HomeCloudSync`. La usuaria confirmó Spark, Auth anónima, dominio y Firestore activo. No se instaló la actualización, así que todavía no se ha comprobado el recorrido real conservando Room.
- **Sin despliegues ni cambios remotos.** Los tests usan exclusivamente el proyecto de demostración. No se conectó la variante release a emuladores.
## Firma local de Release

`app/build.gradle.kts` acepta firma mediante las variables de entorno `GESTIPRO_RELEASE_STORE_FILE`, `GESTIPRO_RELEASE_STORE_PASSWORD`, `GESTIPRO_RELEASE_KEY_ALIAS` y `GESTIPRO_RELEASE_KEY_PASSWORD` de la sesión actual. Sin ninguna, Release queda unsigned; si se configura solo parte, Gradle falla. Para la actualización privada preparada ahora se usó el keystore local existente `%USERPROFILE%\.android\debug.keystore`, cuya firma coincide con la instalación del Vivo; conserva ese archivo en privado y con copia de seguridad. Esta identidad es solo para sideload interno, no para Google Play. Una clave Release nueva tendrá otra firma y exige una copia/migración de datos verificada antes de reemplazar la app. No guardes contraseñas en archivos del proyecto ni en Git.

Con las cuatro variables presentes, compila `:app:assembleRelease`; el APK firmado se llamará `app-release.apk`. Solo usa `adb install -r app/build/outputs/apk/release/app-release.apk` si la firma coincide con la app que ya está instalada. Si las firmas no coinciden, no instales ni desinstales: Android no puede actualizar el paquete con otra clave sin una migración de datos verificada.

El proyecto Spark permite Hosting y Firestore dentro de sus cuotas sin coste, pero al alcanzar el límite en Spark el servicio puede quedar desactivado hasta el siguiente ciclo, en vez de facturar el exceso. Cuotas oficiales vigentes: [Firebase Spark y reglas de facturación](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans), [cuotas de Firestore](https://firebase.google.com/docs/firestore/pricing), [cuotas de Hosting](https://firebase.google.com/docs/hosting/usage-quotas-pricing?hl=es). No vincular una cuenta de facturación.

## Publicación (solo cuando la autorices expresamente)

Sitio previsto: **https://gestor-empresa-74d8b.web.app**.

Desde PowerShell, en la carpeta raíz del repositorio:

```powershell
firebase.cmd deploy --only firestore:rules,hosting --project gestor-empresa-74d8b
```

Este comando publicaría las reglas de `firestore.rules` y el contenido de Hosting configurado en `firebase.json`. **No ejecutarlo antes de revisar y aprobar los cambios de reglas.** No incluye Storage ni Functions.

Build de Android con Registro rápido real, después de que Hosting y reglas estén publicados (ambas opciones ya tienen esos valores por defecto; se muestran para hacer explícita la configuración):

```powershell
.\gradlew.bat :app:assembleRelease `
  -PquickRegistrationEnabled=true `
  -PquickRegistrationWebBaseUrl=https://gestor-empresa-74d8b.web.app
```

Release también se puede desactivar explícitamente con `-PquickRegistrationEnabled=false`. El build local no cambia servicios remotos.

## Reversión prevista

Antes de publicar, guardar/exportar desde Firebase Console una copia de la versión remota de reglas actualmente activa y conservar el release previo de Hosting. Si el flujo falla:

1. Restaurar el release anterior de Hosting en Firebase Console.
2. Volver a desplegar la copia exacta de reglas que estaba activa antes de la publicación, verificando el proyecto `gestor-empresa-74d8b`.
3. No desinstalar Gestipro ni borrar sus datos. Actualizar solo si la firma coincide; si no coincide, detener la prueba y preparar primero una migración/exportación verificable.

La reversión de reglas requiere la copia real descargada de Console; `git` solo contiene la versión local del repositorio y no prueba por sí mismo cuál está activa en Firebase.

## Prueba manual agrupada en Vivo y ordenador

Tras publicar y solo con una versión Android Release firmada con la identidad compatible:

1. En Vivo Y31 5G, inicia sesión con la cuenta de empresa verificada, abre Registro rápido y crea una invitación de 30 minutos.
2. En un ordenador con Internet, abre la URL HTTPS recibida, introduce el código y pulsa **Solicitar acceso**. Confirma la solicitud en Android.
3. Envía un registro ficticio de cada categoría en una sola sesión; comprueba contador y recepción en la bandeja Android. Revisa y acepta; verifica una sola fila en Room. Reintenta el mismo envío y confirma que no duplica.
4. Cierra la siguiente sesión desde Android y confirma que la página deja de enviar. Para caducidad, crea otra sesión corta y comprueba el rechazo tras su expiración.

No usar datos personales reales durante la primera prueba.
