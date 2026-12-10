package ru.nto.guestmanagement.mobile.testing

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

class FakeServer : AutoCloseable {
    class Stored(
        val id: Long,
        val author: String,
        val fullName: String,
        val phone: String,
        val organization: String?,
        val purpose: String,
        val validFrom: String,
        val validTo: String,
        var status: String,
        var comment: String?,
        val createdAt: String,
        var updatedAt: String,
    )

    private val lock = Any()
    private val requests = mutableListOf<Stored>()
    private var nextId = 1L

    val employees = ConcurrentHashMap<String, String>()

    val log = CopyOnWriteArrayList<String>()

    @Volatile var failAll = false

    @Volatile var delayMs = 0L

    @Volatile var nextFieldErrors: Map<String, String>? = null

    @Volatile var lastCreateBody: String? = null

    var clock: () -> LocalDateTime = { LocalDateTime.of(2026, 10, 14, 9, 0) }

    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newCachedThreadPool()
        createContext("/") { exchange -> exchange.use { handle(it) } }
        start()
    }

    val url: String get() = "http://127.0.0.1:${server.address.port}"

    fun count(entry: String): Int = log.count { it == entry }

    fun add(
        author: String,
        fullName: String,
        validFrom: String,
        validTo: String,
        status: String = "PENDING",
        phone: String = "+79991234567",
        organization: String? = null,
        purpose: String = "Встреча с сотрудником",
        comment: String? = null,
    ): Long = synchronized(lock) {
        val now = stamp(clock())
        val id = nextId++
        requests += Stored(
            id, author, fullName, phone, organization, purpose, validFrom, validTo, status, comment, now, now,
        )
        id
    }

    fun decide(id: Long, status: String, comment: String? = null) = synchronized(lock) {
        val stored = requests.first { it.id == id }
        stored.status = status
        stored.comment = comment
        stored.updatedAt = stamp(clock().plusMinutes(5))
    }

    fun remove(id: Long) = synchronized(lock) { requests.removeAll { it.id == id } }

    override fun close() {
        server.stop(0)
        (server.executor as? java.util.concurrent.ExecutorService)?.shutdownNow()
    }

    private fun handle(ex: HttpExchange) {
        val method = ex.requestMethod
        val path = ex.requestURI.path
        val query = ex.requestURI.rawQuery
        log += "$method $path" + (query?.let { "?$it" } ?: "")
        val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
        if (delayMs > 0) Thread.sleep(delayMs)
        if (failAll) return respond(ex, 500, """{"error":"Internal error"}""")

        val parts = path.trim('/').split('/')
        if (parts.size < 3 || parts[0] != "api") return respond(ex, 404, error("Not found"))
        val code = parts[1]
        if (!Regex("^[A-Za-z0-9]{4}$").matches(code)) return respond(ex, 400, error("Invalid code format"))
        val name = employees[code] ?: return respond(ex, 401, error("Unauthorized"))

        when {
            parts.size == 3 && parts[2] == "auth" && method == "GET" ->
                respond(ex, 200, JSONObject().put("name", name).toString())
            parts.size == 3 && parts[2] == "requests" && method == "GET" -> list(ex, code, query)
            parts.size == 3 && parts[2] == "requests" && method == "POST" -> create(ex, code, body)
            parts.size == 4 && parts[2] == "requests" && method == "GET" -> details(ex, code, parts[3])
            parts.size == 5 && parts[2] == "requests" && parts[4] == "cancel" && method == "POST" ->
                cancel(ex, code, parts[3])
            else -> respond(ex, 404, error("Not found"))
        }
    }

    private fun list(ex: HttpExchange, code: String, query: String?) {
        val status = query?.split('&')?.firstOrNull { it.startsWith("status=") }?.substringAfter('=')
        if (status != null && status !in STATUSES) return respond(ex, 400, error("Invalid status"))
        val items = synchronized(lock) {
            requests.filter { it.author == code && (status == null || it.status == status) }
                .sortedWith(compareBy({ it.validFrom }, { it.id }))
        }
        val array = JSONArray()
        items.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("fullName", it.fullName)
                    .put("validFrom", it.validFrom)
                    .put("validTo", it.validTo)
                    .put("status", it.status),
            )
        }
        respond(ex, 200, array.toString())
    }

    private fun create(ex: HttpExchange, code: String, body: String) {
        lastCreateBody = body
        nextFieldErrors?.let { errors ->
            nextFieldErrors = null
            return respond(ex, 400, JSONObject().put("errors", JSONObject(errors as Map<*, *>)).toString())
        }
        val json = JSONObject(body)
        val phone = json.getString("phone")
        val from = json.getString("validFrom")
        val to = json.getString("validTo")
        val id = synchronized(lock) {
            val duplicate = requests.any {
                it.author == code && it.phone == phone && it.status in ACTIVE && from < it.validTo && it.validFrom < to
            }
            if (duplicate) null else add(
                author = code,
                fullName = json.getString("fullName"),
                validFrom = from,
                validTo = to,
                phone = phone,
                organization = if (json.isNull("organization")) null else json.getString("organization"),
                purpose = json.getString("purpose"),
            )
        } ?: return respond(ex, 409, error("Duplicate request"))
        respond(ex, 201, detailsJson(find(code, id)!!))
    }

    private fun details(ex: HttpExchange, code: String, rawId: String) {
        val stored = rawId.toLongOrNull()?.let { find(code, it) } ?: return respond(ex, 404, error("Request not found"))
        respond(ex, 200, detailsJson(stored))
    }

    private fun cancel(ex: HttpExchange, code: String, rawId: String) {
        val stored = rawId.toLongOrNull()?.let { find(code, it) } ?: return respond(ex, 404, error("Request not found"))
        synchronized(lock) {
            if (stored.status != "PENDING") return respond(ex, 409, error("Invalid status transition"))
            stored.status = "CANCELLED"
            stored.updatedAt = stamp(clock().plusMinutes(1))
        }
        respond(ex, 200, detailsJson(stored))
    }

    private fun find(code: String, id: Long): Stored? =
        synchronized(lock) { requests.firstOrNull { it.id == id && it.author == code } }

    private fun detailsJson(it: Stored): String = JSONObject()
        .put("id", it.id)
        .put("fullName", it.fullName)
        .put("phone", it.phone)
        .put("organization", it.organization ?: JSONObject.NULL)
        .put("purpose", it.purpose)
        .put("validFrom", it.validFrom)
        .put("validTo", it.validTo)
        .put("status", it.status)
        .put("comment", it.comment ?: JSONObject.NULL)
        .put("createdAt", it.createdAt)
        .put("updatedAt", it.updatedAt)
        .toString()

    private fun error(message: String) = JSONObject().put("error", message).toString()

    private fun respond(ex: HttpExchange, status: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private companion object {
        val STATUSES = setOf("PENDING", "APPROVED", "REJECTED", "CANCELLED")
        val ACTIVE = setOf("PENDING", "APPROVED")
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
        fun stamp(value: LocalDateTime): String = value.format(STAMP)
    }
}
