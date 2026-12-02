// Android's org.json is only a stub in JVM tests. These classes come before it on the test classpath and
// offer the calls the label model makes, with the same signatures, so its JSON code runs unchanged.
// shortcut: no parsing and no type conversion; add org.json:json as a test dependency if tests need those.
package org.json

class JSONObject {
    private val values = LinkedHashMap<String, Any?>()

    fun put(name: String, value: Any?) = apply { values[name] = value }
    fun put(name: String, value: Boolean) = apply { values[name] = value }
    fun put(name: String, value: Int) = apply { values[name] = value }
    fun put(name: String, value: Long) = apply { values[name] = value }
    fun put(name: String, value: Double) = apply { values[name] = value }

    fun has(name: String) = name in values
    fun remove(name: String): Any? = values.remove(name)
    fun optString(name: String): String = optString(name, "")
    fun optString(name: String, fallback: String): String = values[name] as? String ?: fallback
    fun optBoolean(name: String): Boolean = optBoolean(name, false)
    fun optBoolean(name: String, fallback: Boolean): Boolean = values[name] as? Boolean ?: fallback
    fun optInt(name: String): Int = optInt(name, 0)
    fun optInt(name: String, fallback: Int): Int = (values[name] as? Number)?.toInt() ?: fallback
    fun optLong(name: String): Long = optLong(name, 0L)
    fun optLong(name: String, fallback: Long): Long = (values[name] as? Number)?.toLong() ?: fallback
    fun optDouble(name: String): Double = optDouble(name, Double.NaN)
    fun optDouble(name: String, fallback: Double): Double = (values[name] as? Number)?.toDouble() ?: fallback
    fun optJSONObject(name: String): JSONObject? = values[name] as? JSONObject
    fun optJSONArray(name: String): JSONArray? = values[name] as? JSONArray

    /** For comparing two objects in tests. */
    override fun equals(other: Any?) = other is JSONObject && other.values == values
    override fun hashCode() = values.hashCode()
    override fun toString() = values.toString()
}

class JSONArray {
    private val values = ArrayList<Any?>()

    fun put(value: Any?) = apply { values.add(value) }
    fun length() = values.size
    fun getJSONObject(index: Int) = values[index] as JSONObject
    fun optJSONArray(index: Int): JSONArray? = values.getOrNull(index) as? JSONArray
    fun optString(index: Int): String = values.getOrNull(index) as? String ?: ""

    override fun equals(other: Any?) = other is JSONArray && other.values == values
    override fun hashCode() = values.hashCode()
    override fun toString() = values.toString()
}
