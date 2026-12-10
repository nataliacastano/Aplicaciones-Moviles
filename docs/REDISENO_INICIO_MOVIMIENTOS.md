# Rediseño de Inicio y movimientos económicos

Primer paso del rediseño de la interfaz. Se reutiliza lo existente: base de datos por empresa, sincronización, alertas, calendario, visor de adjuntos, escáner de documentos y registro rápido.

## Inicio

Orden de las secciones:

1. **Barra superior:** «Inicio» y la campana de alertas. La campana usa el mismo cálculo que «Avisos» del menú, así que nunca cuenta una alerta dos veces.
2. **Resumen general:** «X servicios/proyectos · X trabajadores asignados».
   - Servicios/proyectos: los que están en estado `ACTIVO`.
   - Trabajadores: personas distintas, en activo, con una asignación o un turno vigente en un servicio activo.
3. **Requiere tu atención:** solo aparece si hay alertas. Agrupa por tipo y urgencia, con un máximo de tres filas, y ofrece «Ver todas las alertas» cuando hay más de tres.
4. **Acciones rápidas:** cuadrícula de 2 × 2.
   - Nuevo servicio.
   - Añadir trabajador.
   - Registrar movimiento.
   - Registro rápido desde ordenador: la misma función de antes, sin cambios.
5. **Próximos eventos:** tres fechas pendientes del calendario existente (`dueItems`) y el enlace «Ver calendario».
6. **Resumen económico:** ingresos, gastos y balance del mes actual, solo con movimientos **registrados**, y el enlace «Ver movimientos».

El parte diario pasa al menú lateral, junto a «Movimientos».

## Movimientos

- **Tabla:** se sigue usando la tabla `movimientos`. No hay migración ni nuevas colecciones de Firestore.
- **Movimiento general:** es un movimiento sin servicio ni proyecto asociado. Se guarda con `projectId = 0` (`GENERAL_MOVEMENT_PROJECT_ID`).
- **Categorías fijas:** se guardan por código.
  - Se conservan los códigos anteriores: `MATERIALES`, `PERSONAL`, `TRANSPORTE`, `SUMINISTROS`, `OTRO` e `INGRESO` (este último pasa a mostrarse como «Otros ingresos»).
  - Los emojis solo se usan para mostrar la categoría.
- **Categorías personalizadas:**
  - Se guardan en `SharedPreferences` por empresa y también dentro de cada movimiento.
  - Así aparecen en otros dispositivos en cuanto se sincroniza un movimiento que las usa.
  - No se duplican por mayúsculas, tildes o espacios.
- **Justificantes:** son adjuntos `MOVIMIENTO`.
  - Las fotos se guardan como `FOTO`, sin recorte; los PDF, como `DOCUMENTO`.
  - Al editar o eliminar solo se borra un archivo si ninguna otra ficha lo usa.
- **Exportación:**
  - Excel con los movimientos filtrados.
  - ZIP con el Excel y una carpeta por movimiento.
  - Ambos se pueden guardar con el selector de Android (dispositivo o Drive) o compartir.
- **Ficha del proyecto:** el acceso «Movimientos» abre la misma lista, filtrada por ese proyecto. No hay copias de los registros.

## Gasto registrado frente a coste calculado

| Cálculo | Qué incluye | Dónde se ve |
| --- | --- | --- |
| Resumen económico de Inicio | Solo movimientos registrados (dinero cobrado o pagado) | Inicio |
| `HomeUiState.gastos`, estadísticas y economía de cada servicio | Además, los costes calculados de horas y materiales, sin duplicar `PERSONAL`/`MATERIALES` | Estadísticas y ficha de cada servicio |

El segundo cálculo no se ha modificado.
