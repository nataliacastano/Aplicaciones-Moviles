# Auditoría de finalización

Rama: `feature/auditoria-funcional`  
Base: `feature/verificacion-correo`, con cambios locales preexistentes conservados.  
Estado: en curso. Esta lista separa lo implementado de lo que todavía necesita compilación o validación en dispositivo.

## Inventario inicial

- Android nativo con Kotlin, Jetpack Compose, MVVM/Hilt, Room y Navigation 3 en autenticación. La navegación autenticada de Inicio y sus módulos usa estado propio en `MainScaffold` y `HomeListsContent`.
- Firebase Authentication y Firestore guardan identidad/perfil; Room guarda datos operativos y `HomeCloudSync` los replica por UID. Las fotos y documentos siguen siendo locales, según la auditoría previa de `docs/auditoria-pulir-detalles.md`.
- Ya existen componentes compartidos para fecha/hora, teléfono internacional, direcciones Photon, zonas, documentos PDF, fotografía y comunicaciones. La auditoría no debe reemplazarlos sin revisar las integraciones existentes.
- Hay bases Room independientes (`AppDatabase` y `HomeDatabase`) y migraciones explícitas. No se debe borrar ni recrear ninguna base para resolver incidencias.

## Fase 1 — estabilidad y componentes compartidos

| Área | Estado | Evidencia / trabajo |
|---|---|---|
| Navegación Inicio/Atrás | Pendiente de recorrido manual | `MainScaffold` y `HomeListsContent` mantienen dos historiales coordinados mediante estados separados y `BackHandler`. No se da por demostrado un fallo sin reproducir los recorridos. |
| Fechas compartidas | Implementada previamente; pruebas unitarias superadas | `DateField` ofrece calendario, formato ISO y validación. Se unificó el filtrado de dígitos con conservación de cursor en fecha y hora. |
| Número de Seguridad Social | Corrección implementada; comprobación manual pendiente | Se usa el mismo mapeo de selección y el error rojo solo aparece después de intentar guardar; antes el campo nuevo salía rojo aunque estuviera vacío. |
| Teléfonos | Implementado previamente; pruebas unitarias superadas | `InternationalPhones` normaliza con libphonenumber; se añadieron casos para las cuatro distribuciones de espacios solicitadas. |
| Autenticación | Cambio de verificación de correo presente en esta rama; compilación pendiente | Alta manda verificación, el acceso Firebase requiere correo verificado y hay reenvío. La activación del proveedor y despliegue de reglas dependen de Firebase Console/CLI. |

### Hallazgos adicionales

- **Confirmado por código:** el SSN se marcaba en error desde la primera composición cuando estaba vacío; se corrigió para mostrar el error después del primer intento de guardar.
- **Confirmado por código:** el filtrado y traslado de selección para campos numéricos estaba duplicado en fechas, horas y SSN; ahora usan `digitOnlyFieldValue`.
- **Hallazgo adicional confirmado por código:** el formulario económico inicializa `income` en `false`, por lo que abre en «Gasto». Si el usuario introduce un cobro y no cambia el selector, se guarda como gasto. Pendiente de corregir en Fase 4 con una elección explícita entre registrar ingreso y registrar gasto.
- **Riesgo técnico por validar:** Inicio y los módulos anidados usan historiales de navegación diferentes; probar Inicio/Atrás desde listados, detalle, edición, formularios relacionados y visor antes de afirmar que el historial es correcto.
- **Pendiente de prueba manual:** cursor al escribir, borrar, insertar en mitad del valor y pegar en Android real/emulador. Los tests unitarios no sustituyen esa comprobación.
- **Dependencia externa:** el correo requiere Email/Password activado en Firebase; las reglas modificadas deben desplegarse para exigir `email_verified` en el servidor.

## Fases restantes

- Fase 2 — direcciones y formularios relacionados: implementada; compilación superada. Falta recorrido manual en emulador.
- Fase 3 — horarios y calendario laboral: pendiente.
- Fase 4 — economía y resultados mensuales: pendiente.
- Fase 5 — fotos, documentos y comunicaciones: pendiente; el proyecto ya contiene componentes avanzados que deben integrarse, no duplicarse.
- Fase 6 — Inicio, tutorial, guía y estados vacíos: pendiente.
- Fase 7 — auditoría final y pruebas integrales: pendiente.

## Verificación de esta continuación

- `git diff --check`: superado.
- `:app:compileDebugKotlin` y `:app:compileDebugUnitTestKotlin`: superados en esta continuación. En la primera compilación de Fase 2 se detectó y corrigió el import de `rememberSaveable` en el selector de direcciones.
- Pruebas focalizadas (`DateTimeFieldsTest`, `PhoneFormattingTest`): superadas.
- Suite completa: 69 pruebas detectadas; 64 pasan y 5 fallan antes de ejecutar el cuerpo por denegación al crear `C:\Users\natal\.robolectric-download-lock` (Robolectric/MavenDependencyResolver). No se consideran fallos confirmados del producto; queda resolver el almacenamiento/caché de Robolectric para validarlas.
- Esquemas Room: sin cambios en esta fase; no se requieren migraciones para los cambios descritos.

## Fase 2 — direcciones y formularios relacionados

| Área | Estado | Evidencia / trabajo |
|---|---|---|
| Selección de ubicación para servicios/proyectos | Implementada | Alta y edición permiten abrir el mapa, elegir un punto y sincronizar dirección y coordenadas; editar manualmente la dirección sigue invalidando las coordenadas anteriores. |
| Dirección personal del empleado | Implementada | La dirección en su ficha se puede pulsar para abrir la app de mapas; si no hay coordenadas, se busca por texto. No se mezcla con las zonas de trabajo. |
| Materiales desde servicio/proyecto | Implementada | Si no hay materiales, el formulario ofrece crear uno; al guardarlo se vuelve a la ficha y se abre el registro de uso con ese material preseleccionado. |
| Dependencias vacías en formularios | Implementada | Desde material nuevo se puede crear el proveedor requerido conservando el estado del formulario; desde asignaciones se puede ir a registrar empleado o subcontratado si faltan trabajadores. |
| Volver y cancelar flujos relacionados | Compilado; falta prueba manual | Se conserva el estado de formulario al navegar a alta relacionada y se restaura la ficha o formulario de origen al volver/cancelar. |

### Validación pendiente de Fase 2

- Probar en emulador selección de un punto, edición de ubicación, apertura de dirección personal y regreso desde Maps.
- Recorrer servicio sin materiales → registrar material → registrar uso; cancelar cada paso y comprobar que no se pierde el formulario ni queda una selección anterior.
- Probar creación de proveedor desde material nuevo y alta de empleado/subcontratado desde asignación; comprobar botón atrás físico y botón Volver.
