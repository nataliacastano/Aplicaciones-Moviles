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
- **Hallazgo adicional confirmado por código:** el formulario económico inicializaba `income` en `false` y guardaba el cobro como gasto si no se cambiaba el selector. Corregido en Fase 4: ahora exige elegir explícitamente ingreso o gasto.
- **Riesgo técnico por validar:** Inicio y los módulos anidados usan historiales de navegación diferentes; probar Inicio/Atrás desde listados, detalle, edición, formularios relacionados y visor antes de afirmar que el historial es correcto.
- **Pendiente de prueba manual:** cursor al escribir, borrar, insertar en mitad del valor y pegar en Android real/emulador. Los tests unitarios no sustituyen esa comprobación.
- **Dependencia externa:** el correo requiere Email/Password activado en Firebase; las reglas modificadas deben desplegarse para exigir `email_verified` en el servidor.

## Fases restantes

- Fase 2 — direcciones y formularios relacionados: implementada; compilación superada. Falta recorrido manual en emulador.
- Fase 3 — horarios y calendario laboral: implementada; compilación y prueba unitaria de recurrencia superadas. Falta recorrido en emulador.
- Fase 4 — economía y resultados mensuales: implementada en código; compilación pendiente de validación por un fallo al conectar con el proceso Gradle en este entorno.
- Fase 5 — fotos, documentos y comunicaciones: implementada en código; compilación pendiente de validación por el mismo fallo del proceso Gradle.
- Fase 6 — Inicio, tutorial, guía y estados vacíos: implementada en código; compilación pendiente de validación por el fallo de conexión del proceso Gradle.
- Fase 7 — auditoría final y pruebas integrales: revisión estática realizada; compilación y pruebas de integración pendientes por el bloqueo del daemon Gradle.

## Verificación de esta continuación

- `git diff --check`: superado.
- `:app:compileDebugKotlin` y `:app:compileDebugUnitTestKotlin`: superados en las fases 2 y 3. En la primera compilación de Fase 2 se detectó y corrigió el import de `rememberSaveable` en el selector de direcciones.
- `HomeShiftTest`: superado; valida turnos puntuales y recurrencia semanal dentro de sus fechas.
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

## Fase 3 — horarios y calendario laboral

| Área | Estado | Evidencia / trabajo |
|---|---|---|
| Horas reales vs. planificación | Implementada | Los turnos usan tablas propias y no se suman a `RegistroHorasEntity`; existe acceso directo a «Registrar horas realmente trabajadas». |
| Turnos puntuales y recurrentes | Implementada | Selección de persona, servicio/proyecto, periodo, días y horas; admite finalización al día siguiente y edición/eliminación. |
| Aviso de solapamientos | Implementado | Al guardar un turno o tramo semanal se avisa de coincidencias del mismo trabajador/horario; se permite continuar si es intencionado. |
| Horario habitual y horario de apertura | Implementados | Se pueden registrar varios tramos y copiar el mismo tramo a varios días; la apertura se asocia a un servicio/establecimiento. |
| Calendario laboral | Implementado | Acceso desde Inicio, detalle de empleado y detalle de servicio/proyecto; vistas de día, semana y mes, filtros por trabajador y servicio y acceso a tareas/vencimientos existentes. |
| Persistencia y sincronización | Implementadas | Migraciones Room 6→7→8 crean las dos tablas nuevas; `HomeCloudSync` replica turnos y horarios semanales con tipos `shift` y `weeklyTime`, permitidos por Firestore Rules. |

### Validación pendiente de Fase 3

- Comprobar migración de una instalación con datos existentes a Room v8 en un emulador y validar que conserva todos los registros.
- Recorrer turnos nocturnos, recurrencias, alertas de solapamiento, edición, borrado y sincronización entre dos sesiones/dispositivos.
- Probar en pantalla pequeña las vistas día/semana/mes y los formularios de horario, apertura y registro de horas.
- Las excepciones con fechas concretas sobre un horario semanal (por ejemplo, vacaciones o festivos) quedan pendientes; la planificación puntual sí puede añadirse como turno de una fecha.

## Fase 4 — ingresos, gastos y rentabilidad de gestión

| Área | Estado | Evidencia / trabajo |
|---|---|---|
| Ingresos y gastos desde el servicio | Implementados | La ficha del servicio/proyecto ofrece «Añadir ingreso» y «Añadir gasto»; el formulario exige elegir el tipo, permite concepto, importe, fecha, categoría en gastos y notas opcionales. |
| Presupuesto y cobros | Implementados | Se guarda un presupuesto por servicio separado de los ingresos; se muestran cobros acumulados y saldo pendiente. El presupuesto no altera los ingresos. |
| Cobros parciales y periodos | Implementados | Cada importe es un movimiento explícito y puede representar operación, día, semana, mes o periodo personalizado. Los periodos se asignan al mes de cierre y no se generan operaciones futuras automáticamente. |
| Evitar ingresos solapados | Implementado | Se rechazan periodos de ingreso que se solapan con otros resúmenes o con operaciones detalladas del mismo servicio; operaciones individuales independientes siguen permitidas. |
| Editar y eliminar | Implementados | La lista de movimientos permite editar y eliminar. Los cambios se guardan en Room y actualizan los flujos que alimentan los resúmenes. |
| Coste de personal y materiales | Corregido en el cálculo | Inicio y estadísticas usan el mismo cálculo: cobros menos horas registradas, materiales utilizados y otros gastos. Si hay registros operativos de personal/materiales, movimientos de su misma categoría no se vuelven a sumar. |
| Etiquetas y explicación | Implementadas | Se usa «Resultado de gestión» y se explica que no es un cálculo fiscal; Estadísticas detalla la fórmula y aclara que presupuesto y cobros son distintos. |
| Persistencia y sincronización | Implementadas en código | Room sube a v10 con presupuesto y metadatos de periodo/notas; hay migraciones 8→9→10, replicación del presupuesto en `HomeCloudSync` y tipo `projectBudget` permitido en reglas Firestore. |
| Informe PDF | Actualizado | El informe separa presupuesto, pendiente, ingresos cobrados, costes y resultado de gestión. |

### Verificación de Fase 4

- Se actualizaron y añadieron pruebas unitarias para el error previo de materiales ausentes del resultado mensual, evitar doble conteo, cobros parciales y presupuesto separado de cobros.
- `:app:compileDebugKotlin` y `:app:compileDebugUnitTestKotlin` se intentaron dos veces, pero Gradle no pudo conectar con su proceso daemon local; no se pudo confirmar compilación ni ejecutar pruebas en este entorno.
- Pendiente la comprobación de migración desde Room v8 en un dispositivo/emulador, edición/borrado y sincronización Firestore entre dispositivos. No se conectó un emulador para esta fase.

## Fase 5 — fotografías, documentos y comunicaciones

| Área | Estado | Evidencia / trabajo |
|---|---|---|
| Foto de perfil y recorte | Integrados | Se conservó el flujo cámara/galería → recorte reutilizable ya existente para perfiles de empleados, subcontratados y administrador; la cabecera del menú ya presenta la foto del administrador. |
| Portada de servicio/proyecto | Implementada | Se puede capturar una portada directamente o establecer una foto de galería como portada. El listado y la cabecera de detalle seleccionan esa portada; Room convierte la primera foto antigua en portada durante migración 10→11. |
| Galería | Implementada | Las fotos adicionales no requieren categorías; sus detalles admiten título, descripción y categoría opcional. Se pueden abrir, ampliar y eliminar; al eliminar la portada, se elige otra foto existente si queda alguna. |
| Errores de imagen | Integrados | Las vistas de foto distinguen vacío, carga y fallo, y ofrecen reintento cuando falla la carga. |
| Documentos admitidos | Implementados | El selector permite PDF, DOC, DOCX, XLS y XLSX, sin imágenes. `checkDocument` coteja extensión/MIME y firma PDF, estructura ZIP OOXML o firma OLE antes de copiar, con máximo 20 MB. |
| Documentos en alta y fichas | Implementados | El alta de empleado guarda varios documentos validados con descripción y permite quitarlos antes de guardar. La ficha permite adjuntar, reemplazar, abrir/compartir y eliminar; la descripción se conserva y aparece en el visor. |
| Plantillas por destinatario | Implementadas | Se añadieron plantillas frecuentes de personal y proveedor; el redactor filtra según el tipo de contacto. Mensajería incluye empleados, subcontratados y proveedores. El flujo combinado conserva estado/previa y muestra los canales como abiertos o confirmados por la persona usuaria, sin afirmar envíos no verificados. |
| Persistencia | Implementada en código | Room sube a v11 con `description` de adjunto y migración 10→11; el campo tiene valor predeterminado para conservar registros existentes. |

### Verificación de Fase 5

- Añadidas pruebas unitarias para firma de PDF/OLE, estructura de DOCX/XLSX y rechazo de contenido renombrado, además del filtrado de plantillas por destinatario.
- `git diff --check`: superado; solo aparecen avisos de conversión de LF/CRLF en tres archivos.
- Se intentó compilar Kotlin y las pruebas unitarias; el wrapper pudo iniciar Gradle pero el cliente no logró conectarse al proceso daemon local. No se confirmó compilación ni se ejecutaron las pruebas.
- Pendiente la validación visual y de documentos externos en emulador/dispositivo. No hay un emulador conectado en este entorno.
- Limitación detectada: fotos y documentos se guardan en la carpeta privada del móvil. La auditoría final confirmó que `HomeCloudSync` tampoco incluye la tabla `home_attachments` en los flujos que disparan cambios ni en `loadLocal`/`applyRemote`; por tanto, ni siquiera replica actualmente sus metadatos. Los adjuntos no están disponibles en otro dispositivo.

## Fase 6 — experiencia de uso

| Área | Estado | Evidencia / trabajo |
|---|---|---|
| Orden de Inicio | Implementado | Los avisos prioritarios aparecen después del título, antes de agenda, indicadores y balance. La carga/error no presenta avisos vacíos como si fueran datos reales. |
| Avisos prioritarios | Implementados | Se muestran hasta tres avisos ordenados con vencidos primero, distintivo textual VENCIDO/PRÓXIMO y recuento separado; el resto se abre desde «Ver todos». |
| Filtros | Compactados | Buscar y Filtros se abren a demanda; los filtros activos se pueden quitar uno por uno, limpiar en bloque y muestran coincidencias vacías con instrucción para recuperar resultados. |
| Accesos rápidos y estados vacíos | Revisados | Inicio conserva acciones rápidas y enlaces a agenda/mensajería. Listados, avisos y agenda ya explican cómo avanzar cuando no hay registros; las tarjetas mantienen acciones de alta visibles. |
| Tutorial inicial | Añadido | Primera entrada de cada cuenta en cada instalación muestra cinco pasos con continuar, atrás u omitir; la preferencia local evita volver a interrumpir en entradas siguientes. |
| Guía en Ajustes | Añadida | «Abrir guía de uso» explica flujos de equipo, servicios, planificación, documentos, economía y comunicaciones. Informa que los adjuntos aún son locales. |

### Verificación de Fase 6

- `git diff --check`: superado; solo aparecen avisos de conversión de LF/CRLF en archivos con cambios anteriores.
- No se ha podido confirmar compilación por la incidencia del daemon Gradle documentada en Fases 4 y 5. Recorrido en emulador pendiente.

## Fase 7 — auditoría final de integración

### Hallazgos confirmados

- **Hallazgo corregido en esta fase:** `HomeAttachment` no estaba incluido en el flujo de `HomeCloudSync`; ahora se sincronizan registros y archivos con Firebase Storage. Su uso aún requiere configurar el bucket y desplegar las reglas.
- **Migraciones Room coherentes por inspección estática:** la base actual es v11; se encuentran las migraciones explícitas 8→9→10→11 y los esquemas históricos necesarios para las auto-migraciones 1→2, 3→4 y 5→6. No se pudo ejecutar una migración real en dispositivo.
- **Sincronización de presupuestos/turnos:** los listeners y serializadores de `projectBudget`, `shift` y `weeklyTime` están presentes; las reglas de Firestore contemplan esos tipos. La sincronización real entre cuentas/dispositivos queda pendiente de prueba con Firebase.
- **Reglas de repositorio:** `git diff --check` terminó correctamente. Muestra avisos informativos de conversión LF/CRLF, sin errores de whitespace.

### Verificación de Fase 7

- Se intentó la compilación y las pruebas Kotlin en fases anteriores; el cliente Gradle no pudo conectar con su daemon local. Por ello, esta auditoría no afirma que la rama compile ni que las pruebas pendientes pasen.
- No hay emulador conectado para validar recorridos visuales, migraciones o sincronización real.
- No se hicieron despliegues en Firebase ni operaciones Git de commit/push.

## Sincronización de adjuntos entre dispositivos

- Room v12 añade `remotePath` a cada adjunto y la migración 11→12 conserva las filas existentes.
- El código de `HomeCloudSync` contempla la replicación de metadatos en Firestore y los bytes en Firebase Storage, con rutas locales fuera de Firestore y objetos versionados. La sincronización de adjuntos queda desactivada por defecto (`ATTACHMENT_CLOUD_SYNC_ENABLED = false`) por la decisión del equipo de no activar Blaze; no bloquea la sincronización de datos de gestión.
- `storage.rules` restringe lectura, escritura y borrado al UID autenticado y verificado de la empresa; permite imágenes admitidas hasta 50 MB y documentos admitidos hasta 20 MB.
- Si el equipo cambia su decisión, para activarlo habrá que configurar el bucket, cambiar el indicador de código, activar Cloud Storage y desplegar `firestore.rules` y `storage.rules`. **Cloud Storage requiere que el proyecto esté en el plan Blaze**; Firebase ofrece cuota sin coste, pero puede haber cargos si se superan. No se desplegó desde este entorno.
- La compilación se intentó: el wrapper pudo iniciar Gradle, pero el cliente no logró conectar con el daemon local. Sincronización entre dos dispositivos pendiente. Este checkout no incluye `google-services.json`, así que no se pudo validar contra el proyecto real.