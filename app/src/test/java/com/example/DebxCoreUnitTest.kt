package com.example

import com.example.debx.core.distro.TarExtractor
import com.example.debx.core.model.PolicyAction
import com.example.debx.core.model.XenusScope
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebxCoreUnitTest {

    @Test
    fun `tar gz backup and extraction preserves files and computes valid sha256`() {
        val tempRoot = createTempDirectoryCompat("debx_tar_test")
        val srcDir = File(tempRoot, "src").apply { mkdirs() }
        val dstDir = File(tempRoot, "dst")
        val archive = File(tempRoot, "debian-backup.tar.gz")

        try {
            File(srcDir, "etc").mkdirs()
            File(srcDir, "etc/hostname").writeText("debian-arm64\n")
            File(srcDir, "usr/bin").mkdirs()
            File(srcDir, "usr/bin/hello.sh").apply {
                writeText("#!/bin/sh\necho hi\n")
                setExecutable(true)
            }

            val backupResult = TarExtractor.createTarGzBackup(srcDir, archive)
            assertTrue(backupResult.isSuccess)
            assertTrue(archive.length() > 0L)

            val sha = TarExtractor.computeSha256(archive)
            assertEquals(64, sha.length)
            assertEquals(sha, TarExtractor.computeSha256(archive))

            val extractResult = TarExtractor.extractTarArchive(archive, dstDir)
            assertTrue(extractResult.isSuccess)
            assertEquals(2, extractResult.getOrThrow())
            assertEquals("debian-arm64\n", File(dstDir, "etc/hostname").readText())
            assertEquals("#!/bin/sh\necho hi\n", File(dstDir, "usr/bin/hello.sh").readText())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `tar extractor rejects path traversal entries`() {
        val tempRoot = createTempDirectoryCompat("debx_tar_sec")
        val archive = File(tempRoot, "malicious.tar.gz")
        val dstDir = File(tempRoot, "dst")

        try {
            val header = ByteArray(512)
            val pathBytes = "../../escape.txt".toByteArray(Charsets.UTF_8)
            pathBytes.copyInto(header, 0)
            "0000644\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 100)
            "0000000\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 108)
            "0000000\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 116)
            "00000000004\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 124)
            "00000000000\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 136)
            for (i in 148 until 156) header[i] = ' '.code.toByte()
            header[156] = '0'.code.toByte()
            var sum = 0
            for (b in header) sum += (b.toInt() and 0xFF)
            String.format("%06o\u0000 ", sum).toByteArray(Charsets.US_ASCII).copyInto(header, 148)

            val payload = ByteArray(512)
            "test".toByteArray(Charsets.UTF_8).copyInto(payload, 0)

            val baos = ByteArrayOutputStream()
            GZIPOutputStream(baos).use { gz ->
                gz.write(header)
                gz.write(payload)
                gz.write(ByteArray(1024))
            }
            archive.writeBytes(baos.toByteArray())

            val result = TarExtractor.extractTarArchive(archive, dstDir)
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is SecurityException)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `xenus scopes cover all six security domains`() {
        assertEquals(6, XenusScope.entries.size)
        assertTrue(XenusScope.entries.all { it.defaultAction == PolicyAction.ALLOW })
    }

    private fun createTempDirectoryCompat(prefix: String): File {
        return java.nio.file.Files.createTempDirectory(prefix).toFile()
    }
}
