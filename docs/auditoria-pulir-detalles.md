# Auditoría y seguimiento: pulir detalles

Rama de trabajo: `feature/pulir-detalles`  
Base: `main` (`157d1b79fa2ce2b33bc29fbe2d1d87f1b43ff10b`)  
Alcance de esta entrega: primera pasada de Fase 1, estabilidad y componentes compartidos. Este documento se actualizará al cerrar cada fase; no implica que la auditoría completa esté terminada.

## Cambios realizados en esta pasada

| Área | Estado | Resultado |
|---|---|---|
| Fechas compartidas | Implementada | `DateField` usa calendario, validación de fecha real, teclado numérico y conserva selección/cursor mientras inserta guiones. Los campos comunes de alta/edición, filtros, vencimientos y formularios de comunicación reutilizan el control. |
| Seguridad Social | Implementada | Mantiene los 12 dígitos como texto sin formato y muestra espacios solo mediante transformación visual; conserva la posición de selección al editar. |
| Mapeo de separadores | Implementada | Evita dibujar separadores finales en datos incompletos y corrige el mapeo de offsets en el límite del separador. |
| Contador de vencimientos | Corregido en código | El calendario y resumen excluyen fotos y no cuentan dos veces un documento que ya está representado como obligación con el mismo titular, nombre y fecha. |
| Expectativa de curso | Corregida en prueba | La fecha de prueba queda en el límite real de 15 días; antes estaba a 17 días y la prueba esperaba que contara como próxima. |
| Texto de recuperación | Corregida en prueba | La prueba refleja el mensaje actual, que evita afirmar más de lo que confirma el proveedor de autenticación. |

## Hallazgos de auditoría

### Confirmados mediante código

- Antes de esta rama, `HomeListsContent` construía la base Room con `HomeDatabase.forCompany(...)` y no replicaba los datos a la nube. Esta pasada añade sincronización por UID y conserva Room como copia local. La publicación de las reglas revisadas y la prueba de dos dispositivos siguen pendientes.
- El cálculo de `dueOverview()` recorría todos los adjuntos con caducidad; podía incluir fotos y duplicar documentos que ya aparecían como obligaciones. Se ha añadido el filtro/deduplicación y una prueba unitaria de regresión.

### Detectados durante la auditoría, pendientes de reproducir manualmente

- La navegación es un estado propio basado en `destination`, `previousDestinations` y `BackHandler`, no un `NavController`. El código conserva el caso editar empleado → detalle y el historial básico; faltan recorridos manuales de todos los flujos anidados y del botón físico.
- No se ha podido validar la configuración real de Firebase contra el proyecto desplegado ni el acceso de dos dispositivos. El código local confirma Firebase Auth/Firestore para identidad/perfil, pero no la sincronización de Room.
- Falta comprobar manualmente escritura continua, inserción/borrado intermedio y pegado en Android real/emulador para fecha y Seguridad Social.
- La resolución automática de una edición concurrente usa la última revisión remota y archiva la versión desplazada. Se añadió a Inicio una lista de conflictos pendientes y la opción de restaurar una copia como nueva revisión; depende de publicar las reglas actualizadas de Firestore.
- Los archivos (fotos/documentos) permanecen locales; los datos de sus entidades principales sí se sincronizan. Compartir archivos requiere almacenamiento de objetos adicional y reglas independientes.

## Verificación

- `:app:compileDebugKotlin` y `:app:compileDebugUnitTestKotlin` pasan con el sincronizador.
- La prueba de serialización `HomeCloudSyncTest` pasa; confirma que `fotoUrl` no se incluye en el payload de empleados.
- `:app:testDebugUnitTest` compiló y ejecutó 66 pruebas; cinco pruebas Robolectric no pudieron crear `C:\Users\natal\.robolectric-download-lock`. Al redirigir `user.home` a una carpeta escribible, Robolectric arrancó pero fallaron nueve pruebas por la ruta de base de datos de prueba (incluye la prueba nueva de IDs); ese resultado no es una validación fiable de esas pruebas Android.
- `git diff --check` pasó antes de la implementación de sincronización; se volverá a ejecutar para la entrega final.
- `git diff --check` pasó en la última comprobación.
- En esta continuación, `:app:compileDebugKotlin` terminó correctamente después de añadir la revisión y restauración de conflictos; la prueba con dos dispositivos y las reglas desplegadas siguen pendientes.
- No se ha modificado esquema ni se ha eliminado la base de datos. No se requieren migraciones para estos cambios.

## Archivos de esta pasada

- `app/src/main/java/com/example/gestorempresa/ui/advanced/forms/DateTimeFields.kt`
- `app/src/main/java/com/example/gestorempresa/ui/home/HomeEntryForm.kt`
- `app/src/main/java/com/example/gestorempresa/ui/advanced/dates/DueDates.kt`
- `app/src/test/java/com/example/gestorempresa/ui/advanced/forms/DateTimeFieldsTest.kt`
- `app/src/test/java/com/example/gestorempresa/ui/advanced/AdvancedFeaturesTest.kt`
- `app/src/test/java/com/example/gestorempresa/ui/home/ModuleCatalogTest.kt`
- `app/src/test/java/com/example/gestorempresa/ui/settings/SettingsViewModelTest.kt`
- `app/src/main/java/com/example/gestorempresa/data/local/HomeCloudSync.kt`
- `app/src/main/java/com/example/gestorempresa/data/local/HomeDatabase.kt`
- `app/src/main/java/com/example/gestorempresa/ui/home/HomeListsContent.kt`
- `app/src/main/java/com/example/gestorempresa/ui/navigation/MainScaffold.kt`
- `app/src/main/java/com/example/gestorempresa/data/local/entities/EmpleadoEntity.kt`
- `app/src/main/java/com/example/gestorempresa/data/local/entities/SubcontratadoEntity.kt`
- `firestore.rules`
- `app/src/test/java/com/example/gestorempresa/data/local/HomeCloudSyncTest.kt`
- `docs/SINCRONIZACION_MULTIDISPOSITIVO.md`

Los cambios preexistentes en `.idea/` y configuración de Gradle se conservaron y no forman parte de esta auditoría.

## Fase 2: avance de direcciones

- Implementado: alta de empleados y alta/edición de servicios y proyectos usan sugerencias reales mediante el proveedor Photon ya integrado. En servicios y proyectos, elegir una sugerencia guarda dirección y coordenadas; editar manualmente la dirección elimina las coordenadas anteriores para evitar una ubicación obsoleta.
- Implementado: la dirección personal del empleado también admite sugerencias, pero solo se guarda el texto; no se publican coordenadas personales en el mapa laboral.
- Pendiente: comprobar manualmente selección, error de red y apertura de ubicaciones en Android. El selector de mapa sigue disponible desde la ficha del servicio/proyecto.

## Pendiente antes de activar la sincronización en Firebase

- Publicar las reglas de `firestore.rules` en el proyecto Firebase. Hasta entonces, Firestore rechazará las nuevas colecciones y la interfaz indicará sincronización pendiente.
- Probar el flujo entre dos dispositivos con la misma cuenta; las pruebas locales solo han comprobado compilación y serialización, no tráfico real de Firestore.
- Ejecutar correctamente las pruebas Robolectric en un entorno con caché/almacenamiento de usuario accesible.

## Pendiente antes de cerrar Fase 1

- Volver a ejecutar la suite con el archivo de bloqueo Robolectric accesible y confirmar los cambios recientes.
- Completar la revisión de validaciones compartidas y probar teléfono internacional en formularios de empleado, subcontratado, proveedor y cliente.
- Recorrer navegación atrás/Inicio desde listados, detalle, edición, documentos, ubicación y formularios relacionados.
- Comprobar persistencia de la sesión y perfil; la autenticación/perfil usan Firebase y los datos operativos ya tienen sincronizador, pero falta comprobar la infraestructura remota activa.
- Continuar después con Fases 2–7 del documento de requisitos; aún no se han implementado ni auditado completamente.
