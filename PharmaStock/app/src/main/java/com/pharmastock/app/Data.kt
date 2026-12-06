package com.pharmastock.app

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** One batch = same active ingredient + company + expiry date. */
@Entity(
    tableName = "items",
    indices = [Index(value = ["nameKey", "companyKey", "expiry"], unique = true)]
)
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,          // active ingredient
    val company: String,
    val expiry: String,        // ISO yyyy-MM-dd
    val quantity: Int,
    val nameKey: String = norm(name),
    val companyKey: String = norm(company),
)

fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")

@Dao
interface ItemDao {
    @Query("SELECT * FROM items ORDER BY expiry ASC, name ASC")
    fun all(): Flow<List<Item>>

    @Query("SELECT * FROM items ORDER BY expiry ASC, name ASC")
    suspend fun snapshot(): List<Item>

    @Query("SELECT * FROM items WHERE nameKey=:n AND companyKey=:c AND expiry=:e LIMIT 1")
    suspend fun find(n: String, c: String, e: String): Item?

    @Query("SELECT * FROM items WHERE id=:id")
    suspend fun byId(id: Long): Item?

    @Insert suspend fun insert(i: Item): Long
    @Update suspend fun update(i: Item)
    @Query("DELETE FROM items WHERE id IN (:ids)") suspend fun delete(ids: List<Long>)
}

@Database(entities = [Item::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): ItemDao
    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(c: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, "pharma.db")
                .build().also { inst = it }
        }
    }
}

/** All stock rules live here so they stay in one place. */
class Repo(private val dao: ItemDao) {
    val items = dao.all()

    /** Add stock: same drug+company+expiry adds to the existing batch, otherwise a new batch. */
    suspend fun add(name: String, company: String, expiry: String, qty: Int) {
        val ex = dao.find(norm(name), norm(company), expiry)
        if (ex != null) dao.update(ex.copy(quantity = ex.quantity + qty))
        else dao.insert(Item(name = name.trim(), company = company.trim(), expiry = expiry, quantity = qty))
    }

    /** Change quantity by delta; removes the batch when it reaches 0. */
    suspend fun adjust(item: Item, delta: Int) {
        val q = item.quantity + delta
        if (q <= 0) dao.delete(listOf(item.id)) else dao.update(item.copy(quantity = q))
    }

    suspend fun delete(ids: List<Long>) = dao.delete(ids)

    /** Edit; if the new identity matches another batch they are combined. */
    suspend fun edit(old: Item, name: String, company: String, expiry: String, qty: Int) {
        val clash = dao.find(norm(name), norm(company), expiry)
        if (clash != null && clash.id != old.id) {
            dao.update(clash.copy(quantity = clash.quantity + qty))
            dao.delete(listOf(old.id))
        } else {
            dao.update(old.copy(name = name.trim(), company = company.trim(), expiry = expiry,
                quantity = qty, nameKey = norm(name), companyKey = norm(company)))
        }
    }

    /** Manual combine: sums quantities of the selected batches into the first one (same drug expected). */
    suspend fun merge(ids: List<Long>) {
        val rows = ids.mapNotNull { dao.byId(it) }
        if (rows.size < 2) return
        val target = rows.minByOrNull { it.expiry }!!   // keep the earliest expiry so nothing is hidden
        dao.update(target.copy(quantity = rows.sumOf { it.quantity }))
        dao.delete(rows.filter { it.id != target.id }.map { it.id })
    }

    /** Separate: move `qty` units to a new batch with a different company/expiry. */
    suspend fun split(item: Item, qty: Int, company: String, expiry: String) {
        if (qty <= 0 || qty > item.quantity) return
        add(item.name, company, expiry, qty)
        if (qty == item.quantity && !(norm(company) == item.companyKey && expiry == item.expiry)) dao.delete(listOf(item.id))
        else if (qty < item.quantity) dao.update(item.copy(quantity = item.quantity - qty))
    }

    suspend fun snapshot() = dao.snapshot()
}
