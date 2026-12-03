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

- `HomeListsContent` construye la base Room con `HomeDatabase.forCompany(...)`. La autenticación y el perfil usan Firebase Auth/Firestore, pero los datos operativos del negocio siguen en almacenamiento local por empresa. Por tanto, entrar en la misma cuenta desde otro móvil no sincroniza automáticamente empleados, servicios ni movimientos económicos. Es una limitación real de arquitectura; requiere diseñar sincronización remota y resolución de conflictos antes de prometer datos compartidos.
- El cálculo de `dueOverview()` recorría todos los adjuntos con caducidad; podía incluir fotos y duplicar documentos que ya aparecían como obligaciones. Se ha añadido el filtro/deduplicación y una prueba unitaria de regresión.

### Detectados durante la auditoría, pendientes de reproducir manualmente

- La navegación es un estado propio basado en `destination`, `previousDestinations` y `BackHandler`, no un `NavController`. El código conserva el caso editar empleado → detalle y el historial básico; faltan recorridos manuales de todos los flujos anidados y del botón físico.
- No se ha podido validar la configuración real de Firebase contra el proyecto desplegado ni el acceso de dos dispositivos. El código local confirma Firebase Auth/Firestore para identidad/perfil, pero no la sincronización de Room.
- Falta comprobar manualmente escritura continua, inserción/borrado intermedio y pegado en Android real/emulador para fecha y Seguridad Social.

## Verificación

- La ejecución previa de `:app:testDebugUnitTest` compiló el código y ejecutó 64 pruebas. Pasaron las pruebas nuevas de `DateTimeFieldsTest` (7/7); cinco pruebas Robolectric fallaron al intentar crear `C:\Users\natal\.robolectric-download-lock`, y dos fallaron por expectativas obsoletas que se corrigieron en esta rama.
- La reejecución posterior no produjo salida ni nuevos informes de Gradle dentro del límite de la sesión. Los cambios añadidos después de esa ejecución (deduplicación y expectativas de prueba) quedan **pendientes de compilación y prueba**.
- `git diff --check` pasó en la última comprobación.
- No se ha modificado esquema ni se ha eliminado la base de datos. No se requieren migraciones para estos cambios.

## Archivos de esta pasada

- `app/src/main/java/com/example/gestorempresa/ui/advanced/forms/DateTimeFields.kt`
- `app/src/main/java/com/example/gestorempresa/ui/home/HomeEntryForm.kt`
- `app/src/main/java/com/example/gestorempresa/ui/advanced/dates/DueDates.kt`
- `app/src/test/java/com/example/gestorempresa/ui/advanced/forms/DateTimeFieldsTest.kt`
- `app/src/test/java/com/example/gestorempresa/ui/advanced/AdvancedFeaturesTest.kt`
- `app/src/test/java/com/example/gestorempresa/ui/home/ModuleCatalogTest.kt`
- `app/src/test/java/com/example/gestorempresa/ui/settings/SettingsViewModelTest.kt`

Los cambios preexistentes en `.idea/` y configuración de Gradle se conservaron y no forman parte de esta auditoría.

## Pendiente antes de cerrar Fase 1

- Volver a ejecutar la suite con el archivo de bloqueo Robolectric accesible y confirmar los cambios recientes.
- Completar la revisión de validaciones compartidas y probar teléfono internacional en formularios de empleado, subcontratado, proveedor y cliente.
- Recorrer navegación atrás/Inicio desde listados, detalle, edición, documentos, ubicación y formularios relacionados.
- Comprobar persistencia de la sesión y perfil; separar claramente la autenticación sincronizada de los datos operativos locales.
- Continuar después con Fases 2–7 del documento de requisitos; aún no se han implementado ni auditado completamente.
