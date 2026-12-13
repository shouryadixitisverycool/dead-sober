package dev.deadsober.core.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Types
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Room driver backed by sqlite-jdbc so unit tests can run on hosts whose
 * Robolectric build does not ship a native SQLite library (Linux aarch64).
 */
internal class JdbcSqliteDriver : SQLiteDriver {
    private val memoryName = "dead_sober_${System.nanoTime()}"
    private val lock = ReentrantLock()

    override fun open(fileName: String): SQLiteConnection {
        Class.forName("org.sqlite.JDBC")
        val url = if (fileName == ":memory:" || fileName.contains(":memory:")) {
            "jdbc:sqlite:file:$memoryName?mode=memory&cache=shared"
        } else {
            "jdbc:sqlite:$fileName"
        }
        val connection = lock.withLock { DriverManager.getConnection(url) }
        connection.createStatement().use { statement ->
            statement.execute("PRAGMA busy_timeout = 3000")
        }
        return JdbcSqliteConnection(connection, lock)
    }
}

private class JdbcSqliteConnection(
    private val connection: Connection,
    private val lock: ReentrantLock,
) : SQLiteConnection {
    override fun prepare(sql: String): SQLiteStatement = lock.withLock {
        val trimmed = sql.trim()
        val head = trimmed.take(16).uppercase()
        if (
            head.startsWith("BEGIN") ||
            head.startsWith("END") ||
            head.startsWith("COMMIT") ||
            head.startsWith("ROLLBACK")
        ) {
            return@withLock TransactionStatement(connection, trimmed, lock)
        }
        JdbcSqliteStatement(connection.prepareStatement(trimmed), lock)
    }

    override fun close() {
        lock.withLock { connection.close() }
    }
}

private class TransactionStatement(
    private val connection: Connection,
    private val sql: String,
    private val lock: ReentrantLock,
) : SQLiteStatement {
    override fun step(): Boolean = lock.withLock {
        try {
            connection.createStatement().use { statement -> statement.execute(sql) }
        } catch (error: SQLException) {
            if (!sql.startsWith("ROLLBACK", ignoreCase = true)) {
                throw IllegalStateException(error.message, error)
            }
        }
        false
    }

    override fun bindBlob(index: Int, value: ByteArray) = Unit
    override fun bindDouble(index: Int, value: Double) = Unit
    override fun bindLong(index: Int, value: Long) = Unit
    override fun bindText(index: Int, value: String) = Unit
    override fun bindNull(index: Int) = Unit
    override fun getBlob(index: Int): ByteArray = ByteArray(0)
    override fun getDouble(index: Int): Double = 0.0
    override fun getLong(index: Int): Long = 0L
    override fun getText(index: Int): String = ""
    override fun isNull(index: Int): Boolean = true
    override fun getColumnCount(): Int = 0
    override fun getColumnName(index: Int): String = ""
    override fun getColumnType(index: Int): Int = DATA_NULL
    override fun reset() = Unit
    override fun clearBindings() = Unit
    override fun close() = Unit
}

private const val DATA_INTEGER = 1
private const val DATA_FLOAT = 2
private const val DATA_TEXT = 3
private const val DATA_BLOB = 4
private const val DATA_NULL = 5

private class JdbcSqliteStatement(
    private val statement: PreparedStatement,
    private val lock: ReentrantLock,
) : SQLiteStatement {
    private var result: ResultSet? = null
    private var executed = false

    override fun bindBlob(index: Int, value: ByteArray) = locked { statement.setBytes(index, value) }

    override fun bindDouble(index: Int, value: Double) = locked { statement.setDouble(index, value) }

    override fun bindLong(index: Int, value: Long) = locked { statement.setLong(index, value) }

    override fun bindText(index: Int, value: String) = locked { statement.setString(index, value) }

    override fun bindNull(index: Int) = locked { statement.setNull(index, Types.NULL) }

    override fun getBlob(index: Int): ByteArray = locked { resultSet().getBytes(index + 1) ?: ByteArray(0) }

    override fun getDouble(index: Int): Double = locked { resultSet().getDouble(index + 1) }

    override fun getLong(index: Int): Long = locked { resultSet().getLong(index + 1) }

    override fun getText(index: Int): String = locked { resultSet().getString(index + 1) ?: "" }

    override fun isNull(index: Int): Boolean = locked {
        val current = resultSet()
        current.getObject(index + 1)
        current.wasNull()
    }

    override fun getColumnCount(): Int = locked {
        ensureResult().metaData.columnCount
    }

    override fun getColumnName(index: Int): String = locked {
        ensureResult().metaData.getColumnName(index + 1)
    }

    override fun getColumnType(index: Int): Int = locked {
        val sqlType = ensureResult().metaData.getColumnType(index + 1)
        when (sqlType) {
            Types.NULL -> DATA_NULL
            Types.INTEGER, Types.BIGINT, Types.SMALLINT, Types.TINYINT, Types.BIT, Types.BOOLEAN ->
                DATA_INTEGER
            Types.FLOAT, Types.REAL, Types.DOUBLE, Types.NUMERIC, Types.DECIMAL ->
                DATA_FLOAT
            Types.BLOB, Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY ->
                DATA_BLOB
            else -> DATA_TEXT
        }
    }

    override fun step(): Boolean = locked {
        val existing = result
        if (existing != null) return@locked existing.next()
        if (executed) return@locked false
        val hasResult = statement.execute()
        executed = true
        if (!hasResult) return@locked false
        val opened = statement.resultSet
        result = opened
        opened.next()
    }

    override fun reset() = locked {
        result?.close()
        result = null
        executed = false
    }

    override fun clearBindings() = locked {
        statement.clearParameters()
    }

    override fun close() = locked {
        result?.close()
        statement.close()
    }

    private fun ensureResult(): ResultSet {
        result?.let { return it }
        if (!executed) {
            val hasResult = statement.execute()
            executed = true
            if (hasResult) result = statement.resultSet
        }
        return result ?: error("SQLite statement has no result set")
    }

    private fun resultSet(): ResultSet {
        return result ?: error("SQLite statement has no current row")
    }

    private fun <T> locked(block: () -> T): T {
        return lock.withLock {
            try {
                block()
            } catch (error: SQLException) {
                throw IllegalStateException(error.message, error)
            }
        }
    }
}
