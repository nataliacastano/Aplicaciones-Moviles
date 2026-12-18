# Economía · Parte 10.1

El presupuesto se guarda en `home_project_budgets` con el identificador del servicio o proyecto. La sincronización existente incluye estos registros y el campo `clienteNombre` de la unidad de trabajo. Quitar el presupuesto conserva los movimientos.

- Pendiente = máximo entre presupuesto menos cobros y cero.
- Resultado de gestión = cobros menos costes imputados. No representa el saldo bancario.
- Progreso = cobros / presupuesto × 100 cuando el presupuesto es positivo. La barra se limita al 100 %, pero el porcentaje y el exceso conservan su valor real.
- Los partes guardan horas realizadas y tarifa aplicada; los consumos guardan cantidad y precio aplicado. Las tarifas actuales no recalculan esos importes.
- Los movimientos de personal y materiales se consideran posibles duplicados de un registro operativo del mismo proyecto e importe. Para personal se compara el mes y para materiales la fecha. Cada registro operativo compensa como máximo un movimiento. Los movimientos restantes se suman como gastos independientes. No se modifican los registros originales.
- La coincidencia por fecha e importe es una aproximación. El modelo no identifica explícitamente la relación entre compra, consumo y movimiento. Dos operaciones independientes coincidentes pueden requerir revisión manual.
- Desde Room 15 los gastos permiten indicar pago y asociar proveedor o subcontratista. Los históricos quedan sin estado y sin asociación hasta que se editen. La migración añade columnas sin modificar importes.
