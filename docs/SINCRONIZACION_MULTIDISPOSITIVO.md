# Sincronización entre dispositivos

## Qué comparte

Los datos operativos se guardan en Room para que la aplicación pueda abrir y editar sin esperar al servidor. Durante toda la sesión autenticada, `HomeCloudSync` observa cambios locales y remotos —también al navegar por Perfil o Ajustes— y replica registros en Firestore bajo `companyData/{uid}/records`.

Se sincronizan empleados, subcontratados, proveedores, materiales, servicios/proyectos, horas, movimientos económicos, tareas, obligaciones, asignaciones y zonas laborales. Las referencias entre registros conservan sus IDs. Las altas nuevas reciben un ID aleatorio positivo para evitar que dos móviles creen accidentalmente el mismo ID secuencial.

La sincronización se limita al mismo UID de Firebase. Las reglas permiten leer o escribir únicamente cuando `request.auth.uid` coincide con el UID de la empresa. No se concede acceso a otra cuenta.

## Conflictos y borrados

Cada documento tiene una revisión creciente y las escrituras verifican la revisión que leyeron. Si dos dispositivos editan el mismo registro a la vez, se conserva una copia privada de la versión desplazada en `companyData/{uid}/conflicts` antes de aplicar la revisión compartida. Inicio muestra los conflictos pendientes y permite restaurar una copia como nueva revisión compartida. La copia queda marcada como resuelta y se conserva como historial.

Los borrados se sincronizan mediante marcas de eliminación sin guardar de nuevo el contenido borrado. Las escrituras que quedan sin conexión permanecen en Room; al reconectar, el observador vuelve a intentar la sincronización. Inicio muestra un aviso cuando la sincronización queda pendiente.

## Fuera de este alcance

Fotos, portadas, documentos y otros archivos requieren Firebase Cloud Storage para compartirse. El código de subida/descarga y las reglas están preparados, pero **no se activará Storage**: el equipo ha decidido no asociar el proyecto al plan Blaze ni asumir el posible coste. Mientras se mantenga esa decisión, las fotos y documentos permanecen en el móvil que los añadió y no se sincronizan. No se deben considerar copias compartidas o respaldadas en la nube. Los campos `fotoUrl` de perfil tampoco se envían a Firestore.

Los datos antiguos de dos móviles que se editaron por separado antes de instalar esta versión pueden tener IDs secuenciales coincidentes. En caso de colisión, la versión local desplazada queda protegida en `conflicts`; no se mezclan automáticamente registros distintos solo porque tengan nombres parecidos.

## Activación

La activación de Cloud Storage está descartada por la decisión de costes documentada en el README. No se debe crear el bucket, activar Blaze ni desplegar `storage.rules` sin que el equipo cambie explícitamente esa decisión.

El proyecto ya usa Firebase Auth y Firestore, pero sus reglas publicadas solo cubren `authProfiles`. Para que la sincronización y la restauración de conflictos funcionen hay que publicar el `firestore.rules` actualizado de esta rama en el mismo proyecto Firebase. Hasta entonces, el servidor rechazará `companyData` por las reglas actuales y la aplicación conservará los cambios en el dispositivo mostrando que la sincronización está pendiente.

Tras publicar las reglas, instala la misma versión de la app en ambos móviles e inicia sesión con la misma cuenta. La sincronización empieza al entrar en la aplicación autenticada: los registros existentes del teléfono conectado se suben y el segundo dispositivo los descarga en su base local.

## Validación pendiente

- Prueba manual con dos dispositivos reales/emuladores y el mismo usuario Firebase.
- Probar alta, edición y borrado en el dispositivo A y comprobar propagación al B.
- Editar el mismo registro sin conexión en ambos; comprobar que se crea una copia de conflicto antes de decidir una versión compartida.
- Probar reglas con Firebase Emulator Suite y luego publicar las reglas revisadas.
