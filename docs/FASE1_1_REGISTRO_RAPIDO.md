# Fase 1.1: estabilización del registro rápido

## Alcance y restricciones

Trabajo de estabilización de la pantalla Android y preparación de un centro web local para sustituir la reclamación mediante scripts. Solo se usa `demo-registro-rapido` y `firestore-phase1-dev.rules`; el centro sirve estáticos en `127.0.0.1`, no se despliega y no configura Hosting. No se usa el proyecto real, no se activa facturación, Blaze, Storage ni Functions, y no se modifica `main`. No se ha hecho commit ni push. El centro es una PoC local; su publicación y la importación automática a Room/listados aún no están implementadas.

## Evidencia recibida antes de los cambios

El equipo comunicó que en Vivo Y31 5G (V2521), con Auth/Firestore Emulator, USB/ADB reverse y build Debug, se completaron los flujos de invitación, reclamación mediante script, confirmación, sesión, fin y rechazo. Emulator Suite y la instalación se reportaron correctos (1 min 42 s). El error reproducido dos veces fue que la vista no detectaba `CLAIMED` hasta salir y volver a entrar. No se declaran realizadas por ese reporte las pruebas de caducidad completa, cancelación previa, recuperación tras cierre, red, rotación o concurrencia.

## Investigación y solución del fallo de actualización

El observador Android anterior dependía exclusivamente de un snapshot del documento `quickInvitationLocks/active` para comenzar a escuchar la invitación. `createInvitation()` confirmaba el batch, devolvía el ID y la vista de modelo descartaba ese retorno. Por tanto, tras una creación la escucha del documento recién creado dependía de que el listener del lock entregase y procesase su callback a tiempo. Al reabrir la pantalla, la lectura inicial del lock volvía a enlazar la escucha, coherente con el síntoma descrito.

Se añadió una señal reactiva de IDs creados, emitida solo después del commit exitoso, como objetivo directo de observación. El lock permanece como fuente de recuperación en nueva apertura/cambio de estado. Un único recolector serializa el cambio de objetivo, sustituye los listeners de invitación y sesión y descarta callbacks tardíos del objetivo anterior. Los listeners y recolectores se cancelan al cerrar el flujo. No se añade polling ni lecturas periódicas.

La implementación corrige el hueco observable en código; aún requiere repetir la reclamación en el teléfono para confirmar el resultado runtime. No hay trazas de red previas que permitan atribuir con certeza absoluta el fallo a una única callback perdida; la explicación anterior es el defecto de arquitectura de observación que encaja con la reproducción.

## Cambios de interfaz

- Sustituido el texto introductorio por el texto aprobado: “Vincula un ordenador durante un tiempo limitado y registra datos básicos de tu empresa. Solo tendrás que confirmar la vinculación desde Android.”
- El reloj de sesión presenta `HH:MM:SS`; la invitación conserva `MM:SS`; ambos limitan el contador a cero.
- Finalizar sesión, rechazar y cancelar usan el color de error del tema actual.
- Se incorporaron Snackbars de éxito para creación, confirmación, rechazo, cancelación, finalización y copia de código/enlace. Se emiten después de que la operación suspendida termine sin error. Caducidad se comunica una sola vez por transición visible.
- La explicación técnica del nombre del navegador se quitó de la interfaz. Se conserva la advertencia para confirmar solo una vinculación iniciada por la persona.
- El sufijo del código se etiqueta como referencia informativa, sin presentarlo como prueba de identidad. Cambiarlo por un identificador específico de navegador requeriría una propuesta de protocolo aparte; no se cambió Protocolo B.
- Las limitaciones ahora se agrupan bajo “Qué puedes hacer”, “Qué no puedes hacer”, “Duración y límites” y “Conexión y disponibilidad”; se mantiene el panel cerrado inicialmente y se deja margen inferior desplazable para la navegación.
- Se aclara que solo se consultan nombres mínimos de proveedor para seleccionar proveedor al crear material.

## Reglas y pruebas agregadas

La suite original de Protocolo B no pierde ni cambia aserciones. `poc-protocol-b.test.mjs` y `poc-phase1-regression.test.mjs` permiten seleccionar el archivo de reglas mediante `QUICK_REGISTRATION_RULES`; por defecto cargan `../../firestore.rules`, el candidato local que debe verificarse antes de cualquier despliegue. La copia B aislada sigue disponible para experimentos. La regresión comprueba que un propietario conserva sus permisos previos y que el navegador anónimo no puede consultar/listar/crear registros empresariales.

Las pruebas B ya existentes comprueban referencias mínimas de proveedor, denegación de acceso antes de autorizar, expiración/revocación y límites. No se cambió la regla productiva. La regla combinada contiene dos `match` para `companyData/{uid}/records/{id}`; Firestore combina permisos con OR. Ambos permiten al propietario ver registros y ninguno concede acceso anónimo; la nueva regresión explícita comprueba que el navegador sigue denegado. No se ha detectado una ampliación a navegador por ese solapamiento.

Comandos de Emulator Suite (PowerShell, dentro de `tools/quick-registration-poc`):

```powershell
firebase.cmd emulators:start --only auth,firestore --project demo-registro-rapido --config firebase-phase1-dev.json
```

En otra terminal, desde la misma carpeta, con Emulator Suite activa:

```powershell
$env:QUICK_REGISTRATION_RULES = './firestore-phase1-dev.rules'
npm.cmd run test:phase1-b
npm.cmd run test:phase1-regression
Remove-Item Env:\QUICK_REGISTRATION_RULES
```

El primer comando debe reportar los 38 casos originales; el segundo ejecuta 2 regresiones añadidas. Estos comandos están preparados, pero no se declaran pasados hasta que el emulador y las pruebas terminen con salida real.

## Pruebas Android y resultados reales de esta sesión

Añadido `QuickRegistrationCountdownTest` con cinco aserciones de formato/recorte de cuenta regresiva. Está escrito pero todavía no ejecutado.

Se intentó `:app:compileDebugKotlin` usando Android Studio JBR 25.0.3. Primer intento: acceso denegado al lock de wrapper `C:\Users\natal\.gradle\wrapper\dists\gradle-9.6.0-bin\...zip.lck`. Con permiso de escritura acotado a la carpeta de esa distribución, el wrapper avanzó, pero Gradle terminó antes de compilar con:

```text
Gradle could not start your build.
Could not initialize native services.
Failed to load native library 'native-platform.dll' for Windows 11 amd64.
```

Tras conceder permisos temporales y acotados para esos bloqueos, se pudo arrancar un daemon, pero Gradle siguió fallando al conectar cliente y daemon (`Could not connect to the Gradle daemon`). El log identifica el daemon con Java 17 (`C:\Program Files\Java\jdk-17`) pese a configurar el JBR 25; `gradle/gradle-daemon-jvm.properties` fija `toolchainVersion=17`. No se cambió ese archivo ni se tocaron configuraciones globales.

También se intentó `firebase.cmd emulators:exec` con `demo-registro-rapido` y las reglas combinadas. La CLI indicó que no podía recuperar MOTD/configuración remota y quedó sin progreso/salida durante más de un minuto; se interrumpió. Ni los 38 casos ni las dos regresiones se ejecutaron en esta sesión. La compilación queda **bloqueada**, no superada. El test unitario nuevo tampoco se ejecutó; no se generó ni instaló APK. El reporte de que Emulator Suite arrancó en la ejecución manual previa del equipo no valida los cambios de esta fase.

## Fallos anteriores de unidad fuera del alcance

Se conserva el resultado previo comunicado en Fase 1: 77 pruebas, 71 pasaron y 6 fallaron. Cinco fallaron por acceso denegado al lock de descarga de Robolectric en `C:\Users\natal\.robolectric-download-lock`; el sexto fue `HomeWorkspaceTest.summaryUsesCurrentMonthAndDistinctWorkersToday`, esperado 100.0 y recibido 50.0. La lectura del test muestra 2 horas + 3 horas a 10 €/h = 50 € de gasto, 123,45 € de ingreso menos 23,45 € de gasto produce 100 € de balance, y el test además espera un aviso. La fuente de cálculo observada usa el resumen mensual (`monthlyValues`) que no fue modificada por Fase 1.1. No se cambió ese cálculo ni la expectativa. No se pudo repetir ahora por el bloqueo `native-platform.dll`; no se puede certificar aquí si el test está igual que antes.

Desde Android Studio, para aislar el caso y luego la batería completa:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat :app:testDebugUnitTest --tests '*HomeWorkspaceTest.summaryUsesCurrentMonthAndDistinctWorkersToday' --no-daemon
.\gradlew.bat :app:testDebugUnitTest --no-daemon
```

Si Robolectric vuelve a mostrar acceso denegado a `C:\Users\natal\.robolectric-download-lock`, ejecutar desde la instalación local de Android Studio con permisos normales del usuario; no desactivar la política de Windows ni modificar ACL globales. Para aislar la prueba del contador, guardar el resultado completo y contrastarlo con el commit/versión anterior; no editar expectativa ni cálculo para forzar verde.

## Uso del centro web local y Vivo Y31 5G

En la terminal donde se inician los emuladores, mantener el proyecto `demo-registro-rapido`. Desde PowerShell:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb devices
& $adb reverse tcp:9099 tcp:9099
& $adb reverse tcp:8080 tcp:8080
```

Abre el centro web local con doble clic en:

```text
tools\quick-registration-poc\open-center.cmd
```

El acceso inicia Authentication y Firestore Emulator con `demo-registro-rapido` y abre `http://127.0.0.1:4173`. En Android genera una invitación, copia el enlace y ábrelo en el ordenador. Pulsa **Solicitar acceso** en el navegador; Android debe cambiar a “Solicitud recibida” sin salir. Confirma la vinculación y registra datos básicos desde los formularios web. Para detener todos los procesos locales, haz doble clic en `stop-center.cmd`.

Conecta el Vivo por USB y haz doble clic en `open-center.cmd`; el acceso configura automáticamente ADB reverse para 9099/8080. En Android Studio selecciona el Vivo y pulsa **Run app**. El proyecto configura Debug para usar exclusivamente `demo-registro-rapido` en `127.0.0.1`; para un emulador Android estándar, cambia la propiedad Gradle a `10.0.2.2`.

Si se necesita reinstalar desde PowerShell, desde la raíz del repo:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:ORG_GRADLE_PROJECT_firebaseAuthEmulatorHost = '127.0.0.1'
.\gradlew.bat :app:installDebug --no-daemon
```

Registrar una cuenta ficticia desde la variante instalada y verificarla únicamente en Auth Emulator (no usar cuentas reales). La solicitud de enlace ahora se realiza con el botón **Solicitar acceso** del navegador; ya no hay que ejecutar un script para reclamarla. La integración de revisión y guardado de esos registros en Room se implementa en la fase 2; consulta [FASE2_REGISTRO_RAPIDO.md](FASE2_REGISTRO_RAPIDO.md) para su estado y verificación.

## Archivos

Modificados: `FirebaseQuickRegistrationRepository.kt`, `QuickRegistrationViewModel.kt`, `QuickRegistrationScreen.kt`, `app/build.gradle.kts`, `gradle.properties`, `poc-protocol-b.test.mjs`, `package.json`, `.gitignore`, `FASE1_REGISTRO_RAPIDO.md`.

Nuevos: `poc-phase1-regression.test.mjs`, `QuickRegistrationCountdownTest.kt`, `FASE1_1_REGISTRO_RAPIDO.md`, `start-center.mjs`, `stop-center.mjs`, accesos `.cmd` y archivos del centro en `tools/quick-registration-poc/web/`.

Los `.idea` preexistentes y otros cambios del usuario se dejaron intactos. No se hizo commit, push ni despliegue.

## Pendiente antes de cerrar Fase 1.1

- Desbloquear carga de `native-platform.dll`, compilar y ejecutar el test de cuenta regresiva.
- Repetir en el Vivo la reclamación mientras la pantalla está abierta; solo entonces confirmar el arreglo runtime.
- Ejecutar la suite B original (38) contra reglas combinadas y 2 regresiones.
- Ejecutar unidad completa y reexaminar los cinco bloqueos Robolectric y la diferencia del resumen Home.
- Comprobar cancelación antes de reclamar, las dos rutas de caducidad, cierre desde el navegador, tope 200, corte/recuperación de red, cierre de proceso, rotación, repetición de taps y dos móviles.
- Confirmar aislamiento de la app de pruebas: Debug con host tiene applicationId `.pruebas` y un `FirebaseApp` distinto con `demo-registro-rapido`; el almacenamiento local de Android se separa por applicationId. No se borraron ni migraron datos.

## Criterios de aceptación

1. Reclamación local lleva la pantalla abierta a solicitud recibida sin navegación adicional.
2. Solo el administrador verificado confirma; reglas y servidor mantienen caducidad/límite.
3. Relojes con formato solicitado y sin negativos; acciones destructivas en color error.
4. Snackbars solo tras operaciones confirmadas y sin repetición por recomposición.
5. 38/38 pruebas B pasan contra reglas combinadas, más regresiones de tenant/owner; no hay acceso anónimo a records.
6. Build, instalación y pruebas manuales de recuperación terminan correctamente en emuladores.
7. Producción y rama principal permanecen intactas y coste sigue en 0 €.

