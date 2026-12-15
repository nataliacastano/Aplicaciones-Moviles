# Gestipro · Revisión de la parte 9

## Correcciones

- HomeWorkspaceViewModel conservaba las lecturas de planificación en un flujo intermedio, pero omitía turnos y horarios al emitir el estado final. Ahora ambos llegan a Inicio y al calendario.
- LaborCalendarScreen muestra errores de guardado y eliminación, incluidos los errores dentro de los diálogos.
- HomeListsContent libera el estado guardable del formulario de empleado al salir, evitando recuperar un borrador anterior al volver a editar.
- EditCatalogItemScreen conserva los campos editables ante recreaciones de la actividad.
- Las pruebas instrumentadas usaban un paquete, nombres de acciones e identificadores antiguos y capturas que agotaban el tiempo de dibujo. Se adaptaron al paquete aislado y a los identificadores reales; las capturas quedan como comprobación visual independiente.

## Verificación

- :app:testDebugUnitTest :app:assembleDebug — 179 pruebas, 0 fallos, 0 omitidas. Incluye la regresión Room → estado de planificación.
- :app:assembleDebug :app:assembleDebugAndroidTest -PhomeUiTests=true — correcto.
- Pixel Tablet, paquete aislado com.example.gestorempresa.uitests — 14/14 pruebas instrumentadas correctas en la última ejecución. Incluye autenticación de interfaz, navegación, formularios, selección de mensajes y PDF de tres páginas. La primera ejecución tuvo cuatro fallos de pruebas; se corrigieron y se repitió la batería.
- git diff --check — sin errores de espacios. Hay avisos de conversión de finales de línea en Windows.

## Alcance y comprobaciones pendientes

- Room mantiene migraciones explícitas. No se encontraron llamadas a fallbackToDestructiveMigration en el código principal.
- La interfaz de autenticación se probó con datos simulados. Falta validar acceso, registro, recuperación y verificación con cuentas de prueba autorizadas en Firebase.
- Falta comprobar con dos dispositivos y registros ficticios la sincronización real, conflictos, desconexión y reconexión. Los archivos siguen siendo locales y se transfieren manualmente.
- Falta comprobar cámara física, selector de galería, teclado, fuente ampliada y TalkBack en el Vivo; revisar también rotación y mapas con conexión real. El emulador no demuestra disponibilidad de proveedores externos.
- No se modificaron Firebase de producción ni el Vivo. No hubo cambios de rama, commits ni push.
- Tras integrar los cambios remotos, se repitieron las pruebas: 179 unitarias y 16 instrumentadas correctas. Se corrigió una etiqueta duplicada del mapa. La carga de teselas externas depende de la conexión y sigue pendiente de verificación real. - Los archivos locales de IDE y temporales se conservaron fuera del commit.
