# Fase 1: vinculación desde Android

## Alcance

La Fase 0 queda cerrada según la ejecución manual informada: Emulator Suite, protocolo B, **38/38 pruebas superadas**. La PoC B es la arquitectura elegida; A queda descartado. Esto valida únicamente los escenarios de reglas probados, no la seguridad de toda la aplicación.

Esta fase implementa el lado Android de la vinculación. No incluye el centro web definitivo, formularios web, incorporación de altas a Room, Hosting, QR ni despliegue. Las reglas integradas se ofrecen en un archivo para emuladores y no modifican las reglas productivas.

## Funcionalidad Android

- Acceso «Registro rápido desde ordenador» en Inicio y un icono de ordenador en los formularios Android existentes de empleados, subcontratados, proveedores, materiales y servicios/proyectos. Todos llevan a la misma pantalla.
- Selector de 30 minutos, 1 hora o 2 horas; dos horas por defecto.
- Invitación de 128 bits creada con `SecureRandom`, codificada en Base32 de 26 caracteres, con invitación y bloqueo escritos atómicamente.
- Invitación de un solo uso, caducidad máxima de cinco minutos, código manual agrupado, copiar código, y enlace configurable con el código en el fragmento URL. La base del enlace queda vacía si no se configura; no se inventa una dirección de Hosting.
- La pantalla observa el bloqueo, la invitación y la sesión en Firestore. Una solicitud reclamada requiere confirmación manual; confirmar crea la sesión y actualiza la invitación en un batch.
- La sesión muestra tiempo restante, registros consumidos de 200 y barra de progreso. Finalizar revoca sesión e invitación en una operación atómica. La caducidad visual usa el reloj del dispositivo, pero autorización y límite siguen dependiendo de reglas y `request.time` del servidor.
- La UI muestra estados vacíos, invitación, solicitud, sesión, vencimiento, rechazo, revocación, cierre, límite, desconexión y error. Los errores Firebase se convierten en mensajes comprensibles.
- El apartado desplegable explica los permisos y limitaciones, cuotas Spark, desconexión y caducidad.

## Aislamiento de desarrollo

La funcionalidad se habilita únicamente con una compilación `debug` y `-PfirebaseAuthEmulatorHost=...`. La aplicación de prueba usa el proyecto de demostración `demo-registro-rapido` y la FirebaseApp de emulador ya separada del Firebase productivo. Sin el host de Auth Emulator configurado, la pantalla informa que la vinculación está desactivada. No hay autenticación anónima desde Android.

`tools/quick-registration-poc/firestore-phase1-dev.rules` es una composición **solo de desarrollo**: conserva las reglas actuales de `firestore.rules` y añade las reglas B experimentales. `firebase-phase1-dev.json` usa esa composición con Auth/Firestore Emulator Suite. No se copia ni despliega sobre producción. La PoC de las 38 pruebas sigue usando su archivo de reglas B aislado.

La sesión solo puede confirmarse si el usuario autenticado está verificado y el perfil está disponible; las reglas son la autoridad. El nombre del navegador no se acepta como identificación. Se presenta un sufijo corto del código para una comprobación visual cuando el navegador muestre el mismo código; el cliente web aún no se implementa.

## Archivos

Nuevos:

- `app/src/main/java/com/example/gestorempresa/domain/quickregistration/QuickRegistrationRepository.kt`
- `app/src/main/java/com/example/gestorempresa/data/quickregistration/FirebaseQuickRegistrationRepository.kt`
- `app/src/main/java/com/example/gestorempresa/di/QuickRegistrationModule.kt`
- `app/src/main/java/com/example/gestorempresa/ui/quickregistration/QuickRegistrationViewModel.kt`
- `app/src/main/java/com/example/gestorempresa/ui/quickregistration/QuickRegistrationScreen.kt`
- `app/src/main/java/com/example/gestorempresa/ui/quickregistration/ComputerOutlineIcon.kt`
- `app/src/test/java/com/example/gestorempresa/domain/quickregistration/QuickRegistrationCodeTest.kt`
- `tools/quick-registration-poc/firestore-phase1-dev.rules`
- `tools/quick-registration-poc/firebase-phase1-dev.json`
- `tools/quick-registration-poc/open-center.cmd` (centro local para pruebas en navegador)
- `docs/FASE1_REGISTRO_RAPIDO.md`

Modificados:

- `app/build.gradle.kts` y `gradle/libs.versions.toml`: configuración local de URL e integración Hilt Compose.
- `FirebaseEmailAuthService.kt`: ID de proyecto de demostración para la FirebaseApp de emulador, solo en la rama debug ya aislada.
- `HomeScreen.kt`, `HomeListsContent.kt`, `HomeEntryForm.kt`, `ModuleRecordForm.kt`: accesos y destino de navegación existente.
- `app/src/test/java/com/example/gestorempresa/data/media/PdfValidationTest.kt`: el test llamaba a una función privada; ahora usa el validador `internal` existente para que compile la suite.
- `tools/quick-registration-poc/package.json`: utilidad local para simular una reclamación anónima.
- `docs/FASE0_REGISTRO_RAPIDO.md`: resultados finales y veredicto actualizados.

## Cómo probar pantallas y vinculación

1. Haz doble clic en `tools/quick-registration-poc/open-center.cmd`. Inicia los emuladores locales y abre el centro web en el navegador. El botón `stop-center.cmd` cierra el entorno local.

2. Desde la raíz del proyecto, instala la variante debug en un emulador Android. En el emulador Android estándar, `10.0.2.2` apunta al ordenador anfitrión:

   ```powershell
   $env:ORG_GRADLE_PROJECT_firebaseAuthEmulatorHost = "10.0.2.2"
   .\gradlew.bat :app:installDebug
   ```

3. En la app de desarrollo, crea o inicia sesión con una cuenta de prueba del Auth Emulator, verifica el correo siguiendo el enlace que muestra el emulador e inicia sesión de nuevo. El perfil debe existir en el Firestore Emulator.
4. Abre Inicio → «Registro rápido desde ordenador», genera la invitación y copia el enlace al navegador del ordenador.
5. En la web pulsa «Solicitar acceso» y confirma desde Android. La pantalla del navegador ofrece formularios de prueba y muestra contador y tiempo de sesión. Las altas quedan en `quickInbox` del emulador; todavía no se incorporan a Room/listados Android.
6. Para ejecutar la unidad de generación de código y compilación:

   ```powershell
   $env:ORG_GRADLE_PROJECT_firebaseAuthEmulatorHost = "10.0.2.2"
   .\gradlew.bat :app:testDebugUnitTest :app:compileDebugKotlin
   ```

## Validación de esta entrega

- PoC B: 38/38 casos superados en la ejecución manual informada antes de iniciar la Fase 1. No se repitió como parte de esta fase.
- `:app:compileDebugKotlin`: **superado** con `ORG_GRADLE_PROJECT_firebaseAuthEmulatorHost=10.0.2.2`.
- `QuickRegistrationCodeTest`: **2/2 superadas**.
- Suite completa `:app:testDebugUnitTest`: 77 tests; **71 superados, 6 fallidos**. Cinco pruebas Robolectric (`ProfileRepositoryTest`, `TemplateStoreTest`, `PendingPdfDocumentsTest`, `WorkZonesTest`, `HomeDatabaseTest`) fallaron al intentar crear `C:\Users\natal\.robolectric-download-lock` por acceso denegado. `HomeWorkspaceTest.summaryUsesCurrentMonthAndDistinctWorkersToday` falló con `expected:<100.0> but was:<50.0>`. No se atribuye esa diferencia a esta fase.
- `:app:assembleDebug`: se intentó para dejar un APK nuevo, pero se interrumpió manualmente después de quedarse sin salida en las tareas `mergeDebugNativeLibs` y `mergeExtDexDebug`. No se entrega un APK nuevo; el APK que ya estaba en `app/build/outputs/apk/debug` es anterior a estos cambios.
- La carga de `firestore-phase1-dev.rules` en Emulator Suite no se confirmó: el intento local no produjo salida del CLI y se interrumpió manualmente. No se afirma que esas reglas hayan compilado.
- No se instaló ni recorrió la aplicación en un emulador Android en esta sesión.

## Pruebas manuales informadas por el equipo (Vivo Y31 5G)

En la ejecución comunicada el 8 de diciembre de 2026, el equipo informó que `firebase-phase1-dev.json` y Emulator Suite iniciaron correctamente; se compiló e instaló la variante Debug en el dispositivo V2521 (Vivo Y31 5G) en 1 min 42 s. Se recorrieron acceso desde Inicio/formulario, limitaciones, cuenta de prueba local, duración, invitación, código, reclamación mediante el script local anterior, solicitud, confirmación, sesión, contador inicial, finalización, generación posterior y rechazo.

El centro de navegador reemplaza el paso de reclamación manual con el script local.

El único fallo funcional comunicado fue que la pantalla no cambió de invitación disponible a solicitud recibida mientras permanecía abierta. Al salir y entrar, sí mostraba la reclamación. Esto se anotó como reproducido dos veces por el equipo. Cancelación antes de reclamar, caducidades completas, recuperación tras cerrar la app, rotación, pérdida/recuperación de red, concurrencia de dos Android y límite de registros quedaron sin comprobar manualmente.

Estos resultados son evidencia manual comunicada por el equipo, no una ejecución de esta sesión ni una auditoría completa de reglas.

## Limitaciones y riesgos pendientes

- No está implementado el centro web; sin él, la reclamación se prueba con el script local y no se crean registros de la bandeja desde formularios definitivos.
- No se procesa la bandeja en Room ni se resuelven duplicados entre altas reales. Esa es una fase posterior.
- La identidad Firebase usada debe estar verificada; el estado de verificación del token debe estar actualizado.
- La integración de reglas compuestas con Emulator Suite sigue pendiente. Debe validarse antes de distribuir un APK de desarrollo al equipo.
- No se han probado rotación, proceso destruido, restablecimiento del emulador, reloj incorrecto, pérdida de red en medio de un batch ni carreras de UI.
- La caducidad representada por la cuenta regresiva usa hora local para presentación. Firestore Rules con `request.time` controla el acceso real.
- Las reglas de Firestore no limitan abuso global por IP/UID ni floods de lecturas. El enlace sigue siendo una credencial portadora y puede filtrarse.
- Spark tiene cuotas; al agotarse, operaciones pueden dejar de estar disponibles hasta su restablecimiento. No se configurará Blaze ni facturación.
- El despliegue y la revisión conjunta de reglas productivas quedan fuera de esta fase.

## Trabajo manual requerido

- Ejecutar la compilación desde Android Studio/PowerShell y compartir el resultado si falla.
- Iniciar emuladores con `firebase-phase1-dev.json`; nunca desplegar este archivo.
- Verificar una cuenta de prueba local y recorrer invitación, reclamación de prueba, confirmación, rechazo, cancelación, expiración y revocación.
- Revisar el diseño en tema claro/oscuro y en la resolución del dispositivo.
- No hacer commit, push ni avanzar a Fase 2 todavía.
