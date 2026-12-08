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

## Tecnologías

- Kotlin y Jetpack Compose para Android.
- MVVM, ViewModel y Hilt.
- Room para persistencia local y migraciones de base de datos.
- Firebase Authentication y Cloud Firestore para cuentas y sincronización de datos de gestión.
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

Consulta la auditoría de finalización para conocer qué partes están compiladas y cuáles necesitan revisión en emulador o Firebase. La última compilación de esta rama no pudo confirmarse porque Gradle no logró conectar con su proceso daemon local.
