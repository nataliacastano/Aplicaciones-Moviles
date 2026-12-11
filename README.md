# Gestor Empresa

Aplicación Android para organizar la gestión diaria de una empresa: personal, servicios y proyectos, proveedores, materiales, planificación, documentación y movimientos económicos.

## Funcionalidades

- **Inicio y avisos:** resumen de actividad, vencimientos y tareas pendientes, accesos rápidos y balance de gestión.
- **Empleados y subcontratados:** altas, edición y fichas con datos laborales, asignaciones y zonas de trabajo.
- **Servicios y proyectos:** registro y seguimiento de trabajos, ubicación, fechas, personal asignado y detalles relacionados.
- **Planificación:** calendario laboral, turnos puntuales o recurrentes, horarios y registro de horas trabajadas.
- **Economía:** ingresos, gastos, presupuestos y resultados de gestión. El presupuesto se mantiene separado de los cobros.
- **Proveedores y materiales:** catálogo de recursos y seguimiento de materiales utilizados.
- **Documentos y fotografías:** adjuntos en las fichas, con tipo, descripción y caducidad cuando corresponda.
- **Mensajería:** contactos y textos frecuentes para facilitar la comunicación.
- **Cuenta y perfil:** acceso con Firebase Authentication y perfil de empresa.
- **Registro rápido desde ordenador:** invitaciones temporales compartidas desde Android para dar de alta registros en la web, sujetos a aprobación e importación en el móvil.
- **Exportación:** listados de movimientos a Excel y justificantes en ZIP desde el módulo de Movimientos.

## Registro rápido desde ordenador

La aplicación permite que el administrador introduzca datos desde un ordenador mediante la web oficial: **[Gestipro · Registro rápido](https://gestor-empresa-74d8b.web.app)**. La web está publicada en Firebase Hosting y utiliza Firebase Authentication anónima y Firestore con permisos limitados. El proyecto de producción es `gestor-empresa-74d8b` y se mantiene en el plan gratuito **Spark**.

### Vincular un ordenador

1. En Android, abre **Registro rápido** y genera una invitación con una cuenta administradora cuyo correo esté verificado.
2. Usa **Compartir invitación**, **Copiar invitación** o **Enviar invitación a mi correo**. El correo se abre como borrador en la aplicación elegida: el envío no es automático.
3. Abre el enlace recibido en el ordenador. La web reconoce la invitación y ofrece **Solicitar acceso** sin tener que escribir el código.
4. Aprueba la solicitud desde el Vivo. Las solicitudes se actualizan en pantalla sin necesidad de salir y volver a entrar.
5. Desde la web, crea registros. En Android, revisa los elementos de la bandeja y pulsa **Revisar y guardar** para incorporarlos a Room.

Si se abre la web sin enlace, sigue disponible **Tengo un código / Introducir código** como alternativa manual. El código de seguridad conserva **26 caracteres (128 bits de entropía)**; no se ha sustituido por un PIN de seis cifras porque no existe una limitación efectiva de intentos en las reglas actuales. La web lee el token del fragmento del enlace y lo retira de la URL visible y del historial al procesarlo. **No compartas códigos ni enlaces activos en incidencias públicas o capturas.**

### Límites y permisos

- La invitación caduca a los **5 minutos**. La sesión autorizada dura **2 horas por defecto**, con opciones de 30, 60 o 120 minutos.
- Se admite **una sesión activa por empresa** y un máximo de **200 altas por sesión**. El administrador puede revocar el acceso desde Android.
- La web permite introducir **empleados, subcontratados, proveedores, materiales, servicios y proyectos**. No puede consultar ni modificar registros existentes, movimientos económicos, adjuntos ni datos privados de la empresa.
- Las altas web quedan **pendientes de revisión**: no se incorporan automáticamente a Room.
- La prueba real ya confirmó que un servicio ficticio enviado desde el ordenador llegó automáticamente a la bandeja del Vivo. **Sigue pendiente confirmar su importación en Room y completar la prueba integral de las seis categorías, revocación y nuevas invitaciones.**

### Desarrollo y publicación de la web

El código está en `tools/quick-registration-poc/web/`, la comprobación previa en `tools/quick-registration-poc/verify-hosting-config.mjs` y la configuración de Hosting en `firebase.json`. Las reglas de acceso están en `firestore.rules`. Para validar la configuración web sin publicar:

```powershell
node tools/quick-registration-poc/verify-hosting-config.mjs
```

**No ejecutes un despliegue general de Firebase.** Cualquier publicación requiere autorización del equipo. Si se autoriza actualizar únicamente la web, el comando acotado es:

```powershell
firebase deploy --only hosting --project gestor-empresa-74d8b
```

Ese comando no publica reglas de Firestore, Storage ni Functions. La versión pública incluye cabeceras de caché revalidable para HTML y scripts de invitación. La configuración Firebase del navegador es pública; no deben incluirse claves privadas ni credenciales administrativas.

Más información: [`docs/FASE3_REGISTRO_RAPIDO.md`](docs/FASE3_REGISTRO_RAPIDO.md).

## Tecnologías

- Kotlin y Jetpack Compose para Android.
- MVVM, ViewModel y Hilt.
- Room para persistencia local y migraciones de base de datos.
- Firebase Authentication y Cloud Firestore para cuentas, sincronización y permisos de Registro rápido.
- Firebase Hosting y JavaScript para la web de Registro rápido.
- Navigation 3 en autenticación y navegación propia para los módulos autenticados.
- OpenStreetMap/osmdroid para vistas de mapa.
- Gradle y catálogo central de versiones en `gradle/libs.versions.toml`.

## Requisitos para desarrollo

- Android Studio con JDK 17.
- Android SDK 36.
- Un emulador Android o dispositivo físico para ejecutar y revisar la aplicación.
- Para usar los servicios Firebase, acceso al proyecto Firebase del equipo y su configuración local.

### Abrir y compilar

1. Clona el repositorio y abre la carpeta del proyecto en Android Studio.
2. Espera a que termine la sincronización de Gradle.
3. Selecciona un emulador o dispositivo Android y ejecuta la configuración `app`.

En Windows también se puede compilar desde PowerShell, en la carpeta raíz del proyecto:

```powershell
.\gradlew.bat assembleDebug
```

Para conectar Firebase, coloca el archivo de configuración correspondiente en `app/google-services.json`. Ese archivo no se incluye aquí; no subas credenciales privadas ni configuraciones locales al repositorio sin revisar la política del equipo.

## Datos y sincronización

Room guarda los datos operativos en el dispositivo y permite consultar y editar sin esperar a la red. Con Firebase configurado, la aplicación puede sincronizar registros de gestión entre instalaciones que usan la misma cuenta Firebase. Las reglas de servidor están en `firestore.rules`; para que Firestore acepte los datos, deben publicarse en el proyecto correspondiente.

Si dos dispositivos editan el mismo registro a la vez, la sincronización conserva una copia del cambio en conflicto antes de aplicar la revisión compartida. Los detalles y los pasos de validación están en [`docs/SINCRONIZACION_MULTIDISPOSITIVO.md`](docs/SINCRONIZACION_MULTIDISPOSITIVO.md).

## Decisión sobre el coste de los adjuntos

Fotos, portadas y documentos se guardan en el almacenamiento privado del teléfono que los añadió. **No se sincronizan entre móviles ni constituyen una copia de seguridad compartida.**

Para sincronizarlos haría falta activar Firebase Cloud Storage. Firebase requiere que el proyecto use el plan Blaze, que habilita facturación aunque incluya cuotas de uso sin coste. **El equipo ha decidido no activar Blaze ni asumir ese posible coste.** Por tanto, Storage no se debe activar ni desplegar mientras se mantenga esta decisión. El resto de datos de gestión puede sincronizarse mediante Firestore sin activar Storage, siempre que Firebase y sus reglas de Firestore estén configurados.

La decisión solo debe revisarse si el equipo acepta expresamente el plan y sus condiciones de facturación. Consulta los [requisitos y cuotas de Firebase Storage](https://firebase.google.com/docs/storage/faqs-storage-changes-announced-sept-2024) antes de hacerlo.

## Firebase

- Authentication gestiona el acceso a la cuenta.
- Firestore sincroniza los registros de gestión cuando las reglas `firestore.rules` están desplegadas.
- `storage.rules` y el código de subida/descarga están preparados para una posible activación futura, pero **no se despliegan mientras el equipo rechace asumir el coste de Blaze**.
- Si Storage no está habilitado, los adjuntos permanecen en local y el estado de sincronización de esos archivos puede quedar pendiente.

## Documentación del proyecto

- [`docs/SINCRONIZACION_MULTIDISPOSITIVO.md`](docs/SINCRONIZACION_MULTIDISPOSITIVO.md): alcance, conflictos y límites de sincronización.
- [`docs/FINALIZACION_AUDITORIA.md`](docs/FINALIZACION_AUDITORIA.md): auditoría funcional, cambios por fase y verificaciones pendientes.
- [`docs/INTEGRACION_FUNCIONES_AVANZADAS.md`](docs/INTEGRACION_FUNCIONES_AVANZADAS.md): integración de funciones avanzadas.

## Estado de verificación

- **Hosting de producción:** web actualizada y accesible en `https://gestor-empresa-74d8b.web.app`; la versión pública reconoce enlaces de invitación y limpia el fragmento de la URL.
- **Pruebas web:** 37/37 superadas; comprobación previa de Hosting correcta.
- **Reglas Firestore en entorno aislado:** 44/44 pruebas del protocolo de Registro rápido y 8/8 de regresión; también se ejecutaron 27/27 pruebas del protocolo anterior.
- **Android:** `assembleDebug` y la verificación de aislamiento de variantes Firebase superadas en la última comprobación comunicada. En la última ejecución completa de pruebas unitarias, **128/136 pasaron y 8 fallaron con `SQLiteCantOpenDatabaseException (SQLITE_CANTOPEN)` en Robolectric**; quedan por investigar, no se consideran superadas.
- **Prueba real parcial:** un servicio ficticio creado en la web llegó a la bandeja del Vivo como *Pendiente*, sin recargar la pantalla. Falta confirmar **Revisar y guardar**, su persistencia en Room, la ausencia de duplicados y el recorrido completo con invitación nueva.

Consulta [`docs/FINALIZACION_AUDITORIA.md`](docs/FINALIZACION_AUDITORIA.md) y [`docs/FASE3_REGISTRO_RAPIDO.md`](docs/FASE3_REGISTRO_RAPIDO.md) para el detalle técnico. Los informes pueden reflejar fases anteriores; este apartado resume el estado de las últimas comprobaciones comunicadas.
