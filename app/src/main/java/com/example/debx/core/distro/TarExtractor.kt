package com.example.debx.core.distro

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

object TarExtractor {

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            var read = input.read(buffer)
            while (read >= 0) {
                if (read > 0) digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Extracts a .tar or .tar.gz archive safely into [targetDir] with path-traversal protection.
     * Note: .tar.xz archives require a native or third-party XZ decoder and are explicitly rejected
     * with an explanatory error rather than silently failing.
     */
    fun extractTarArchive(
        archiveFile: File,
        targetDir: File,
        onProgress: (extractedFiles: Int) -> Unit = {}
    ): Result<Int> {
        return runCatching {
            val lowerName = archiveFile.name.lowercase()
            if (lowerName.endsWith(".xz") || lowerName.endsWith(".txz")) {
                error("XZ decompression (.tar.xz) is not yet bundled in DEBX native runtime. Import or download a .tar.gz or .tar rootfs archive.")
            }
            if (!targetDir.exists()) targetDir.mkdirs()

            val rawStream = BufferedInputStream(FileInputStream(archiveFile))
            val stream: InputStream = if (isGzipStream(rawStream)) {
                GZIPInputStream(rawStream)
            } else {
                rawStream
            }

            stream.use { input ->
                extractTarStream(input, targetDir, onProgress)
            }
        }
    }

    private fun isGzipStream(stream: BufferedInputStream): Boolean {
        stream.mark(2)
        val b0 = stream.read()
        val b1 = stream.read()
        stream.reset()
        return b0 == 0x1f && b1 == 0x8b
    }

    private fun extractTarStream(
        input: InputStream,
        targetDir: File,
        onProgress: (Int) -> Unit
    ): Int {
        val canonicalRoot = targetDir.canonicalFile
        val header = ByteArray(512)
        var count = 0
        var paxNextPath: String? = null

        while (true) {
            val readHeader = readFully(input, header)
            if (readHeader < 512 || isZeroBlock(header)) break

            val rawName = readAsciiString(header, 0, 100)
            val prefix = readAsciiString(header, 345, 155)
            val mode = parseOctal(header, 100, 8)
            val size = parseOctal(header, 124, 12)
            val typeFlag = header[156].toInt().toChar()

            val combinedPath = paxNextPath ?: if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
            paxNextPath = null

            when (typeFlag) {
                'x', 'g', 'L' -> {
                    val data = readExactBytes(input, size)
                    skipPadding(input, size)
                    if (typeFlag == 'L') {
                        paxNextPath = String(data, Charsets.UTF_8).trimEnd('\u0000', '\n')
                    } else if (typeFlag == 'x') {
                        paxNextPath = parsePaxPath(String(data, Charsets.UTF_8))
                    }
                    continue
                }
            }

            val cleanRelative = combinedPath.trim()
                .removePrefix("./")
                .trimStart('/')
            if (cleanRelative.isEmpty() || cleanRelative == ".") {
                skipDataAndPadding(input, size)
                continue
            }
            if (cleanRelative.split('/', '\\').any { it == ".." }) {
                skipDataAndPadding(input, size)
                throw SecurityException("Blocked tar path traversal entry: $combinedPath")
            }

            val outFile = File(canonicalRoot, cleanRelative).canonicalFile
            if (!outFile.path.startsWith(canonicalRoot.path + File.separator) &&
                outFile.path != canonicalRoot.path
            ) {
                skipDataAndPadding(input, size)
                throw SecurityException("Blocked tar path traversal entry: $combinedPath")
            }

            when (typeFlag) {
                '5' -> {
                    outFile.mkdirs()
                    skipDataAndPadding(input, size)
                }
                '2', '1' -> {
                    // Symlinks / hardlinks inside rootfs are recorded as metadata marker if not root-mounted
                    val linkTarget = readAsciiString(header, 157, 100)
                    outFile.parentFile?.mkdirs()
                    if (!outFile.exists()) {
                        // Store lightweight symlink descriptor only if target isn't writable as OS symlink
                        runCatching {
                            android.system.Os.symlink(linkTarget, outFile.absolutePath)
                        }.onFailure {
                            File(outFile.parentFile, ".${outFile.name}.debx_link").writeText(linkTarget)
                        }
                    }
                    skipDataAndPadding(input, size)
                }
                '0', '\u0000' -> {
                    outFile.parentFile?.mkdirs()
                    BufferedOutputStream(FileOutputStream(outFile)).use { out ->
                        copyBytes(input, out, size)
                    }
                    skipPadding(input, size)
                    if ((mode and 0b001_000_000L) != 0L) {
                        outFile.setExecutable(true, true)
                    }
                    count++
                    if (count % 25 == 0) onProgress(count)
                }
                else -> {
                    skipDataAndPadding(input, size)
                }
            }
        }
        onProgress(count)
        return count
    }

    fun createTarGzBackup(sourceDir: File, outputArchive: File): Result<Long> {
        return runCatching {
            outputArchive.parentFile?.mkdirs()
            GZIPOutputStream(BufferedOutputStream(FileOutputStream(outputArchive))).use { gzipOut ->
                writeDirectoryToTar(sourceDir, sourceDir, gzipOut)
                // Two 512-byte zero blocks mark end of tar archive
                gzipOut.write(ByteArray(1024))
            }
            outputArchive.length()
        }
    }

    private fun writeDirectoryToTar(rootDir: File, current: File, out: GZIPOutputStream) {
        val children = current.listFiles()?.sortedBy { it.name } ?: return
        val rootPrefix = rootDir.canonicalPath.trimEnd(File.separatorChar) + File.separator
        for (child in children) {
            val relPath = child.canonicalPath
                .removePrefix(rootPrefix)
                .replace(File.separatorChar, '/')
            if (child.isDirectory) {
                val header = buildTarHeader("$relPath/", 0L, '5', 0b111_101_101)
                out.write(header)
                writeDirectoryToTar(rootDir, child, out)
            } else if (child.isFile) {
                val len = child.length()
                val mode = if (child.canExecute()) 0b111_101_101 else 0b110_100_100
                val header = buildTarHeader(relPath, len, '0', mode)
                out.write(header)
                FileInputStream(child).use { input ->
                    val buffer = ByteArray(8192)
                    var n = input.read(buffer)
                    while (n >= 0) {
                        if (n > 0) out.write(buffer, 0, n)
                        n = input.read(buffer)
                    }
                }
                val remainder = (len % 512L).toInt()
                if (remainder != 0) {
                    out.write(ByteArray(512 - remainder))
                }
            }
        }
    }

    private fun buildTarHeader(path: String, size: Long, typeFlag: Char, mode: Int): ByteArray {
        val header = ByteArray(512)
        val pathBytes = path.toByteArray(Charsets.UTF_8)
        val copyLen = minOf(pathBytes.size, 100)
        System.arraycopy(pathBytes, 0, header, 0, copyLen)

        writeOctal(header, 100, 8, mode.toLong())
        writeOctal(header, 108, 8, 0L)
        writeOctal(header, 116, 8, 0L)
        writeOctal(header, 124, 12, size)
        writeOctal(header, 136, 12, System.currentTimeMillis() / 1000L)

        // Checksum field initially spaces
        for (i in 148 until 156) header[i] = ' '.code.toByte()
        header[156] = typeFlag.code.toByte()
        "ustar".toByteArray(Charsets.US_ASCII).copyInto(header, 257)
        "00".toByteArray(Charsets.US_ASCII).copyInto(header, 263)

        var sum = 0
        for (b in header) sum += (b.toInt() and 0xFF)
        val checksumBytes = String.format("%06o\u0000 ", sum).toByteArray(Charsets.US_ASCII)
        checksumBytes.copyInto(header, 148)
        return header
    }

    private fun writeOctal(buffer: ByteArray, offset: Int, length: Int, value: Long) {
        val format = "%0${length - 1}o"
        val str = String.format(format, value).takeLast(length - 1)
        val bytes = str.toByteArray(Charsets.US_ASCII)
        bytes.copyInto(buffer, offset)
        buffer[offset + length - 1] = 0
    }

    private fun parsePaxPath(paxData: String): String? {
        for (line in paxData.lineSequence()) {
            val idx = line.indexOf(" path=")
            if (idx != -1) {
                return line.substring(idx + 6).trim()
            }
        }
        return null
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
        }
        return total
    }

    private fun readExactBytes(input: InputStream, size: Long): ByteArray {
        val len = size.toInt().coerceAtMost(1024 * 1024)
        val buf = ByteArray(len)
        readFully(input, buf)
        return buf
    }

    private fun copyBytes(input: InputStream, out: BufferedOutputStream, size: Long) {
        var remaining = size
        val buffer = ByteArray(8192)
        while (remaining > 0) {
            val toRead = minOf(remaining, buffer.size.toLong()).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read < 0) break
            out.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun skipDataAndPadding(input: InputStream, size: Long) {
        var remaining = size
        val buffer = ByteArray(4096)
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (read < 0) break
            remaining -= read
        }
        skipPadding(input, size)
    }

    private fun skipPadding(input: InputStream, size: Long) {
        val rem = (size % 512L).toInt()
        if (rem != 0) {
            val pad = 512 - rem
            val buf = ByteArray(pad)
            readFully(input, buf)
        }
    }

    private fun isZeroBlock(block: ByteArray): Boolean = block.all { it == 0.toByte() }

    private fun readAsciiString(buf: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val max = offset + length
        while (end < max && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, Charsets.UTF_8)
    }

    private fun parseOctal(buf: ByteArray, offset: Int, length: Int): Long {
        val raw = readAsciiString(buf, offset, length).trim()
        if (raw.isEmpty()) return 0L
        return raw.toLongOrNull(8) ?: 0L
    }
}
