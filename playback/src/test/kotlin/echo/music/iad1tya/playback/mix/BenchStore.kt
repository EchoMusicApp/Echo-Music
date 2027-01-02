package echo.music.iad1tya.playback.mix

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.lang.reflect.Modifier

/**
 * Keeps the bench's analyses on disk (a song takes 10 s to analyse, a blend 3 s to render): plain
 * values, lists, enums and the analyser's data classes, field by field.
 */
internal object BenchStore {
  private val unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe

  fun <T> cached(dir: File, key: String, make: () -> T): T {
    val f = File(dir, key.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".bin")
    if (f.exists()) runCatching {
      @Suppress("UNCHECKED_CAST")
      return DataInputStream(f.inputStream().buffered()).use { read(it) } as T
    }
    val v = make()
    dir.mkdirs()
    val tmp = File(dir, f.name + "." + ProcessHandle.current().pid())
    DataOutputStream(tmp.outputStream().buffered()).use { write(it, v) }
    if (!tmp.renameTo(f)) tmp.delete()
    return v
  }

  private fun fields(c: Class<*>) = generateSequence(c) { it.superclass }.takeWhile { it != Any::class.java }
    .flatMap { it.declaredFields.asSequence() }.filter { !Modifier.isStatic(it.modifiers) }.toList()

  private fun write(o: DataOutputStream, v: Any?) {
    when (v) {
      null -> o.writeByte(0)
      is Boolean -> { o.writeByte(1); o.writeBoolean(v) }
      is Int -> { o.writeByte(2); o.writeInt(v) }
      is Long -> { o.writeByte(3); o.writeLong(v) }
      is Float -> { o.writeByte(4); o.writeFloat(v) }
      is Double -> { o.writeByte(5); o.writeDouble(v) }
      is String -> { o.writeByte(6); val b = v.toByteArray(); o.writeInt(b.size); o.write(b) }
      is Enum<*> -> { o.writeByte(7); o.writeUTF(v.declaringJavaClass.name); o.writeUTF(v.name) }
      is List<*> -> { o.writeByte(8); o.writeInt(v.size); v.forEach { write(o, it) } }
      is FloatArray -> { o.writeByte(9); o.writeInt(v.size); v.forEach { o.writeFloat(it) } }
      is DoubleArray -> { o.writeByte(10); o.writeInt(v.size); v.forEach { o.writeDouble(it) } }
      is LongArray -> { o.writeByte(11); o.writeInt(v.size); v.forEach { o.writeLong(it) } }
      is IntArray -> { o.writeByte(12); o.writeInt(v.size); v.forEach { o.writeInt(it) } }
      else -> {
        require(!v.javaClass.name.startsWith("java.")) { v.javaClass.name }
        o.writeByte(13)
        o.writeUTF(v.javaClass.name)
        fields(v.javaClass).forEach { f -> f.isAccessible = true; write(o, f.get(v)) }
      }
    }
  }

  private fun read(i: DataInputStream): Any? =
    when (val t = i.readByte().toInt()) {
      0 -> null
      1 -> i.readBoolean()
      2 -> i.readInt()
      3 -> i.readLong()
      4 -> i.readFloat()
      5 -> i.readDouble()
      6 -> String(ByteArray(i.readInt()).also { i.readFully(it) })
      7 -> { val c = Class.forName(i.readUTF()); val n = i.readUTF(); c.enumConstants.first { (it as Enum<*>).name == n } }
      8 -> List(i.readInt()) { read(i) }
      9 -> FloatArray(i.readInt()) { i.readFloat() }
      10 -> DoubleArray(i.readInt()) { i.readDouble() }
      11 -> LongArray(i.readInt()) { i.readLong() }
      12 -> IntArray(i.readInt()) { i.readInt() }
      13 -> {
        val c = Class.forName(i.readUTF())
        val v = unsafe.allocateInstance(c)
        for (f in fields(c)) {
          val x = read(i)
          val at = unsafe.objectFieldOffset(f)
          when (f.type) {
            Boolean::class.javaPrimitiveType -> unsafe.putBoolean(v, at, x as Boolean)
            Int::class.javaPrimitiveType -> unsafe.putInt(v, at, x as Int)
            Long::class.javaPrimitiveType -> unsafe.putLong(v, at, x as Long)
            Float::class.javaPrimitiveType -> unsafe.putFloat(v, at, x as Float)
            Double::class.javaPrimitiveType -> unsafe.putDouble(v, at, x as Double)
            else -> unsafe.putObject(v, at, x)
          }
        }
        v
      }
      else -> error("tag $t")
    }
}
