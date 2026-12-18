package com.example.gestorempresa.ui.home

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.gestorempresa.data.local.HomeMovement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Normalizer
import java.util.Locale

/**
 * Categoría de un movimiento económico.
 * [id] es lo que se guarda en la base de datos (`movimientos.category`). Para las categorías fijas es un
 * código estable (MATERIALES, PERSONAL…); para las personalizadas es el propio nombre que escribió el usuario.
 * El emoji solo es una ayuda visual: nunca se guarda ni se usa para comparar.
 */
data class MovementCategory(val id: String, val label: String, val emoji: String, val income: Boolean, val custom: Boolean = false) {
    val display: String get() = "$emoji $label"
}

/** Movimientos generales de la empresa, sin servicio ni proyecto asociado. */
const val GENERAL_MOVEMENT_PROJECT_ID = 0L

/**
 * Gastos predefinidos. Se conservan los códigos que ya usaban las versiones anteriores (MATERIALES,
 * PERSONAL, TRANSPORTE, SUMINISTROS y OTRO), así los movimientos guardados siguen apareciendo con su
 * categoría y las estadísticas que distinguen PERSONAL y MATERIALES no cambian.
 */
val expenseMovementCategories = listOf(
    MovementCategory("MATERIALES", "Materiales y productos", "🧱", income = false),
    MovementCategory("PERSONAL", "Personal", "👷", income = false),
    MovementCategory("TRANSPORTE", "Transporte", "🚚", income = false),
    MovementCategory("SUBCONTRATACIONES", "Subcontrataciones", "🤝", income = false),
    MovementCategory("EQUIPAMIENTO", "Herramientas y equipos", "🛠️", income = false),
    MovementCategory("SERVICIOS_EXTERNOS", "Servicios externos", "💡", income = false),
    MovementCategory("OTRO", "Otros gastos", "📦", income = false)
)

/** Ingresos predefinidos. «INGRESO» era el valor que guardaban todos los ingresos anteriores: pasa a ser «Otros ingresos». */
val incomeMovementCategories = listOf(
    MovementCategory("VENTAS", "Ventas", "🛍️", income = true),
    MovementCategory("COBROS_CLIENTES", "Cobros de clientes", "🧰", income = true),
    MovementCategory("INGRESO", "Otros ingresos", "💰", income = true)
)

private const val CUSTOM_EMOJI = "🏷️"

// Historical codes remain readable without offering them for new movements.
private val historicalCategories = listOf(
    MovementCategory("ALQUILERES", "Alquileres", "🏢", false),
    MovementCategory("SUMINISTROS", "Suministros", "💡", false),
    MovementCategory("LIMPIEZA", "Limpieza", "🧹", false),
    MovementCategory("PUBLICIDAD", "Publicidad", "📢", false),
    MovementCategory("MANTENIMIENTO", "Mantenimiento", "🔧", false),
    MovementCategory("SERVICIOS", "Servicios", "🧰", true),
    MovementCategory("DEVOLUCIONES", "Devoluciones y reembolsos", "💸", true)
)

/** Clave para comparar categorías sin tener en cuenta mayúsculas, tildes ni espacios repetidos. */
fun movementCategoryKey(value: String): String = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

/** Limpia el texto de una categoría nueva: sin espacios sobrantes y con la primera letra en mayúscula. */
fun cleanCategoryName(value: String): String = value.trim().replace(Regex("\\s+"), " ").take(40)
    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.forLanguageTag("es-ES")) else it.toString() }

private fun builtIn(income: Boolean) = if (income) incomeMovementCategories else expenseMovementCategories

/** Busca una categoría fija por su código o por su nombre visible. */
private fun findBuiltIn(value: String, income: Boolean? = null): MovementCategory? {
    val key = movementCategoryKey(value)
    if (key.isEmpty()) return null
    val all = expenseMovementCategories + incomeMovementCategories + historicalCategories
    val candidates = if (income == null) all else all.filter { it.income == income }
    val alias = when (key) { "materiales" -> "MATERIALES"; "equipos" -> "EQUIPAMIENTO"; else -> null }
    return candidates.firstOrNull { it.id == alias || movementCategoryKey(it.id) == key || movementCategoryKey(it.label) == key }
}

/** Categoría para mostrar un valor guardado; los valores desconocidos se tratan como personalizados. */
fun movementCategoryOf(id: String, income: Boolean): MovementCategory =
    findBuiltIn(id, income) ?: findBuiltIn(id)
        ?: MovementCategory(id.trim().ifBlank { if (income) "INGRESO" else "OTRO" }, cleanCategoryName(id).ifBlank { if (income) "Otros ingresos" else "Otros gastos" },
            CUSTOM_EMOJI, income, custom = true)

/** Nombre visible de una categoría guardada (sin emoji), por ejemplo para el Excel. */
fun movementCategoryLabel(id: String, income: Boolean): String = movementCategoryOf(id, income).label

/**
 * Categorías que se ofrecen para un tipo de movimiento: primero las fijas y después las personalizadas
 * (guardadas por el usuario o ya usadas en movimientos anteriores, también los sincronizados desde otro móvil).
 * No hay duplicados aunque cambien las mayúsculas, las tildes o los espacios.
 */
fun availableMovementCategories(income: Boolean, movements: List<HomeMovement> = emptyList(), saved: List<String> = emptyList()): List<MovementCategory> {
    val fixed = builtIn(income)
    val taken = (expenseMovementCategories + incomeMovementCategories)
        .flatMapTo(mutableSetOf()) { listOf(movementCategoryKey(it.id), movementCategoryKey(it.label)) }
    val custom = (saved.asSequence() + movements.asSequence().filter { it.income == income }.map { it.category })
        .map(::cleanCategoryName).filter(String::isNotBlank)
        .filter { movementCategoryKey(it) !in taken }
        .distinctBy(::movementCategoryKey)
        .sortedBy(::movementCategoryKey)
        .map { MovementCategory(it, it, CUSTOM_EMOJI, income, custom = true) }
        .toList()
    return fixed + custom
}

/**
 * Convierte lo que escribe el usuario en el valor que se guardará. Si ya existe una categoría equivalente
 * («seguros», «Seguros », «Ségúros») se reutiliza la existente en lugar de crear otra.
 */
fun resolveMovementCategory(text: String, income: Boolean, available: List<MovementCategory>): String? {
    val clean = cleanCategoryName(text)
    if (clean.isBlank()) return null
    val key = movementCategoryKey(clean)
    return available.firstOrNull { movementCategoryKey(it.id) == key || movementCategoryKey(it.label) == key }?.id
        ?: findBuiltIn(clean, income)?.id
        ?: clean
}

/** true si la categoría guardada pertenece al tipo indicado (las personalizadas valen para el tipo con que se usaron). */
fun categoryFitsType(id: String, income: Boolean, available: List<MovementCategory>): Boolean =
    available.any { movementCategoryKey(it.id) == movementCategoryKey(id) }

/**
 * Categorías personalizadas de una empresa, guardadas en el móvil (como las plantillas de mensajes).
 * No hace falta una tabla nueva ni cambiar la sincronización: la categoría también viaja dentro de cada
 * movimiento, de modo que en otro dispositivo aparece en cuanto se sincroniza un movimiento que la usa.
 */
class MovementCategoryStore(context: Context, companyId: Long) {
    private val prefs = context.applicationContext.getSharedPreferences("categorias_movimientos_$companyId", Context.MODE_PRIVATE)
    private val expenses = MutableStateFlow(load(false))
    private val incomes = MutableStateFlow(load(true))

    fun categories(income: Boolean): StateFlow<List<String>> = (if (income) incomes else expenses).asStateFlow()

    /** Guarda una categoría nueva si no existía ya otra equivalente. */
    fun add(income: Boolean, name: String) {
        val clean = cleanCategoryName(name)
        if (clean.isBlank() || findBuiltIn(clean) != null) return
        val current = load(income)
        if (current.any { movementCategoryKey(it) == movementCategoryKey(clean) }) return
        val updated = (current + clean).sortedBy(::movementCategoryKey)
        prefs.edit().putString(key(income), updated.joinToString("\n")).apply()
        (if (income) incomes else expenses).value = updated
    }

    private fun load(income: Boolean): List<String> =
        prefs.getString(key(income), null).orEmpty().split('\n').map(String::trim).filter(String::isNotBlank)

    private fun key(income: Boolean) = if (income) "ingresos" else "gastos"
}

@Composable
fun rememberMovementCategoryStore(companyId: Long): MovementCategoryStore {
    val context = LocalContext.current
    return remember(companyId) { MovementCategoryStore(context, companyId) }
}
