package br.com.lume

import java.io.File

/** Devices with little memory, up to 1.5 GB, also have a modest GPU: on them the screen moves with fewer frames. */
val smallDevice: Boolean by lazy { runCatching { File("/proc/meminfo").useLines { isSmall(it.first()) } }.getOrDefault(false) }

/** [line] is the first one of /proc/meminfo, such as "MemTotal:  996352 kB". */
fun isSmall(line: String) = Regex("""^MemTotal:\s+(\d+) kB""").find(line)?.let { it.groupValues[1].toLong() < 1_572_864 } ?: false
