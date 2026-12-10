# Fase 0: registro rápido desde ordenador

## Resultado de la inspección

- Rama inspeccionada: `feature/auditoria-funcional`.
- Android ya usa Room para los datos locales y sincroniza los registros de gestión con `companyData/{uid}/records/{recordId}` en Firestore.
- Las reglas actuales solo permiten leer y escribir ese espacio al usuario autenticado cuyo UID coincide con el de la empresa y cuyo correo está verificado. Un navegador anónimo no puede entrar en los perfiles ni en los registros empresariales.
- No hay aplicación web, configuración de Hosting, solicitud de vinculación, sesión de ordenador ni bandeja de altas rápidas en el repositorio.
- Firebase Authentication está integrado en Android con cuenta de correo y contraseña. El repositorio no contiene activación de inicio anónimo para producción.
- Fotos y documentos se almacenan localmente; el alcance de esta fase excluye subirlos.

La referencia a `payload` como cadena es correcta para los registros sincronizados actuales. Esa colección no debe reutilizarse como bandeja web: las reglas y el sincronizador actuales esperan el formato propio de Room y otorgan acceso completo al propietario de la empresa.

## Campos obligatorios reales observados

Los formularios Compose actuales sirven como fuente de verdad inicial. En una web de altas rápidas habría que respetar estas validaciones y no pedir campos opcionales:

| Categoría | Campos requeridos por el formulario actual | Opcionales omitibles |
| --- | --- | --- |
| Empleado | nombre, apellidos, DNI/NIE válido, oficio, jornada, teléfono, correo válido, salario base mensual, 12 dígitos de Seguridad Social, lugar de residencia y dirección personal | documentos, foto, asignaciones y zonas laborales |
| Subcontratado | nombre comercial, oficio | persona de contacto, CIF/DNI, teléfono, correo; la tarifa es opcional con valor inicial 0 |
| Proveedor | nombre de empresa | contacto, CIF, teléfono y correo |
| Material | nombre, proveedor existente, unidad de medida, precio unitario válido | no se detectó otro campo opcional en el alta |
| Servicio | nombre, ubicación, fecha de inicio válida | cliente, fecha de fin |
| Proyecto | nombre, ubicación, fecha de inicio válida | cliente, fecha de fin prevista |

Los IDs internos no son campos de entrada. Los materiales requieren una referencia mínima a un proveedor; habrá que mostrar solo proveedores de la empresa y los datos mínimos necesarios para seleccionarlo.

## Requisitos de interfaz registrados

La información solicitada se debe integrar de forma contenida cuando se diseñen las pantallas, una vez validada la arquitectura:

1. **Android antes de vincular:** explicar que el ordenador solo crea empleados, subcontratados, proveedores, materiales, servicios y proyectos; no consulta ni edita registros, y no admite fotos, documentos, importaciones, horarios, economía o comunicaciones. Mostrar duración, máximo de 200 altas, caducidad del código y revocación. Permitir elegir 30 min, 1 h o 2 h.
2. **Centro web:** recordatorio breve: «Desde aquí solo puedes crear registros. Puedes completar el resto de la información desde el móvil.» Añadir desplegable «Ver limitaciones» con la lista completa, el tiempo restante y el contador `n/200`.
3. **Formulario:** mostrar solo «Se solicitan los datos obligatorios. Puedes completar el resto de la información desde el móvil.»
4. **Guía Android:** documentar el alcance, el código de un solo uso, la confirmación desde el móvil, duración, límite, datos opcionales que quedan para el móvil y comportamiento al alcanzar límite/caducar/revocar.
5. Si se alcanza el máximo: explicar que la sesión ya registró 200 altas y que debe volver a autorizar una sesión (si la arquitectura permite nuevas sesiones) o terminar en el móvil. Si la cuota de Firestore se agota, detener el registro y explicar que se reanudará al restablecerse la cuota; en Spark no se debe ofrecer actualización a Blaze como salida asumida por el equipo.

No se han añadido estas pantallas: la Fase 0 del documento exige validar primero la prueba de concepto.

## Arquitectura: evaluación inicial

### Candidata a probar

- Navegador con identidad anónima para vincular la solicitud a una identidad concreta. No es una identidad autorizada para consultar datos empresariales.
- Solicitud efímera identificada por un nonce aleatorio de alta entropía generado con `crypto.getRandomValues` en web / `SecureRandom` en Android. QR y código manual deben transportar el mismo secreto aleatorio; seis dígitos no bastan como secreto de autorización.
- Android autenticado y con correo verificado lee la solicitud, confirma la identidad del navegador y crea una sesión de hasta dos horas. El bloqueo de sesión por empresa debe impedir una segunda sesión simultánea.
- Colección de entrada separada con campos por tipo, lista permitida de claves, límites de longitud y tipos, empresa/sesión/navegador enlazados. El navegador solo crea elementos; Android lee, valida de nuevo con las reglas/repositorios actuales e incorpora idempotentemente.
- Android es el único que puede cambiar el estado de procesamiento o revocar sesión. La web nunca obtiene acceso a `companyData/{uid}/records` ni a las colecciones existentes.
- `request.time` de reglas para expiración, no el reloj del navegador. La caducidad del código: cinco minutos y uso único.

### Riesgos que requieren resolver en la prueba

- Las reglas de Firestore pueden usar `getAfter()` para exigir cambios atómicos y validar cupos, pero cada evaluación tiene límite de llamadas a documentos y esas lecturas auxiliares pueden generar lecturas facturables incluso cuando la regla rechaza la petición. La regla de 200 necesitaría diseñarse y probarse como una operación atómica, no como un contador JavaScript.
- Reglas no proporcionan un limitador global robusto de intentos por IP. Cuentas anónimas múltiples pueden intentar crear solicitudes y consumir cuota. Un límite dentro del navegador no es seguridad. App Check es candidato a evaluar, pero no se activa en producción y no elimina por sí solo todos los abusos/cuotas.
- Permitir al administrador localizar solicitudes sin exponer códigos exige decidir el flujo concreto de consulta. No se debe publicar una consulta abierta de solicitudes ni usar un código corto como contraseña.
- Una bandeja pendiente requiere limpieza. Sin proceso servidor programado, se necesita limpieza oportunista autorizada desde Android y un tope de antigüedad; no se puede prometer borrado puntual si Android no vuelve a conectarse.
- La incorporación a Room y la actualización de estado en Firestore no comparten una transacción. La idempotencia debe basarse en un `submissionId` estable y registro de procesados para recuperarse de cierres en mitad del flujo.
- El resumen `n/200`, tiempo restante y estado de cada alta deben derivarse de documentos autorizados del servidor y reflejar errores de cuota, no ser contadores solo visuales.

### Recomendación provisional

Probar con Firebase Auth y Firestore Emulator en un proyecto `demo-*`, usando reglas denegatorias por defecto. Aún no aprobar despliegue. Si la prueba confirma que los permisos, el acceso a la solicitud y el cupo son seguros con reglas cliente/cliente bajo Spark, continuar con bandeja independiente. Si la protección contra creación masiva o el descubrimiento seguro de la solicitud no se puede demostrar, descartar vinculación anónima directa y no sustituirla por permisos abiertos: una solución con backend confiable requeriría servicio servidor, expresamente excluido por coste/alcance.

## Consumo estimado, sin medir

Las cifras siguientes son un orden de magnitud para planificar, no mediciones de una PoC. No cuentan listeners extra ni reintentos, y las lecturas de `get/exists/getAfter` de las reglas pueden sumar operaciones de lectura.

| Operación | Lecturas aproximadas | Escrituras aproximadas |
| --- | ---: | ---: |
| Solicitud de protocolo A con cupo por identidad | 2 aprox. por solicitud | 2 (solicitud + ranura por UID) |
| Autorizar sesión y consumir solicitud | 1–3 | 2–3 |
| Enviar 1 alta | 1–2 | 1 (bandeja) |
| Procesar 1 alta en Android | 1–2 | 2 (registro sincronizado + estado procesado; Room es local) |
| Crear 200 altas y procesarlas | 400–800 | 600–800 |
| Revocar | 1–2 | 1–2 |

Firestore Standard en Spark ofrece como referencia 50.000 lecturas y 20.000 escrituras diarias para una base gratuita, compartidas con las demás funciones de la app; al agotar cuota Spark, el producto se detiene hasta el siguiente ciclo. Las lecturas `get/exists/getAfter` usadas por reglas cuentan como lecturas facturables/consumo. Doce solicitudes de protocolo A con la ranura propuesta implican al menos 24 escrituras más lecturas auxiliares. A modo de techo teórico, 10.000 solicitudes de ese tipo consumirían 20.000 escrituras solo en solicitud/ranura, sin contar autorización, altas, sincronización ni validaciones. No es un valor medido y no despliega Hosting en producción. [Cuotas Firestore](https://firebase.google.com/docs/firestore/pricing), [lecturas de reglas](https://firebase.google.com/docs/firestore/security/rules-conditions).

## Prueba de concepto y verificaciones

### Preparación añadida

- `tools/quick-registration-poc/firebase.json`: configuración aislada de Auth y Firestore Emulator en `127.0.0.1`; UI desactivada; ninguna referencia a Storage, Functions o Hosting.
- `tools/quick-registration-poc/firestore.rules`: reglas experimentales separadas de `firestore.rules` de la aplicación.
- `tools/quick-registration-poc/poc.test.mjs`: 27 casos del protocolo A, conservados como referencia; incluyen abuso de solicitudes abiertas.
- `tools/quick-registration-poc/firebase-protocol-b.json`, `firestore-protocol-b.rules` y `poc-protocol-b.test.mjs`: configuración, reglas y batería independientes del protocolo B.
- `tools/quick-registration-poc/package.json`: dependencias de test locales a la carpeta PoC. No se instalaron globalmente ni se ejecutaron scripts de terceros.

El proyecto demo usado en los comandos es `demo-registro-rapido`. No se inició sesión, no se seleccionó un proyecto real, no se desplegó nada y no se tocó Firebase de producción.

### Versiones comprobadas

Usando las rutas locales de Windows y una variable de configuración XDG temporal para que Firebase CLI no intente escribir en la configuración global:

- Node: `v26.14.0`.
- npm: `11.21.3`.
- Firebase CLI: `15.38.1`, `--version` terminó con código 0.
- Java usado: OpenJDK `25.0.3` de Android Studio.
- JAR de Firestore Emulator: `1.22.0`, localizado en caché.
- Node 26 no impidió ejecutar la CLI ni empezar su comando de emuladores. La advertencia `EBADENGINE` reportada durante la instalación corresponde a `superstatic` y su requisito de Node 20/22/24, pero `superstatic` es dependencia asociada a Hosting, que esta fase no ejecuta. Esto no demuestra compatibilidad total de todos los componentes con Node 26; en esta ejecución el bloqueo ocurrió al abrir puertos locales.
- Las dependencias locales ya están instaladas en esta carpeta tras la instalación manual compartida por la usuaria; existen `node_modules` y `package-lock.json`. En el primer intento de esta sesión npm sí registró `ENOTFOUND` para `https://registry.npmjs.org/@firebase%2frules-unit-testing`; no se autorizaron scripts ni se modificó configuración global.

### Resultado real de ejecución

- Ejecución manual comunicada por la usuaria antes de este cambio: **21 pruebas ejecutadas, 20 superadas, 1 excepción en la prueba 21**. Las pruebas 1–20 se registran como resultado comunicado, no como una ejecución realizada por esta sesión.
- La excepción de la prueba 21 era un error del test, no una denegación de seguridad: `withSecurityRulesDisabled(callback)` no entrega al llamador el valor devuelto por el callback. Por eso `adminView` quedaba `undefined` y el acceso a `adminView.size` lanzaba `TypeError`. El test se corrigió capturando `snapshot.size` en una variable externa dentro del callback.
- `node --check poc.test.mjs`: **superado** en esta sesión (comprobación de sintaxis JavaScript, no de reglas).
- Firebase CLI `--version`: **superado**, versión correcta y código de salida 0 con `XDG_CONFIG_HOME` temporal.
- Inicio de Auth/Firestore Emulator con `--project demo-registro-rapido`: **bloqueado**. El CLI informó que el ID `demo-registro-rapido` es de demostración y empezó a iniciar los emuladores, pero terminó con `TIMEOUT: Port 4400 on 127.0.0.1 was not active within 60000ms` y código 1. La sesión también rechazó conexiones locales con `Intento de acceso a un socket no permitido por sus permisos de acceso. (127.0.0.1:8080)`.
- Ejecución de `npm.cmd test` en esta sesión después del arreglo: Node informa **27 cancelados, 0 pasados, 0 fallidos**, porque el hook de inicialización no pudo contactar Firestore Emulator. Error exacto: `TypeError [Error]: fetch failed`, causa `connect EACCES 127.0.0.1:8080`. No se ejecutó el cuerpo de ningún test ni se validaron reglas; no se interpreta como fallo de las aserciones.
- El resultado comunicado de la prueba 21 confirma que las 12 escrituras de solicitud de 12 UIDs anónimos distintos llegaron a completarse; la excepción ocurrió después al contar los documentos. Esto reproduce una limitación real del protocolo A previo: una identidad nueva puede crear solicitudes. Además, las reglas anteriores tampoco limitaban varias solicitudes desde el mismo UID.
- Se añadió en protocolo A una ranura atómica por UID anónimo: solo una solicitud pendiente hasta que caduque (máximo cinco minutos), y renovación posterior. El test 22 comprueba el rechazo de repetición de la misma identidad y el 23 comprueba renovación después de caducidad; **ambos están escritos, no ejecutados**. La prueba 21 seguirá esperando que 12 identidades diferentes puedan crear 12 solicitudes: si pasa, es una demostración de abuso residual, no de seguridad.
- Se añadieron tests escritos para solicitud caducada (24), contador manipulado (25), dos altas en un batch para saltarse el cupo (26) y acceso a referencias mínimas de proveedores (27). No ejecutados en esta sesión.
- El caso del código solo comprueba en el diseño que QR y entrada manual deben llevar el mismo nonce; no existe generador QR/interfaz ni se ha probado escaneo de cámara.
- El caso idempotente previsto solo puede probarse a nivel de bandeja/estado; Android aún no tiene integración de altas rápidas en Room. No se probó incorporación real ni duplicados dentro de la base Android.

La batería se repite desde PowerShell en Android Studio o una terminal Windows que permita sockets locales. Dependencias ya instaladas; el comando no despliega nada y usa solo el proyecto demo:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;C:\Program Files\nodejs;C:\Users\natal\AppData\Roaming\npm;$env:Path"
$env:XDG_CONFIG_HOME = Join-Path $env:TEMP 'firebase-cli-phase0'
cd "<raíz-del-repositorio>\tools\quick-registration-poc"
firebase.cmd emulators:exec --only auth,firestore --project demo-registro-rapido --config firebase.json "npm.cmd test"
```

No se debe quitar `--ignore-scripts` de forma general para resolver advertencias. Node 26 no produjo una incompatibilidad demostrada en esta sesión; Firebase CLI resolvió `--version` y entró al comando de emuladores. `superstatic` pertenece a Hosting y aquí no se usa. Si en la terminal de Android Studio sale un error real de runtime atribuible a Node 26, Node 24 LTS es la alternativa que satisface su rango de motor; no hace falta cambiar globalmente mientras no aparezca ese error.

## Abuso de cuotas y protocolos

### Mitigación del protocolo A

La ranura `quickLinkRequestSlots/{browserUid}` hace atómica la creación de la solicitud y un solo puesto pendiente por UID anónimo, con renovación tras cinco minutos. Reduce repeticiones accidentales o simples desde una misma identidad. **No impone un límite global ni protege frente a múltiples UIDs anónimos**: la prueba 21 comunicada por la usuaria creó 12 solicitudes con 12 identidades. No existe un límite por IP verificable en reglas de Firestore, y el JavaScript tampoco puede imponerlo.

### App Check

App Check puede rechazar peticiones de clientes que no presenten una atestación válida si se configura su enforcement. Para web, Firebase documenta reCAPTCHA Enterprise; indica 10.000 evaluaciones mensuales sin coste y cargos por encima. Puede elevar el coste de ataque para clientes automatizados, pero no es un rate limiter por UID/IP, no impide abuso desde clientes legítimos y no debe tratarse como garantía absoluta. Con el requisito de no facturación habría que medir/monitorizar y detener el flujo antes de exceder el nivel gratuito; aún no se configuró ni probó. [App Check y cuotas](https://firebase.google.com/docs/app-check), [App Check web](https://firebase.google.com/docs/app-check/web/recaptcha-enterprise-provider).

### Comparación

| Criterio | A: navegador solicita; Android aprueba | B: Android genera invitación; navegador la reclama |
| --- | --- | --- |
| Seguridad | Confirmación explícita desde móvil y vínculo a UID; deja solicitudes anónimas públicas de crear, aunque el cupo por UID reduce repetición. | El móvil autenticado origina cada permiso. Token de un uso, breve y de alta entropía; el navegador no puede crear solicitudes arbitrarias antes de tener invitación. El token es bearer: si se roba antes de reclamarlo, otro navegador podría reclamarlo. |
| Cuotas/abuso | Dos escrituras por solicitud con ranura, además de accesos de reglas; UIDs múltiples multiplican solicitudes y consumen la cuota compartida. | Una invitación y bloqueo escritos por Android y una lectura/reclamación por navegador; no elimina intentos de lectura a códigos aleatorios ni abusos tras una invitación válida, pero elimina la escritura global no autorizada de solicitudes. |
| Frecuencia | Reglas aplican una solicitud por UID anónimo cada cinco minutos; no controlan UID/IP global. | Android puede imponer una sola invitación pendiente por empresa mediante un documento de bloqueo fijo y reglas; solo dueño verificado puede reemplazarla una vez caducada o revocada. |
| Implementación | Se acerca al recorrido actual de QR de ordenador y confirmación de móvil, pero necesita un listener y la ranura de solicitud. | Más simple para cuotas: crear la invitación en Android, mostrar QR/enlace y permitir código manual; navegador se autentica anónimamente y reclama la invitación. No requiere colección pública de solicitudes. |
| Spark / UX | Compatible con Spark, con riesgo residual de abuso por múltiples UIDs. | Compatible con Spark y más sobrio en escrituras anónimas; requiere iniciar el flujo desde Android. La autorización ocurre al crear la invitación en el teléfono. |

**Recomendación provisional: B.** La mitigación de A por UID no es suficiente para prometer protección de cuotas bajo abuso de múltiples identidades; App Check ayuda pero tampoco fija un máximo global. B reduce esa superficie sin backend pagado: solo Android autenticado y verificado crea una invitación en una ruta privada de la empresa; expiración de cinco minutos, un solo uso, un máximo de una invitación activa, sesión máxima de dos horas, revocación y cupo atómico de 200. Las reglas B y su batería aún deben validarse en Emulator Suite antes de dar arquitectura por aprobada. Ningún protocolo queda inmune a agotamiento de cuota; Spark suspende el producto cuando agota su cuota diaria y no permite cobrar el exceso en ese plan. [Planes Firebase](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans).

### Código manual

Mantener por ahora 26 caracteres Base32 generados desde 16 bytes criptográficos (`128 bits` efectivos). No reducirlo mientras no exista limitación global de intentos demostrada. Para hacerlo más cómodo sin bajar entropía, agruparlo en bloques de cinco caracteres, autocapitalizar y permitir pegar. La fase 1 de Android muestra enlace y código manual; QR no se implementa en esta fase. En B el token solo aparece después de una acción de Android, caduca en cinco minutos y se consume una vez. La entropía hace inviable la enumeración práctica, pero no sustituye App Check, la caducidad ni la protección contra lectura abusiva.

## Protocolo B: PoC independiente

La decisión de equipo descarta A como arquitectura de producción. A y sus pruebas se conservan solo para referencia. La nueva PoC B no cambia las reglas productivas ni incluye solicitudes públicas.

### Flujo diseñado

1. Android verifica que el administrador tiene correo verificado y genera 16 bytes con `SecureRandom`; codifica el valor como 26 caracteres Base32.
2. Android crea, en un batch atómico, la invitación `/quickInvitations/{code}` y el bloqueo de empresa `companyData/{uid}/quickInvitationLocks/active`. La invitación incluye solo UID opaco de empresa, UID del dueño, duración elegida, creación, vencimiento, estado y campos de reclamación/confirmación. No lleva correo, nombre de empresa ni datos personales.
3. La invitación dura cinco minutos. Solo el código exacto permite un `get`; los clientes anónimos no pueden listar invitaciones ni escribirlas. El `#código` se elimina al cargarlo y se introduce en memoria para el `get`.
4. El navegador reclama la invitación cambiando `READY` a `CLAIMED`, guardando su UID anónimo y hora de servidor. Si dos navegadores compiten, solo uno puede cambiar el documento desde `READY`; el otro debe recibir denegación.
5. La reclamación no crea sesión, no expone proveedores y no da permiso para altas. Android observa el documento que ya creó y el administrador elige Confirmar o Rechazar.
6. Confirmar cambia la invitación a `AUTHORIZED` y crea en el mismo batch una sesión vinculada al UID anónimo reclamante. La duración permitida está limitada por la invitación a 30, 60 o 120 minutos. La sesión nunca puede ampliarla.
7. El navegador solo puede crear documentos estructurados en `quickInbox` junto con un incremento unitario atómico. La sesión limita a 200 altas; Android procesa la bandeja y cambia el estado. Revocar en Android, cerrar en navegador o caducar la sesión bloquea nuevas altas.
8. Rechazar una reclamación deja el documento consumido y permite emitir una nueva invitación. No se reutiliza el token anterior.

Colecciones de la PoC:

- `quickInvitations/{code}`: invitación y estado de reclamación/confirmación; sin `list`.
- `companyData/{uid}/quickInvitationLocks/active`: una invitación pendiente o sesión activa por empresa.
- `companyData/{uid}/quickSessions/{code}`: UID anónimo aprobado, duración, contador y estado de cierre/revocación.
- `companyData/{uid}/quickInbox/{submissionId}`: nuevas altas solamente, con claves y campos por categoría.
- `companyData/{uid}/quickSupplierReferences/{supplierId}`: el ID es el ID del documento y el contenido solo incluye el nombre; no incluye contacto/CIF/teléfono/correo.

La referencia de propietario se valida contra `authProfiles/{uid}`. Al crear un material, las reglas comprueban que `proveedorId` exista en `companyData/{uid}/quickSupplierReferences/{supplierId}` de la misma empresa. El navegador puede consultar la colección completa de referencias solamente si la sesión de esa empresa está activa, no cerrada y no caducada; la regla es compatible con un `getDocs(collection(...))` sin filtros porque la autorización depende del UID vinculado y del bloqueo/sesión de esa ruta. Las reglas niegan la consulta tras cerrar, revocar o caducar la sesión. Las referencias no permiten update ni delete. El navegador tampoco tiene acceso a `companyData/{uid}/records`, perfiles, empresas ajenas, escrituras a invitaciones ni estados de procesamiento. Rechazo, aprobación y revocación están restringidos a la empresa dueña.

### Enlace temporal y QR

El enlace propuesto es la URL fija de Hosting con el código en el fragmento (`https://<hosting>/registro#<codigo>`), sin UID de empresa ni información personal. El fragmento no se envía en la petición HTTP ni en la cabecera `Referer`, pero sí queda visible para la página y podría quedar en el historial/extensiones. El cliente web debe leerlo inmediatamente, guardarlo solo en memoria y limpiar la dirección con `history.replaceState`; la página no tendrá analítica ni scripts de terceros. La propiedad del fragmento está documentada por [MDN](https://developer.mozilla.org/en-US/docs/Web/URI/Reference/Fragment) y [MDN Referer](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/Referer).

El código manual se escribe en la dirección fija y usa el mismo documento/protocolo que el enlace. Para reducir errores sin reducir entropía: grupos de cinco caracteres, autocapitalización y pegar desde el portapapeles. El QR de ordenador después de reclamar se descarta en la PoC: Android ya conoce la invitación y observa su estado; un segundo QR duplicaría el mecanismo de transporte sin reforzar la comprobación de UID. El QR del enlace generado en Android puede estudiarse al implementar la interfaz, pero no forma parte de esta fase.

Compartir el enlace por correo/WhatsApp hace que el usuario entregue voluntariamente el token a esa aplicación. Por ello debe caducar en cinco minutos y el primer reclamante puede ser rechazado; si el enlace se filtra o se reclama por error, el administrador lo rechaza y genera otro. El protocolo no es inmune a robo de enlace ni a ataques de disponibilidad.

### Pruebas B preparadas y estado

`poc-protocol-b.test.mjs` contiene **38 pruebas escritas** para identidad anónima real del Auth Emulator, entropía del código, fragmento, creación solo por dueño verificado, no listado, reclamación de un uso, carrera entre navegadores, confirmación posterior, rechazo, caducidad antes/después de reclamar, aislamiento, duración 30/60/120, invitación/sesión única, bloqueo de solicitudes múltiples sin invitación, bandeja, límites por contador y batch, revocación, cierre, caducidad, referencias y repetición de IDs. Su existencia no significa que estén superadas.

La primera ejecución manual comunicada fue **38 ejecutadas, 36 superadas, 2 fallidas, 0 canceladas y 0 omitidas**. Las pruebas 10 y 30 fallaron por un path inválido para Firestore: `companyData/{uid}/quickReferences/suppliers/{supplierId}` tenía cuatro segmentos para una colección y cinco para un documento. Se corrigieron las reglas A y B, consultas, seeds y validaciones a `companyData/{uid}/quickSupplierReferences/{supplierId}`.

La corrección se aplicó en las reglas A y B, en las comprobaciones `exists()` de `proveedorId`, en los seeds y consultas de pruebas, y en este documento. La prueba 30 ahora comprueba además que el ID del proveedor viene del ID del documento, que la consulta completa devuelve solo el nombre, y que el navegador no puede crear, modificar o eliminar referencias. También comprueba que las reglas rechazan CIF/teléfono/correo incluso si el propietario intenta añadirlos. Las aserciones existentes de consulta previa, otras empresas, material con proveedor propio, material con proveedor ajeno, cierre, revocación y caducidad se mantienen. No añadí casos nuevos ni eliminé las 38 pruebas.

La consulta `collection(db, "companyData/{uid}/quickSupplierReferences")` tiene tres segmentos (colección) y `.../{supplierId}` cuatro (documento). La regla `list` permite al navegador leer esa colección únicamente mientras su UID esté ligado a una sesión activa de esa empresa. La consulta sin filtros quedó comprobada en Emulator Suite, junto con el aislamiento por empresa y el contenido mínimo.

La ejecución definitiva comunicada por la usuaria, desde Android Studio después de corregir las rutas, fue: **38 ejecutadas, 38 superadas, 0 fallidas, 0 canceladas, 0 omitidas; código de salida 0; 70.640,2492 ms**. Incluye las pruebas 10 y 30. Esta es evidencia de la PoC B y las reglas experimentales bajo los escenarios del Emulator Suite; no es una auditoría de la aplicación completa ni una validación de producción.

El comando para correr A y B secuencialmente desde la carpeta PoC en Android Studio/PowerShell es:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;C:\Program Files\nodejs;C:\Users\natal\AppData\Roaming\npm;$env:Path"
$env:XDG_CONFIG_HOME = Join-Path $env:TEMP 'firebase-cli-phase0'
cd "<raíz-del-repositorio>\tools\quick-registration-poc"
firebase.cmd emulators:exec --only auth,firestore --project demo-registro-rapido --config firebase-protocol-b.json "npm.cmd test"
```

Esto inicia solo Auth y Firestore con proyecto de demostración; no despliega. npm ejecuta `test:a` y después `test:b`. Cada suite instala sus reglas experimentales en Emulator Suite; no hay una ruta al Firebase real.

### Consumo estimado B (no medido)

| Operación | Escrituras propias estimadas | Lecturas adicionales aproximadas |
| --- | ---: | ---: |
| Android crea invitación + bloqueo | 2 | 2–4 validaciones de reglas, según caché de accesos |
| Navegador reclama | 1 | 1–2 |
| Android confirma y crea sesión | 2 | 2–5 |
| Una alta desde web + contador | 2 | 2–4 accesos de reglas; más lectura de sesión para mostrar el contador |
| Android incorpora y marca procesada | 2 | 1–3 accesos de reglas, además de lectura de la bandeja |
| Flujo completo de 200 altas | ~805 | ~1.000–2.000, muy dependiente de listeners/caché |

Son órdenes de magnitud teóricos, no una captura del Emulator Suite ni mediciones de cuota. Las validaciones en reglas pueden añadir lecturas; no utilizar listeners de colección ni polling repetitivo. El producto Firestore en Spark deja de atender al agotar las cuotas gratuitas; el producto se detiene y el mensaje debe explicar la espera hasta el siguiente ciclo, sin sugerir Blaze. Las cifras se deben recalibrar después de medir.

### Riesgos residuales B

- No se crea ninguna escritura de solicitud sin invitación, pero aún pueden llegar lecturas anónimas a IDs aleatorios. Los 128 bits hacen inviable enumerar códigos de forma práctica, no evitan floods de red ni garantizan disponibilidad.
- La invitación es un bearer token: compartir, copiar, extensiones del navegador o el historial pueden exponerla. El fragmento reduce exposición a HTTP/referrer, no protege de JavaScript/extensiones; hay que limpiar la URL y evitar terceros.
- La identidad anónima puede multiplicarse, pero UIDs sin invitación no tienen permiso para crear documentos. El Auth Emulator testea el flujo; no mide límites de abuso del servicio Auth real.
- Las reglas validan estructura/clave y asociación con referencias mínimas, pero Android debe volver a aplicar DNI/email/fechas y validaciones de negocio al incorporar. La transacción Room + estado Firestore no es atómica; la integración idempotente real con Room queda fuera de esta PoC.
- No hay limpieza programada. Android puede retirar invitaciones/sesiones caducadas cuando vuelva a conectarse, sin TTL facturable; hasta entonces se conservan documentos pequeños.
- App Check no se activó, porque no es requisito y el equipo prohibió producción durante esta fase. Tampoco se utiliza como rate limiter.

## Veredicto

**Fase 0 cerrada; Protocolo B seleccionado para la implementación.** Protocolo A queda descartado y no debe usarse en producción. La PoC B superó 38/38 escenarios informados en Emulator Suite. La integración definitiva en Android y web, la revisión de reglas junto a las reglas productivas y la validación del centro web todavía están pendientes. Los resultados no prueban que toda la aplicación sea segura. Persisten riesgos de disponibilidad y cuotas por lecturas/floods, robo o exposición del enlace secreto, límites de Auth, recuperación offline, validación de datos al incorporarlos a Room, compatibilidad de las reglas fusionadas y limpieza de documentos caducados. No desplegar reglas experimentales. Mantener Spark y no habilitar servicios de pago.

No se modificó `main`, no se cambiaron las reglas productivas, no se desplegó Firebase y no se añadieron interfaces finales.

## Referencias oficiales consultadas

- [Planes y cuotas de Firebase](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans)
- [Condiciones y límites de llamadas desde reglas de Firestore](https://firebase.google.com/docs/firestore/security/rules-conditions)
- [Operaciones atómicas y `getAfter()`](https://firebase.google.com/docs/firestore/manage-data/transactions)
- [Instalación de Local Emulator Suite](https://firebase.google.com/docs/emulator-suite/install_and_configure)
- [Pruebas de reglas con Emulator Suite](https://firebase.google.com/docs/firestore/security/test-rules-emulator)
