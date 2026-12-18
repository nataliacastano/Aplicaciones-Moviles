# GestiPro · Parte 10.2

## Economía

Los movimientos solo se descuentan como segunda representación de un coste operativo cuando tienen un vínculo explícito al mismo proyecto y al mismo importe. Los históricos sin vínculo siguen contando. Las coincidencias por fecha e importe se señalan para revisión. El formulario permite vincular un consumo o parte de horas existente. Los costes laborales utilizan la tarifa guardada en el parte. Los turnos planificados se almacenan por separado de las horas trabajadas.

La migración 15 → 16 añade dos columnas opcionales sin modificar movimientos anteriores. La cadena 14 → 15 → 16 se conserva.

## Fotografías y documentos

El editor compartido permite recorte libre mediante bordes y esquinas, proporción original, 1:1, 4:3, 3:4, 16:9 y 9:16, giro, ampliación, desplazamiento, vista previa y cancelación. Se conserva la fuente privada junto al archivo editado y sus coordenadas cuando procede. Las fotos antiguas sin fuente solo permiten editar la copia disponible.

El escáner utiliza la corrección de perspectiva existente, cuatro esquinas independientes, filtros por página, giro, reordenación, repetición, sustitución y edición de páginas. Genera un PDF en el orden elegido y permite previsualizarlo. Cámara y galería se ofrecen al adjuntar documentos y justificantes de movimientos. Los archivos PDF existentes se pueden previsualizar antes de confirmar. Los documentos pendientes se asocian al guardar el registro.

Los archivos permanecen en almacenamiento privado local. No se envían imágenes ni PDF a Firestore. No se añaden servicios externos ni dependencias. La sincronización remota de archivos sigue fuera del alcance.

## Verificación

- 190 pruebas unitarias aprobadas, incluidas las migraciones 14 → 15 → 16 y las pruebas de costes y proporciones.
- Compilación Debug correcta.
- Pixel Tablet aislado, prueba de PDF multipágina aprobada.
- Pixel Tablet aislado, prueba de perspectiva, filtro, giro y PDF aprobada.
- Batería instrumentada completa en Pixel Tablet aislado, 18/18 aprobadas. No se ha comprobado la cámara física del Vivo.

## Comprobación manual en el Vivo

1. Instalar una versión compatible firmada mediante actualización, conservando datos. Esta fase solo ha generado Debug y no la instala sobre la Release.
2. En la ficha de un empleado, añadir una foto desde cámara y otra desde galería. Probar recorte libre, proporciones, giro, zoom, vista previa y cancelar. Revisar la foto completa y editar el encuadre.
3. En un movimiento de gasto de proyecto, pulsar Adjuntar justificante y escanear tres páginas. Ajustar esquinas, girar una página, aplicar filtros, repetir y sustituir una página y cambiar el orden.
4. Previsualizar el PDF, confirmar y guardar el movimiento. Abrir el justificante y comprobar las páginas y el importe del movimiento. Reabrir la aplicación para comprobar la asociación.
5. Probar también seleccionar un PDF existente, cancelar la incorporación y volver a abrir el formulario. Comprobar la adaptación al girar el móvil y con TalkBack.

## Límites

La cámara física, la visualización con TalkBack y todos los tamaños y orientaciones requieren comprobación manual. La decodificación limita el tamaño de las imágenes para proteger la memoria. Las fuentes y sus ajustes se guardan como archivos auxiliares privados junto a las fotografías. La aplicación no recupera áreas descartadas de fotografías antiguas que carezcan de fuente.

## Git

Rama feature/auditoria-funcional. Se conservan las modificaciones locales previas y las de esta fase. Sin commit, push ni merge.
