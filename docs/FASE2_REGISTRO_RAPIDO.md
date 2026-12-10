# Fase 2 — Bandeja de revisión de registros rápidos

## Alcance implementado

- Android mantiene una escucha en tiempo real de `companyData/{uid}/quickInbox` filtrada por estado `PENDING`. La consulta se autoriza con la cuenta verificada de la empresa y no depende de la sesión temporal del navegador.
- La pantalla de Registro rápido muestra la bandeja debajo del estado de vinculación. Cada tarjeta presenta categoría, datos principales, estado, resumen, y acciones para revisar/guardar o rechazar.
- El diálogo permite revisar los campos recibidos y completar los obligatorios que falten. Para materiales, el proveedor debe existir en la base Room local de la empresa.
- Empleados, subcontratados, proveedores, materiales, servicios y proyectos se guardan mediante el DAO actual en el `HomeDatabase` de esa empresa.
- Room se amplía de la versión 12 a la 13 con `quick_registration_imports`, una tabla local de recibos de importación. La inserción del registro y el recibo se confirman juntos mediante una transacción Room.
- El ID de Room se deriva de la empresa y del identificador de origen Firestore. Un reintento local o desde otro dispositivo reutiliza el ID y no sustituye un registro preexistente. Si Room guarda y falla la actualización Firestore, repetir la acción recupera la fila y vuelve a intentar marcarla.
- La invitación recién creada usa una señal compartida con `replay = 1`, evitando perder el ID si la observación Compose empieza a recogerla después de la emisión. El listener de Firestore sigue siendo la fuente del estado actual.
- HomeCloudSync publica únicamente ID y nombre de proveedor en `quickSupplierReferences`; limpia referencias obsoletas con permisos de propietario. El navegador solo puede leerlas durante una sesión autorizada.
- Las reglas experimentales de Emulator permiten al propietario marcar una alta como `IMPORTED` o `REJECTED`. El navegador no puede revisar, modificar ni eliminar altas.
- El centro local selecciona Java 21 o posterior en `JAVA_HOME`, `ANDROID_STUDIO_JDK`, Android Studio o `PATH`; aísla la configuración CLI dentro de la carpeta de la PoC; comprueba puertos y muestra un error explícito en lugar de habilitar formularios si Firebase falla.
- El host del emulador ahora también se puede activar desde `local.properties`, que Android Studio mantiene fuera de Git. Así se puede compilar e instalar la variante de pruebas con el botón Run del IDE sin añadir argumentos de terminal ni habilitar Firebase real.

## Validaciones en Android

- Empleado: nombre y apellidos alfabéticos, DNI con letra de control, teléfono español, correo, jornada completa/parcial, salario no negativo, NSS de 12 dígitos, residencia y dirección.
- Subcontratado: nombre comercial y oficio; contacto, CIF/DNI, teléfono, correo y tarifa son opcionales, pero se validan cuando se aportan.
- Proveedor: nombre de empresa; los datos de contacto son opcionales y se validan cuando se aportan.
- Material: proveedor de la misma base de empresa, nombre, unidad y precio no negativo.
- Servicio/proyecto: nombre, ubicación y fechas ISO válidas; la fecha final no puede ser anterior a la inicial. Los servicios no reciben cliente ficticio.

## Seguridad y límites

- Los archivos de reglas tocados pertenecen solo a `tools/quick-registration-poc`; no se cambian reglas raíz ni se despliega nada.
- El proyecto continúa restringido a `demo-registro-rapido` y Firebase Emulator. El centro no usa autenticación o datos de producción.
- Los pendientes permanecen revisables después de caducar, cerrar o revocar la sesión web.
- El identificador determinista hace idempotente la incorporación en Room y en la sincronización de registros existente. La confirmación visible final en otro dispositivo sigue dependiendo de que HomeCloudSync complete su sincronización.

## Estado de verificación

- `:app:compileDebugKotlin` terminó correctamente en esta revisión (`BUILD SUCCESSFUL`, Gradle 9.6.0, Java 17, modo offline).
- `:app:assembleDebug` también terminó correctamente con `firebaseAuthEmulatorHost=127.0.0.1`; se generó el APK local de depuración indicado abajo.
- `node --check` terminó correctamente para `start-center.mjs`, `web/app.js`, `poc-phase1-regression.test.mjs` y `poc-protocol-b.test.mjs`.
- Se añadieron pruebas Robolectric/Room para seis categorías, reintento idempotente y validación de empleado; y una regresión de reglas para consulta pendiente por empresa, importación/rechazo por propietario y denegación al navegador. La clase Room **no llegó a ejecutar sus dos métodos**: primero falló porque Robolectric SDK 36 requiere Java 21; se fijó la prueba a SDK 35. Después, el entorno bloqueó la creación del archivo de bloqueo de Robolectric (`Couldn't create lock file ...\.robolectric-download-lock`, `Acceso denegado`), incluso al aislar el directorio bajo `app/build`. Por eso no se declara que las pruebas Room hayan pasado.
- La regresión de Firestore Emulator no se ejecutó en esta revisión; no había emulador local activo en los puertos esperados y no se inició otro proceso para evitar interferir con el emulador que puede estar usando Android Studio.
- Firebase CLI 15.38.1 respondió correctamente al ejecutarse con `XDG_CONFIG_HOME` local y `CI=1`; sin aislamiento intentó escribir en `C:\Users\natal\.config` y recibió `EPERM`. El lanzador aplica ese aislamiento solo al proceso local.

## Comprobación pendiente en Android Studio

La compilación Kotlin ya se comprobó. Para cerrar la fase queda probar el flujo con Firebase Emulator y datos ficticios, y ejecutar `QuickRegistrationRoomImporterTest` en Android Studio, donde Robolectric podrá crear su archivo temporal con los permisos normales del usuario. La regresión de reglas requiere la Emulator Suite. No ejecutar despliegues ni cambiar reglas de producción.

## Instalar y probar en Vivo Y31 5G (solo entorno local)

1. En Android Studio, abre el `local.properties` de la raíz del proyecto y añade `firebaseAuthEmulatorHost=127.0.0.1` en una línea nueva. No lo compartas ni lo subas a Git.
2. Conecta el Vivo al ordenador por USB, activa Opciones de desarrollador y Depuración USB, y acepta el aviso de confianza del teléfono.
3. En Android Studio, selecciona el Vivo en el selector de dispositivo y pulsa **Run ▶**. El IDE instalará la app de depuración ya configurada para los emuladores locales.
4. En el Explorador de archivos, abre `tools/quick-registration-poc/open-center.cmd`. El centro arranca Auth y Firestore con el proyecto de demostración, prepara el puente USB local y abre el navegador. Si aparece una página de error, no continúes con el formulario; lee el mensaje mostrado.
5. Si aún no tienes usuario ficticio, crea una cuenta desde Android con un correo inventado. El emulador no envía correos reales: abre otra pestaña en `http://127.0.0.1:4000`, entra en **Authentication > Logs**, y abre el enlace local de verificación que aparece allí. Después inicia sesión de nuevo en Android.
6. En Android, entra a **Registro rápido desde ordenador**, genera el acceso y comparte el código/enlace con el navegador del mismo ordenador.
7. Envía un empleado ficticio en el navegador. La solicitud de vinculación debe aparecer en Android sin salir de la pantalla; confírmala. Cuando el alta llegue, aparecerá en **Registros pendientes de revisión** aunque cierres o revoques después la sesión del navegador.
8. Pulsa **Revisar y guardar**, completa los campos obligatorios que falten y confirma. Vuelve al listado de empleados para comprobar que aparece una vez. Repetir el envío no debe duplicar el registro.
9. Para detener el entorno, abre `tools/quick-registration-poc/stop-center.cmd`. Esto solo detiene los procesos locales.

## Revisión complementaria — 2026-12-09

- El navegador conserva en `sessionStorage` únicamente el ID del intento pendiente, nunca el contenido del formulario. Si se pierde la respuesta de Firestore, consulta primero ese mismo documento al servidor y reconoce un envío ya aceptado/procesado en vez de crear otra alta o incrementar de nuevo el contador. Si se editan los datos, genera un ID nuevo sin sobrescribir el anterior.
- Las reglas experimentales del protocolo B admiten `REJECTED`, igual que la configuración que arranca el centro local y la acción de rechazo de Android.
- `start-center.mjs` obtiene `adb.exe` de `ANDROID_HOME`, `ANDROID_SDK_ROOT`, `local.properties` o la ubicación estándar. Reintenta revisar los puentes y `/api/status` incluye si ADB confirma 8080 y 9099, además del error concreto. Esto detecta el puente en el ordenador; no sustituye la validación del teléfono.
- La configuración Android compilada seguía indicando `demo-registro-rapido`, Auth `127.0.0.1:9099`, Firestore `127.0.0.1:8080` y tráfico HTTP permitido solo en debug. El host y los emuladores locales no explican por sí solos el error observado en el Vivo; su causa exacta no está demostrada porque ADB no detectó un dispositivo durante esta revisión.
- Pruebas ejecutadas en esta revisión: protocolo A experimental 27/27; protocolo B 38/38; regresión Fase 1 4/4; sintaxis Node de `start-center.mjs`, `web/app.js` y pruebas 0 errores. Estas pruebas de reglas usaron el Emulator Suite local.
- Compilación Kotlin y APK debug completados correctamente durante la revisión de conectividad anterior. Las pruebas unitarias `QuickRegistrationCodeTest` y `QuickRegistrationCountdownTest` pasaron (4/4). `QuickRegistrationRoomImporterTest` sigue sin poder ejecutar: Robolectric no puede crear `C:\Users\natal\.robolectric-download-lock` (`Acceso denegado`). No se marca como superada.
- Se probó la parada del centro existente: el servidor web se cerró, pero Windows no terminó los PID de Firebase; los puertos de Emulator Suite siguieron activos. Se reinició el centro sin iniciar una segunda copia de Firebase, después de comprobar que los PID actuales coincidían con el Hub y emuladores guardados para la PoC demo. La nueva instancia respondió HTTP 200 y `/api/status` informó `auth: true`, `firestore: true`, `emulatorsReused: true`.
- El diagnóstico ADB de esa instancia fue concluyente para este entorno: `available: true`, `deviceCount: 0`, `reverseReady: false`, `No hay ningún teléfono conectado y autorizado por ADB.` No se pudo obtener Logcat del Vivo.
- Un segundo intento de parada devolvió HTTP 403: el archivo de estado aún contenía el PID y token de la instancia anterior, que no coincidían con el servidor activo. La causa de esa sobrescritura no pudo confirmarse. Se corrigió el cierre API para que el proceso web termine y no pueda seguir escribiendo estado; la instancia activa no carga ese cambio hasta reiniciarse. Por tanto, el inicio/reuso quedó probado; la parada completa de Firebase sigue bloqueada por permisos de terminación y el arreglo del token debe comprobarse después de un reinicio limpio.

### Pendiente para cerrar Fase 2

- Conectar el Vivo, pulsar Run con `firebaseAuthEmulatorHost=127.0.0.1`, abrir el centro actualizado y comprobar que `/api/status` confirma `adb.reverseReady: true`.
- Obtener Logcat de `QuickRegistration`, `FirebaseAuth` y Firestore durante la lectura `Source.SERVER`; hasta entonces, el error de red en el dispositivo sigue sin causa confirmada.
- Ejecutar `QuickRegistrationRoomImporterTest` en un entorno donde Robolectric pueda crear su bloqueo, o migrarla a una prueba instrumentada cuando haya un dispositivo disponible.
- Probar en navegador real el reintento tras una respuesta perdida, los seis formularios y la recepción/importación desde Android. La prueba de reglas cubre las autorizaciones, pero no reemplaza ese flujo visual de extremo a extremo.

El APK de depuración generado durante esta revisión está en `app/build/outputs/apk/debug/app-debug.apk`; fue compilado con `127.0.0.1` como host del emulador. Para seguir usando Run desde Android Studio, deja la propiedad local del paso 1 configurada.

## Diagnóstico y estabilización — 2026-12-09

- La captura `%TEMP%\gestor-firestore-2026-12-09T10-56-22-342Z.log` sí contiene Logcat. Firestore registra `UNAUTHENTICATED` y `FirestoreCallCredentials: Failed to get auth token`, cuya causa anidada es `INVALID_REFRESH_TOKEN`. El fallo ocurre al obtener credenciales: no es un error de puertos ni una denegación de reglas. El archivo informa cero bytes nuevos del log de Firestore Emulator. También aparecen avisos de App Check sin proveedor, que el SDK sustituye por un token placeholder; no son el error fatal.
- La explicación compatible con la evidencia es que Android conservó una sesión de Firebase Auth cuyo refresh token el emulador ya no acepta. El emulador mantiene su estado de Auth en memoria; un reinicio o un borrado de ese estado invalida tokens persistidos por la app. La captura demuestra el token inválido, pero no permite afirmar qué acción concreta lo invalidó.
- `FirebaseEmailAuthService.actualizarSesion()` ahora reconoce `INVALID_REFRESH_TOKEN` en los errores Firebase envueltos y cierra únicamente esa sesión inválida cuando la variante es debug y apunta al emulador. Los errores de red y otros fallos temporales conservan la sesión. Al reintentar conexión, Android fuerza primero la actualización de Auth y luego hace la lectura de Firestore; si la credencial está caducada, la app vuelve al inicio de sesión para autenticar de nuevo. No se borran datos de Room.
- La bandeja distingue la carga inicial de una lista vacía, muestra un indicador hasta recibir la primera respuesta y desactiva las acciones concurrentes. Los errores de autenticación, permisos y conectividad tienen mensajes específicos también en la bandeja y al guardar.
- Se endureció la validación de salario, precio y tarifa para rechazar `Infinity` y otros importes no finitos. La importación de las seis categorías sigue escribiendo el registro y su recibo idempotente en una transacción Room; solo se invoca desde «Guardar en la empresa». Rechazar actualiza el estado remoto sin insertar en Room. Si falla el marcado remoto después de guardar localmente, el recibo permite repetir sin duplicar.
- Revisión estática de las reglas experimentales: las altas exigen sesión activa y no caducada, la revocación/cierre impiden nuevos envíos y el contador de sesión limita a 200. No ejecuté pruebas de reglas en esta revisión porque su preparación limpia Firestore Emulator y el equipo puede tener datos ficticios locales que deben conservarse.
- Verificación: `:app:compileDebugKotlin` compiló correctamente. Pasaron 9 pruebas unitarias: refresco inválido (2), importación Room de las seis categorías e idempotencia/validaciones (3, base de datos en memoria), códigos de invitación (2) y contadores de tiempo (2). El entorno temporal de Robolectric se aisló bajo `app/build` para no escribir en el perfil de Windows. No se ejecutaron pruebas contra Firebase Emulator ni producción.
- `:app:assembleDebug` terminó correctamente y generó `app/build/outputs/apk/debug/app-debug.apk` con `AUTH_EMULATOR_HOST=127.0.0.1` y el centro local `http://127.0.0.1:4173`.
- No se modificaron reglas productivas, no hubo despliegues y no se hizo commit ni push. La prueba final del flujo de login y Firestore con el Vivo aún requiere instalar la compilación debug actualizada y autenticarse de nuevo si la sesión del emulador ya no es válida.

## Diagnóstico adicional del Vivo — 2026-12-09

- Comprobación directa con el `adb.exe` de `local.properties`: el Vivo aparece como `device`; `adb reverse --list` confirma `tcp:9099` y `tcp:8080`.
- El centro informa `demo-registro-rapido`, `auth: true`, `firestore: true` y `adb.reverseReady: true`. `FirebaseEmailAuthService` crea la app secundaria con `projectId=demo-registro-rapido`; el `BuildConfig` debug y el manifiesto permiten el host local y HTTP solo en debug. No se encontró una discordancia demostrable de proyecto ni de puertos.
- Se inició Gestor Empresa `.pruebas` para comprobar proceso y Logcat; no había excepción de Auth/Firestore en el proceso. Al capturar, la pantalla de Registro rápido no estaba abierta y el dispositivo pasó a WhatsApp, así que **no se reprodujo el error ni se puede afirmar qué excepción lo causa**.
- Para obtener una captura reproducible se añadió `recoger-diagnostico-firestore.cmd`. Ábrelo, vuelve a Gestor Empresa y pulsa «Reintentar conexión» una vez durante los 3 minutos. Guardará en `%TEMP%` el Logcat del proceso de la app y un resumen del cambio del log del emulador, sin borrar logs ni datos.

### Resultado de la captura compartida — 2026-12-09

- El archivo `%TEMP%\gestor-firestore-2026-12-09T10-45-00-758Z.log` solo contiene el resumen `bytes nuevos=0, errores/reglas=0` y la nota de que no se copiaron los logs completos. No contiene líneas Logcat ni una excepción Firebase/Firestore. Por tanto, esa ejecución no demuestra la causa del error en el teléfono y tampoco permite confirmar si la petición llegó a Firestore Emulator.
- Se identificó un fallo en el recolector: conectaba stdout y stderr de `adb logcat` al mismo `WriteStream`; al terminar uno de los pipes, Node podía cerrar el archivo antes de que el otro terminara de volcar. El recolector actualizado conserva ambos flujos en memoria con un límite de 32 MiB, espera el cierre de `adb logcat` y escribe después una cabecera con proyecto, estado de emuladores, puentes, intervalo y cantidad de bytes capturados. Si ADB no entrega logs, ahora lo indica expresamente.
- Comprobación actual del dispositivo: ADB detecta el Vivo como `device` y confirma el reverse de 9099 y 8080. El proceso de Gestor Empresa está activo, pero el Logcat reciente del proceso no contiene líneas coincidentes con Firebase/Firestore, `offline`, errores de red o excepciones. No se reprodujo aquí el error; por eso no se atribuye una causa al SDK ni se modifica el código de conexión Android.
- La única corrección realizada en este paso es al diagnóstico local. Hay que volver a abrir `recoger-diagnostico-firestore.cmd`, permanecer en Registro rápido, pulsar «Reintentar conexión» durante la captura y compartir el nuevo archivo generado en `%TEMP%`. No hace falta reinstalar la app para probar el recolector corregido.

## Validación compartida, campos opcionales y teléfono internacional — 2026-12-09

### Línea general de la aplicación

- El correo electrónico y el número de Seguridad Social del empleado ahora son opcionales en alta y edición. Si se dejan vacíos se aceptan; si se introducen, se validan. DNI/NIE y nombre usan funciones compartidas entre alta/edición y revisión de registros rápidos.
- El correo de proveedores y subcontratados también usa la misma validación de formato en alta, edición y revisión rápida.
- Los formularios Android utilizan el selector internacional de teléfono existente (país, bandera y prefijo) y conservan el número como E.164 en Room. El formulario de revisión rápida también usa ese selector.

### Registro rápido desde ordenador

- Los formularios de empleado, proveedor y subcontratado incluyen selección/búsqueda de país y prefijo. El catálogo web local se genera con metadatos de libphonenumber 9.0.40 y contiene 245 regiones, prefijos de llamada, longitudes nacionales posibles y nombres en español; no depende de un servicio o biblioteca web en tiempo de ejecución. España aparece primero. Un número local se valida por longitud, se normaliza al formato E.164 y se conserva la región; pegar un número internacional completo también detecta el prefijo. Italia y el Vaticano conservan el cero inicial significativo.
- La importación Room valida el país y el número, acepta teléfonos internacionales y normaliza al mismo formato E.164. Para registros antiguos o entradas locales sin país aplica España como valor predeterminado. Correo y NSS de empleado son opcionales en formulario, reglas de desarrollo y capa de importación, y se validan cuando se rellenan.
- Las reglas de desarrollo admiten los campos opcionales sin relajar autorización, pertenencia a empresa, caducidad, revocación ni el límite de sesión. La importación de las seis categorías sigue siendo transaccional e idempotente y se ejecuta únicamente tras la aceptación explícita en Android.

### Pruebas ejecutadas en esta revisión

- Android: `:app:testDebugUnitTest` con 20 pruebas seleccionadas, 0 fallos: importador Room (9), validaciones de empleado opcionales y compartidas (5), códigos de acceso (2), formato telefónico (2) y caducidad de sesión (2). La compilación Kotlin requerida por el conjunto terminó correctamente.
- Web: `npm.cmd run test:web`, 20/20 superadas; incluye recuperación de sesión, transiciones de pantallas, conservación del formulario ante error, validación común, opcionales, selector completo, longitudes por región y conservación del cero significativo de Italia.
- Firestore Emulator aislado con reglas experimentales de desarrollo: 7/7 superadas; incluyeron envío atómico, idempotencia/reintento, aislamiento, autorización/caducidad/revocación/límite, campos opcionales y formatos telefónicos nacional e internacional. Se usó un puerto de prueba separado (8180), no el centro activo. La instancia de prueba se cerró y se retiró su configuración temporal.
- Centro principal: `GET /` respondió HTTP 200 y `/api/status` indicó `demo-registro-rapido`, `auth: true`, `firestore: true`. En esta comprobación ADB informó cero dispositivos conectados; por tanto no hubo prueba visual o envío desde el Vivo durante esta revisión.

### Pendiente de comprobación manual

- Android cambió: instalar con **Run** en Android Studio para que el Vivo use los campos opcionales, validación compartida y selector actualizado.
- Recargar la pestaña web del centro para cargar JavaScript actualizado. La sesión debe seguir recuperándose desde el almacenamiento de sesión ya vinculado.
- En el Vivo y el ordenador, probar un empleado con correo/NSS vacíos y teléfono español; después probar un número extranjero. Aceptar el registro desde la bandeja y confirmar que aparece una sola vez. Probar también el rechazo y un reintento de envío.
- El selector web incluye las 245 regiones que publica libphonenumber 9.0.40. No se verificó la interfaz actualizada en un Vivo en esta sesión porque ADB no encontró el dispositivo.

No se modificaron reglas productivas, no se desplegó, no se borraron datos de aplicación y no se hizo commit ni push.

### Reproducción adicional del rechazo de escritura — 2026-12-09

- La escritura de la web es un batch atómico de dos operaciones: crear `companyData/{empresa}/quickInbox/{submissionId}` como `PENDING` y aumentar `recordCount` en la sesión en uno. Las reglas exigen en conjunto identidad anónima del navegador, sesión activa y no caducada, invitación `AUTHORIZED`, lock que apunta a esa invitación, cuota disponible y payload válido. Un rechazo del batch no deja solamente el pendiente ni incrementa solo el contador.
- Se añadió al protocolo B el caso `27b` con un empleado válido, teléfono E.164 y correo/NSS omitidos, en sesión autorizada sintética; pasó en ambas ejecuciones completas 40/40 del emulador aislado (fixture del centro y fixture B).
- El equipo había informado una batería anterior de 38 casos; en esta revisión se ejecutó la suite ampliada, 40/40 con cada fixture. Estas sesiones sintéticas no reproducen la identidad ni los documentos de la sesión del Vivo que recibió `permission-denied`.
- No se puede atribuir todavía el rechazo concreto a UID, empresa, estado, lock, cuota o validación del payload: ADB informó cero dispositivos durante esta revisión y el centro no expone los detalles privados de la sesión en `/api/status`. No se cambiaron ni relajaron reglas por conjetura. En la web, si el batch falla, el formulario se conserva y el mensaje identifica ahora la operación (`crear el pendiente y actualizar el contador`) junto con `permission-denied`.
- Para cerrar ese incidente hace falta una repetición controlada con el Vivo conectado/ADB autorizado y capturar el error exacto de Firestore en Android y navegador. No hace falta reinstalar por el diagnóstico de reglas; sí por los cambios Android de teléfono y validaciones.

## Avances en continuidad — 2026-12-09

- El catálogo web dejó de ser una lista manual de 60 países: se generó localmente desde el artefacto libphonenumber 9.0.40 que ya estaba en el caché Gradle del proyecto. Incluye las 245 regiones admitidas, longitudes nacionales posibles y patrones numéricos; no se añadió una dependencia de ejecución al navegador.
- La validación telefónica web usa las longitudes y patrones nacionales del catálogo y conserva el cero inicial de Italia/Vaticano; se añadió una prueba Android equivalente para estos casos. La prueba web adicional pasa junto con los casos de España, Francia, Reino Unido, EE. UU. y números internacionales pegados.
- En las reglas experimentales B, las referencias de proveedores ahora requieren que la sesión corresponda a la empresa y a la invitación que figura en el lock, y que la invitación esté `AUTHORIZED` para el UID del navegador. La consulta web sigue siendo una colección sin filtros, compatible con Firestore; los escritores quedan restringidos a referencias con el único campo `name`.
- Se añadieron dos regresiones: el envío atómico de un empleado válido en sesión autorizada con correo/NSS omitidos; y la denegación de referencias tras desalinear el lock o revocar la invitación.
- La primera versión de la regla intentó comprobar `resource.data` en el permiso de `list`; Firestore rechazó la consulta sin filtros. Se retiró esa condición de lectura y se mantiene el control de forma mínima en creación/actualización, que sí permite consultas de colección.
- Verificación de reglas: Protocolo B completo **40/40** con `firestore-phase1-dev.rules` y **40/40** con `firestore-protocol-b.rules`, ambos en el emulador aislado 8180 y proyecto demo. El JAR local se arrancó directamente porque `firebase.cmd emulators:start` se detenía antes de abrir puertos. El proceso de 8180 se cerró después.
- Verificación web actualizada: **20/20**. Verificación Android actual: **21/21 seleccionadas**; se comprobó equivalencia de número español inválido y teléfonos de Francia/Italia. `/api/status` del centro siguió informando Auth/Firestore activos para `demo-registro-rapido`; ADB informó cero dispositivos.
- Sigue pendiente reproducir el `permission-denied` de la sesión real del Vivo. El test de empleado autorizado demuestra que las reglas actuales aceptan el payload de empleado probado; no permite identificar qué documento, UID o estado tenía la sesión real cuando falló.

No se desplegaron reglas ni se modificó producción.

- APK debug regenerado correctamente con `:app:assembleDebug`: `app/build/outputs/apk/debug/app-debug.apk` (27,766,824 bytes). Para instalarlo en el Vivo, seleccionar el dispositivo y pulsar **Run** en Android Studio.

- El mensaje web de `permission-denied` ya no atribuye el rechazo únicamente a sesión/cuota: explica que puede ser autorización, límite o validación del payload, confirma que el lote y contador no cambiaron y conserva el formulario. La prueba web verifica ese texto.

## Selector internacional simplificado — 2026-12-09

- En los formularios web se eliminó el campo de búsqueda separado «Buscar país o prefijo». El selector nativo único conserva España (+34) por defecto y muestra nombre, bandera y prefijo en cada opción.
- El nombre del país aparece al inicio de cada opción para permitir la búsqueda por escritura propia del desplegable nativo del navegador, sin añadir altura al formulario. El prefijo sigue visible en la opción; la búsqueda específica por prefijo depende del navegador y no se promete como comportamiento uniforme.
- La pantalla Android ya coloca la búsqueda dentro del selector modal de países y no tenía un campo de búsqueda adicional encima del teléfono; se conserva ese patrón sin cambios.
- Validación y almacenamiento no cambian: el número continúa validándose según el país y se guarda en E.164.
- Comprobaciones de este ajuste: suite web **21/21** y análisis sintáctico de `app.js`; el selector Android existente pasó las pruebas unitarias de formato telefónico seleccionadas. No se conectó el Vivo en esta sesión.
- Para aplicar el cambio web basta recargar la pestaña del centro. No hace falta reinstalar Android por este ajuste visual.

## Catálogos reutilizables en formularios — 2026-12-09

### Campos y fuentes existentes

| Registro | Campo reutilizable o clasificación real | Fuente y comportamiento |
| --- | --- | --- |
| Empleado | Oficio; jornada completa/parcial | Oficios distintos de empleados y subcontratados de Room; jornada conserva `COMPLETO` / `PARCIAL`. Se puede elegir una sugerencia o escribir otra. |
| Subcontratado | Oficio | Mismo catálogo de oficios de Room. No se creó una categoría nueva. |
| Proveedor | Nombre de empresa al asignarlo a un material | El selector existente usa referencias mínimas de proveedores. `ProveedorEntity` no tiene campo de clasificación, así que no se inventó. |
| Material | Unidad de medida y proveedor | Unidades distintas usadas por materiales de Room; proveedor desde `quickSupplierReferences`. El modelo no tiene tipo/categoría. |
| Servicio | Tipo de trabajo: servicio | Se conserva el selector real `SERVICIO` / `PROYECTO`, que se guarda en `UnidadTrabajoEntity.tipo`; no hay otra categoría en el modelo. |
| Proyecto | Tipo de trabajo: proyecto | El mismo campo existente distingue servicio/proyecto. No se añadió una clasificación artificial. |

### Sincronización mínima y seguridad

- Android publica a Firestore solo con build **debug** y host de Auth Emulator configurado. No intenta publicar estos catálogos desde una compilación conectada al Firebase normal/producción.
- Las nuevas colecciones experimentales son `companyData/{empresa}/quickTradeReferences/{hash}` y `quickUnitReferences/{hash}`. Cada documento contiene únicamente `{ name }`; los identificadores SHA-256 se derivan de nombres normalizados para evitar duplicados por mayúsculas, espacios o tildes.
- Los oficios salen exclusivamente del campo `oficio` de empleados/subcontratados y las unidades del campo `unidadMedida` de materiales. No se suben fichas, nombres de trabajadores, teléfonos, salarios, correo, precios ni datos financieros.
- La publicación ocurre después de reconciliar Room con la copia remota. Solo añade o actualiza referencias; no elimina datos existentes. Por esa restricción, una opción histórica puede seguir apareciendo aunque el registro que la originó ya no exista.
- El navegador abre los listeners solo durante una sesión autorizada, ve únicamente nombres de su empresa y no puede crear, editar ni borrar referencias. Caducidad, revocación, UID, empresa e invitación siguen comprobándose con las reglas experimentales.
- La web usa sugerencias filtrables con `<datalist>` para oficio y unidad, permite escribir un valor nuevo y conserva la selección del formulario mientras llegan actualizaciones. El proveedor mantiene su desplegable actual.
- Android normal, edición y revisión de pendientes usan sugerencias filtrables desde Room para oficios y unidades; jornada mantiene sus dos valores existentes. Los servicios/proyectos muestran el tipo que ya contiene el registro.

### Comprobaciones y pendiente

- Web: **23/23** pruebas automatizadas y `node --check web/app.js` superados.
- Firestore Emulator aislado en `127.0.0.1:8180`, proyecto demo: Protocolo B **41/41** con `firestore-protocol-b.rules` y **41/41** con `firestore-phase1-dev.rules`; regresión Fase 1 **7/7**. Incluye lectura de los catálogos por sesión autorizada, aislamiento entre empresas, campos mínimos, prohibición de escritura del navegador y rechazo al caducar o revocar.
- El emulador aislado se detuvo y el puerto 8180 quedó cerrado. El centro local 8080 no fue usado por estas pruebas.
- La compilación/pruebas Android no se pudieron completar porque Gradle reportó acceso denegado al bloqueo de su distribución local (`gradle-9.6.0-bin.zip.lck`). `git diff --check` pasó. No se tocó Gradle global ni se terminaron procesos desconocidos.
- Falta compilar e instalar con **Run** en Android Studio y comprobar visualmente el flujo en el Vivo. Para la web, basta recargar la pestaña. La lectura desde Android y la sincronización de opciones entre dispositivos no se probaron en el Vivo durante esta sesión.
- No se modificaron las reglas de Firebase de producción, no se desplegó, no se borraron documentos y no se hizo commit ni push.

## Verificación ampliada de importación e idempotencia — 2026-12-09

- Se amplió la prueba Room de los seis tipos para comprobar los campos persistidos, no solo el número de filas: oficio, contacto, CIF/DNI, teléfono E.164, tarifa, proveedor asociado, unidad, precio, tipo de trabajo, ubicación, cliente y fechas.
- El importador recorta espacios de los datos opcionales de contacto y correo antes de guardar. Mantiene email/NSS opcionales, valida su formato cuando se rellenan y conserva la normalización internacional del teléfono. Esto evita que el formulario acepte un email rodeado de espacios y Room lo persista con esos espacios.
- El guardado del registro y del recibo de idempotencia sigue en una sola transacción Room. Una repetición con el mismo `submissionId` devuelve la misma fila para las seis categorías; cambiar datos en la revisión antes de aceptar no crea una fila hasta pulsar Guardar.
- Pruebas ejecutadas en esta revisión: `:app:testDebugUnitTest --tests com.example.gestorempresa.data.quickregistration.QuickRegistrationRoomImporterTest` pasó **9/9**; `npm.cmd run test:web` pasó **23/23**; `node --check web/app.js` y `git diff --check` pasaron. Las dos ejecuciones anteriores del test Android durante esta iteración incluyeron una falla del runner JUnit al exigir retorno `Unit`; se corrigió el test y la ejecución final completa pasó.
- Se lanzó además la suite Android completa: **106 tests completados, 96 pasaron y 10 fallaron**. Los fallos están en `ProfileRepositoryTest` (migración SQLite y comparación de imagen), `PendingPdfDocumentsTest` (2 errores SQLite), `WorkZonesTest` (SQLite), `HomeDatabaseTest` (4 errores SQLite) y `HomeWorkspaceTest` (una aserción de resumen esperaba 100 y obtuvo 50). El test de importador de Registro rápido pasó dentro de la suite y también en ejecución aislada; no cambié esos módulos ajenos porque requieren investigación independiente.
- Las comprobaciones previas de seguridad siguen siendo las del emulador aislado: protocolo B **41/41** con cada una de las dos reglas experimentales y regresión Fase 1 **7/7**. No volví a ejecutar esa suite en esta iteración; no se modificaron las reglas.
- La compilación de pruebas Android pasó, y el Vivo había confirmado previamente el flujo de empleado según el equipo. Sigue pendiente una única prueba agrupada en Vivo con los otros cinco tipos: subcontratista, proveedor, material ligado al proveedor, servicio y proyecto; revisar/editar al menos uno, guardar, confirmar que entran una sola vez en sus listados y que el equipo mantiene la autorización de sesión. El formulario web actualizado solo requiere recarga.
- La sincronización de catálogos sigue limitada a nombres de oficio/unidad y al identificador/nombre del proveedor. El formulario no consulta empleados ni datos salariales o financieros. En el modelo existente no hay clasificación de proveedor/material aparte del proveedor asociado/unidad; servicio/proyecto se clasifican con el tipo existente. No se inventaron campos nuevos.
- `:app:assembleDebug` pasó y generó `app/build/outputs/apk/debug/app-debug.apk`; los cambios de normalización del importador requieren instalar esta compilación para probarlos en el Vivo.

No se ejecutó ni se desplegó nada contra producción; tampoco se borraron datos ni se hizo commit/push.

## Continuidad de documentos, galería y edición — 2026-12-09

- Se añadió un escáner local multipágina para adjuntos: permite fotografiar o elegir páginas, ordenarlas y retirarlas antes de guardar, escoger el tipo documental y una caducidad opcional, y generar un PDF A4 manteniendo la proporción de cada página. El PDF se registra en Room solo tras la acción explícita de guardar; los archivos temporales se limpian al cancelar o tras completar el guardado.
- Las fotografías de proyectos, servicios y materiales se muestran completas con su proporción original al confirmarlas. El visor de fichas permite recorrer las fotografías relacionadas, ampliarlas con gesto de pinza, abrirlas/compartirlas y borrar la fotografía activa con confirmación.
- Guardar una edición sin cambios ya no provoca escrituras innecesarias en perfil, empleado, movimiento y los formularios del catálogo revisados.
- La compilación de fuentes Android (incluidos Kotlin y KSP) terminó correctamente como parte de `:app:testDebugUnitTest`.
- Resultado real de la suite completa en esta revisión: **106 tests completados; 98 pasaron y 8 fallaron**. Quedan fallos de apertura SQLite persistente en `ProfileRepositoryTest.migracionCuatroACincoConservaUsuarios`, ambos casos de `PendingPdfDocumentsTest`, `WorkZonesTest.storesSeveralZonesWithLocationAndRemovesThem` y los cuatro casos de `HomeDatabaseTest`. El importador rápido pasó en esta ejecución. Se probó también una ruta temporal bajo `app/build`; no cambió los ocho fallos SQLite, así que no se atribuyen a datos de producción ni se ocultan como superados.
- `npm.cmd run test:web`: **23/23**; `node --check tools/quick-registration-poc/web/app.js` y `git diff --check`: superados.
- No se pudieron repetir aquí las pruebas de reglas Firestore: la CLI quedó detenida antes de abrir el puerto aislado 8180, no hubo conexión disponible y se interrumpió. Las últimas ejecuciones reportadas anteriormente siguen siendo 41/41 por cada fixture del protocolo B y 7/7 de regresión Fase 1; no se presentan como una ejecución de esta revisión.
- El dispositivo Vivo no estuvo disponible en esta verificación; hace falta comprobar visualmente el escaneo multipágina, la galería y los cambios de formularios con una instalación actualizada. No se generó un APK nuevo en esta revisión.

No se modificaron reglas productivas, no se desplegó, no se borraron datos y no se hizo commit ni push.

## Auditoría de estabilidad, Inicio y movimientos — 2026-12-10

- La suite Android completa terminó con **112 pruebas, 112 pasadas, 0 fallidas y 0 omitidas**. Las 8 excepciones `SQLiteCantOpenDatabaseException` reproducidas inicialmente se debían a que la ruta temporal profunda del entorno Windows superaba el límite de ruta usado por SQLite nativo. La suite pasó al ejecutarse con `java.io.tmpdir` corto (`JAVA_TOOL_OPTIONS=-Djava.io.tmpdir=C:\Users\natal\Documents\Codex\.gestor-sqlite-tmp`); se conservaron las pruebas de Room, archivos y migración. No se habilitó ninguna migración destructiva.
- La migración de perfil se corrigió para probar el recorrido completo desde el esquema 4 hasta la versión actual 7, incluyendo 4→5, 5→6 y 6→7. La prueba de documentos ahora verifica por separado el nombre de archivo y la descripción introducida.
- Inicio quedó simplificado: alertas/contador, calendario de próximas fechas, indicadores operativos, balance y acciones rápidas; se retiraron bloques duplicados que saturaban la pantalla.
- Las tarjetas de servicios ya no muestran personal asignado. La ficha de proyecto conserva accesos a trabajadores, finanzas, materiales y documentación; las secciones aparecen en la propia ficha. No son cuatro destinos separados.
- Movimientos: el listado añade filtros combinables por texto, tipo, categoría y fechas; las categorías de gasto existentes se reutilizan y se puede introducir una nueva. Hay edición, recibos, apertura del justificante y eliminación confirmada con borrado coordinado de su metadata Room. XLSX y ZIP respetan los movimientos filtrados; el ZIP incluye solo documentos de tipo justificante asociados a esos movimientos y con archivo local existente.
- `MovementFiltersTest` y `MovementExportTest`: **6/6**. Suite web: **23/23**. `node --check tools/quick-registration-poc/web/app.js` y `git diff --check`: correctos.
- Firestore, exclusivamente en el proyecto demo y emulador aislado `127.0.0.1:8180`: Protocolo B **40/41** (pasan 02–38; falla únicamente `01 Auth Emulator` porque no había emulador Auth escuchando en 9099). Regresión Fase 1: **7/7**. Al iniciar el JAR con locale inglés no reaparecieron la excepción `MissingResourceException` de `es_ES` ni los bloqueos/transacciones que ensuciaban la ejecución previa. El proceso de 8180 se cerró al terminar.
- `:app:testDebugUnitTest :app:assembleDebug`: **BUILD SUCCESSFUL**. APK listo en `app/build/outputs/apk/debug/app-debug.apk`. Su instalación y la comprobación visual en el Vivo siguen pendientes; no había dispositivo ADB conectado durante esta pasada.
- No se tocaron reglas productivas ni Firebase remoto; no hubo despliegue, borrado de datos, commit ni push.

## Cierre local de Registro rápido y correcciones del móvil — 2026-12-10

Esta es la ejecución más reciente y sustituye los recuentos anteriores de esta bitácora.

### A. Registro rápido desde ordenador

- Se iniciaron Auth Emulator en 9099 y Firestore Emulator en 8180 bajo el proyecto de demostración `demo-registro-rapido`. Un intento anterior del agente auxiliar no pudo abrir el Hub por las restricciones de loopback del proceso; la ejecución final desde la sesión principal sí inició ambos emuladores y completó las pruebas. No se usaron los puertos del centro conectado al Vivo ni Firebase remoto.
- Protocolo B completo: **41/41**, incluida la prueba de Auth pendiente. Regresión Fase 1: **7/7**. Las reglas no se debilitaron; ambas suites ejecutaron las reglas experimentales y los controles de autorización en el proyecto demo.
- **Verificado localmente:** batería automatizada y POC con emuladores locales. **Preparado para despliegue:** las reglas experimentales requieren revisión y despliegue explícito posterior. **Desplegado:** nada; no se modificó ni desplegó Firebase productivo, hosting o autenticación productivos.
- Estado: los seis flujos ya comprobados por el equipo, junto con seguridad e idempotencia de las pruebas locales, dejan Fase 2 técnicamente cerrada en local. No queda un fallo de software conocido en la batería local. El flujo actualizado de interfaz debe instalarse en Android para revisión visual agrupada; el centro web solo necesita recargarse.

### B. Inicio, fichas y movimientos económicos

- Campana: conserva su contador y abre directamente la lista completa de alertas. El KPI dice **«Empleados hoy»** porque cuenta empleados con parte de hoy, no toda la plantilla.
- Ficha de proyecto (ruta real `HomeListsContent → DetailScreen → AdvancedDetailHeader`): resumen, estado, ubicación/fechas, presupuesto y cuatro accesos. Trabajadores, materiales, documentos y movimientos llegan a secciones filtradas por el ID del proyecto actual. Trabajadores abre primero las asignaciones; desde esa pantalla se puede ir al calendario de gestión.
- Las coordenadas no aparecen como texto en la ficha y permanecen asociadas a la dirección para abrir el mapa. Las imágenes de proyecto conservan proporción; sin foto se presenta un marcador discreto. Las tarjetas de servicio continúan sin mostrar personal asignado.
- Los movimientos tienen modo de lista accesible desde la ficha del proyecto, gasto predeterminado (ingreso sigue disponible desde su acción explícita), filtros visibles combinables por texto/tipo/categoría/fechas/servicio-proyecto, indicador y restablecimiento. Las filas distinguen ingreso `+` y gasto `−`, incluyen importe EUR, concepto, fecha y categoría; abrir detalle permite editar o eliminar con confirmación. Guardar sin cambios no hace escritura; guardar con éxito limpia el formulario, confirma y devuelve a la lista; un error mantiene los datos. XLSX y ZIP exportan el resultado filtrado y el ZIP incluye solo justificantes adjuntos a esos movimientos que tengan archivo local.
- Los formularios de alta de empleados, servicios/proyectos, subcontratistas, proveedores, materiales, zonas, avisos y tareas limpian el borrador al volver o guardar correctamente; los valores explícitos de contexto (por ejemplo, proveedor de origen o proyecto de la ficha) se conservan cuando sigue siendo la pantalla actual. Las pantallas de edición no se limpian como si fueran altas.
- Pruebas añadidas/extendidas para filtros, formato de importes, exportaciones/justificantes y coordenadas del detalle. Suite Android completa: **115 pruebas, 115 pasadas, 0 fallidas, 0 omitidas**. `:app:assembleDebug` se ejecutó en la misma invocación con éxito.
- APK actual: `app/build/outputs/apk/debug/app-debug.apk` (**28.584.955 bytes**, generado el 2026-12-10). ADB está disponible pero no detecta ningún dispositivo. Queda revisión visual agrupada en el Vivo para campana, imagen vacía/con foto, cuatro accesos filtrados y alta/edición/listado de movimientos; la compilación automatizada no reemplaza esa comprobación. No hay prueba instrumentada de interfaz en dispositivo para estados sin datos o sin conexión.

No se ejecutó despliegue, no se alteraron datos existentes, no se hizo commit ni push y se mantuvo la rama `feature/auditoria-funcional`.
