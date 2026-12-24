package com.whalebeat.tv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * 麦动 KTV 的 TS 源不是坏文件：前 512 字节是迅雷/酷狗系的加密头（末尾带 THUNDERCRYP3 /
 * HHCMUSECRYP1 / HHCMUSECRYP2 签名），正文按固定大小的“段”（常见 8KB）切分，其中若干段
 * （第 firstEncryptedSegment 段，以及之后每 interval 段中的一段）用 AES/ECB/NoPadding 加密。
 * 直接交给硬解会看到每 ~512KB 出现一片花屏/融化（其实是密文被当成 H.264 数据）。
 *
 * 这里做成流式 DataSource：边下边读边解密（只解那 1/64 的加密段，开销可忽略），
 * 对 ExoPlayer 暴露出一条干净、可按任意逻辑位置 seek 的 TS 流。解密协议移植自
 * maidong-ktv 的 TsDecryptor（THUNDER/HHC 密钥表与段索引规则一致）。
 */
@OptIn(UnstableApi::class)
internal class KtvTsDataSource(private val upstream: DataSource) : DataSource {

    private var headerLoaded = false
    private var prefixSize = 0
    private var encrypted = false
    private var segmentSize = 8192
    private var firstEncrypted = 0
    private var interval = 0
    private var cipher: Cipher? = null

    private var opened = false
    private var skipInBuf = 0
    private var nextSegIndex = 0L
    private var buf: ByteArray = EMPTY
    private var bufPos = 0
    private var eof = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        if (!headerLoaded) {
            readHeader(dataSpec)
            headerLoaded = true
        }
        val logicalPos = dataSpec.position
        val alignedLogical = if (encrypted) (logicalPos / segmentSize) * segmentSize else logicalPos
        skipInBuf = (logicalPos - alignedLogical).toInt()
        val physicalPos = prefixSize + alignedLogical
        val adjustedLength = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            C.LENGTH_UNSET.toLong()
        } else {
            dataSpec.length + (logicalPos - alignedLogical)
        }
        val adjusted = dataSpec.buildUpon()
            .setPosition(physicalPos)
            .setLength(adjustedLength)
            .build()
        val length = upstream.open(adjusted)
        opened = true
        eof = false
        buf = EMPTY
        bufPos = 0
        nextSegIndex = alignedLogical / segmentSize
        // 返回逻辑总长度（相对本次请求的位置），方便 ExoPlayer 计算可 seek 范围
        if (length == C.LENGTH_UNSET.toLong()) return C.LENGTH_UNSET.toLong()
        val logicalLength = length - (logicalPos - alignedLogical)
        return logicalLength.coerceAtLeast(0)
    }

    private fun readHeader(dataSpec: DataSpec) {
        val probe = ByteArray(512)
        var read = 0
        upstream.open(
            dataSpec.buildUpon()
                .setPosition(0)
                .setLength(probe.size.toLong())
                .build()
        )
        try {
            while (read < probe.size) {
                val n = upstream.read(probe, read, probe.size - read)
                if (n == C.RESULT_END_OF_INPUT) break
                read += n
            }
        } finally {
            runCatching { upstream.close() }
        }
        if (read < 12 || probe[0] == 0x47.toByte()) {
            // 明文 TS：从 0 开始
            prefixSize = 0
            encrypted = false
            return
        }
        val signature = String(probe, 500, 12, Charsets.US_ASCII)
        val table = when (signature) {
            "THUNDERCRYP3" -> THUNDER_KEYS
            "HHCMUSECRYP1" -> HHC1_KEYS
            "HHCMUSECRYP2" -> HHC2_KEYS
            else -> null
        }
        if (table == null) {
            // 未知格式：按旧逻辑跳过 512 字节前缀直接透传
            prefixSize = 512
            encrypted = false
            return
        }
        val segKb = probe.u8(452)
        val mode = probe.u8(453)
        val iv = probe.u8(454)
        val first = probe.u8(457)
        val keyIndex = probe.u8(53) and 0x0f
        if (segKb <= 0 || mode != 0) {
            prefixSize = 512
            encrypted = false
            return
        }
        val key = table[keyIndex].hexToBytes()
        cipher = Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        }
        prefixSize = 512
        encrypted = true
        segmentSize = segKb * 1024
        firstEncrypted = first
        interval = iv
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (bufPos >= buf.size) {
            if (eof) return C.RESULT_END_OF_INPUT
            if (!loadNextSegment()) return C.RESULT_END_OF_INPUT
        }
        // 跳过上次 open 时落在段中间的部分
        if (skipInBuf > 0) {
            val skip = minOf(skipInBuf, buf.size - bufPos)
            bufPos += skip
            skipInBuf -= skip
            if (bufPos >= buf.size) return read(buffer, offset, length)
        }
        val n = minOf(length, buf.size - bufPos)
        System.arraycopy(buf, bufPos, buffer, offset, n)
        bufPos += n
        return n
    }

    private fun loadNextSegment(): Boolean {
        val raw = ByteArray(segmentSize)
        var count = 0
        while (count < segmentSize) {
            val n = upstream.read(raw, count, segmentSize - count)
            if (n == C.RESULT_END_OF_INPUT) break
            if (n > 0) count += n
        }
        if (count <= 0) {
            eof = true
            return false
        }
        val segIndex = nextSegIndex++
        bufPos = 0
        val c = cipher
        if (encrypted && c != null && shouldDecrypt(segIndex)) {
            val encLen = count - (count % 16)
            if (encLen > 0) {
                val plain = c.doFinal(raw, 0, encLen)
                buf = if (encLen == count) plain else plain + raw.copyOfRange(encLen, count)
            } else {
                buf = raw.copyOf(count)
            }
        } else {
            buf = if (count == segmentSize) raw else raw.copyOf(count)
        }
        return buf.isNotEmpty()
    }

    private fun shouldDecrypt(index: Long): Boolean {
        if (interval == 0) return true
        return index == firstEncrypted.toLong() ||
            (index > firstEncrypted && index % interval == 1L)
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        if (opened) {
            opened = false
            runCatching { upstream.close() }
        }
        buf = EMPTY
        bufPos = 0
    }

    private fun ByteArray.u8(index: Int): Int = this[index].toInt() and 0xff

    private fun String.hexToBytes(): ByteArray {
        require(length % 2 == 0)
        return ByteArray(length / 2) { i ->
            Integer.parseInt(substring(i * 2, i * 2 + 2), 16).toByte()
        }
    }

    private companion object {
        val EMPTY = ByteArray(0)

        val THUNDER_KEYS = arrayOf(
            "c6d3cdd0f1ebf5ded4d7d3cebbd3dad2cecdd0b8deaccbead2c5cac3c2dba6ac",
            "f5deebd8d3ced7b9dad2d3d8d0bcd9f6cbd7c9c2cab1d0f0a6f8d0afd0d3b9d4",
            "c3d4d7b2c2d5aaeecbd3b7dcbcc6b4f4b7d4b2b2fed5e0cbd3d5b2d7c6b7cef3",
            "b6bdaea7ced2d2b4aac1bbd3cbc8b7d6aacbbdaecbd4cbb5f9daddc0cecbe4d7",
            "d7d3d4dde8cedaf3c7b4cbddd2d3aee7f5d6d6b2d2aed0c9cbcddbb2ddf0e6c9",
            "b4d3d3b0d9d6cbe2e2aeaea2d6b8c7b2c3c9e5bbd6d9c7bcaee2d2dababac1b2",
            "d9d6cbe2e2aeaea2d6b2c7b2c3e0e5bbd6d9c7bcaee2d2dababad6b2d3d3b1bb",
            "e2aeaea2d69dc7b2c35fe5bbd6d9c7bcaee2d2dababac2b2d3d3d9bbd6cbe2f0",
            "97bbecd2fab782f0c1d0f6b3bab2c8a9dec7d0ec62fdf8b1d3d2cebccef5c4dd",
            "eadcd4eecad6d3bec7ae81fde6badcd7eecf98d3c1f6d1cefac8d4c2b6d2c4c6",
            "e7bed4c1b5fdd8bcbfd7d0c867d3cbcbd1d4d1d6d4d8e1c8c4c7d1d6eedee1c8",
            "f2b1c8bdbbd4cfeff1b0d0f0d3cbddd4cec492d8d3c2b3e1daedb5fdb1bcf0d0",
            "d3cdd2d6d2f5d1dc81c1b3ba90eec2ee81cecece90c5fdc4ceb2d4cdc4bbd5f5",
            "f5cbaee0b9c9e8cafafae5bfcdcebccef5acc3c4b9d6bccdfadcc3f5bfd6b6d2",
            "d6d3c3b7dcdad2f4b7d6b3c3fedca3f4baccd2c2eeecf3e3b7c3cabdfefcbfab",
            "e0b4e4f8b8c9c9d3a3a5cfdad2cab5d2f3a6dbf3d6bfd2bfaecbcba5cec5bcc3",
        )

        val HHC1_KEYS = arrayOf(
            "d7cad2d3d3b1e0d0d4cfcbc5bbb0b5f3d1d6d4d7a7aec3d4b6b2bad4f8bbf5b6",
            "d3cfd2d0b2b6d5d2bbf8dfb2babacebec3c3b4fdb7d7d6d7b8f7aed3c9c2d3ce",
            "cec4babde1b1f5bbc9b6d3b6edf8ebf8ceb2c5b2aabbf3bbc8d6d3d0cbd2d1c5",
            "f6f8dad0d4d0b6d3f2c5f8d0b5b7c7d3dcbad7e0bdb0c8c1f7aecaa6b6d6d0d4",
            "d4b1d2d7bbd8d3d3ceced7b2b4bdd3bbd1d6d4d6a7aebbd8ced1bed4e1a7fdf2",
            "d3d3d3eec7b9d6d2ddb1c1b2ced4d3b1cabbdad8d3b7cacedaf2c7c5d7d7b0c6",
            "d6d7b9c3aed3dbbbc7d4c6b9f3bbe4dbd6b8d6c6aeb8bee4d3d4b8d0ebdab8d0",
            "d0aabbaecbbad2d2f9cdd4e0b2b6c0b2bbf8f1bbd0babdbfd0cddac9d6b2d6d0",
            "d7b1b0b6d3a5b2f8cabec3c9b3d3f4f7ceced3d3dededadac7c7cad1f3f3c2d4",
            "f8c3d3c6c0c0b9c8d6f1b1e7b8d5d4c7bbdfbbd0b6d2cac8f8b2abe7bad7d4b4",
            "d6bbd2d5aebcb2feb2b2d7d2bbbbd3d4bcd6d4b5baaabbc2d6c8cec6aacbaaa9",
            "aee2c0ebd2b6d6d6d4f8aeaed0ced2d2ccded4d4c3b3b5c0f1dcc2f1c3b5c6d3",
            "cbb4b2dcb3d3bbb2c6d0d3d7dfc4e2d3cacbbeceaef9d8cab6d3c3d0f8fbcfa2",
            "aee1c0cfd2d6d6ced4aeaee4c0d2d2b2f1d4d4aecbc0c0cec0f1f1cad4bcc3d0",
            "bebad0c4b4f5a2d1bad7d7d3ced3d3d0d2cfd4cad4c4bbc2b1cec9b5f0caabdc",
            "bda2dee4d2bbd7cbe0d8d3f9d7d2d4d2e3b2bbd4d2b2cab9d4bbd3dbb7d3c6c6",
        )

        val HHC2_KEYS = arrayOf(
            "b1b4d6d6f8f3aeaed5cab5b5dfc2d8c0b9cbb4b2fac0e6bbd6c9cdbfaefaf6c9",
            "c0dac9c9d5c9d3d3dfcfebebc1cdd6d6eeacaeaec3d2cbc9f1e2c0fad3bfbfb6",
            "d5b5b7bddfc0b2abc7d6b4c4faf7cbaad6d3ceb2c6c3e5bbb9d2d5ced9b2dfc5",
            "a8f8bfcdc1d6d7b7eedae4a3cacacacaebebebebd0c7c1c3d0bfb7f7b1cac9ce",
            "ced7d5d6aaf4dfc6d6c6d2c8aee4f2a8cacdc0d2c6e2fbb2d2cab6b1d4c6f8f8",
            "f8f8f8f8c8b1b1c4a1b8dcd3d6d6d6d6aeaeaeaecac7c5b1b5bfadb0b6b6b6b6",
            "c3b5cecbedc3b4e3cbcbd5b2e3e3bdbbcab6b6caa4e0f8a4d5d2c3d5dfb2eddf",
            "e1cbf2b8b8b4c7d4eff8a7f2b3bcc0c4b5d7efdac7cac0cda7aea1e2b3cdc1d6",
            "b6b9c7d4dba5fcf2b1b3beb9f8c7c3fab4d4b1d3ecf2a9c3c8c1cab2f1a6a6bb",
            "d9aef8fbcebebed5b4c3c3dfb6d2b6cec3b2f8b4c7b7b9d6c9f2faaed6b1c0d3",
            "c8d2b9d7a1f2cae3d3c1bed2c3b8fcb2d3d3cab9dadab3fab9b5bfd6fad0c9ae",
            "a6dad9aec7d0d0c8fce9d5a5d6d3d6c6d0daaee4d4bcb7c6add2d1dfc4b0cab9",
            "d2b6b8cebbfed1e1d6cad2b6d3aebbfeb5d6cacab1d3afaecebdb5cae1d9b1af",
            "d3e4aed0b6c9cab6f8c6c7f8b3b6ced2cbf8bde6d6d1cac7aef8a4bfd7d6b5b9",
            "b9bebec2fafcfcc3b4ceb4ceceaaceaad6c9d6c9aecfaecfc8c6c8c6abc6abc6",
            "f8f8dff8c7c9d2b7fcc6b2a5c8d6b9c4cbaecab1d6c9c9c6aec6cfe4b1d5b1b4",
        )
    }
}