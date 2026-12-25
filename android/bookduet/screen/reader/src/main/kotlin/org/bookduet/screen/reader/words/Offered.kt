package org.bookduet.screen.reader.words

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** A dictionary the reader can fetch. */
data class Offered(val from: String, val to: String, val bytes: Long) {
    val id: String get() = "$from-$to"
    val address: HttpUrl get() = "$Releases/$id.zip".toHttpUrl()

    companion object {
        /**
         * Made from Wiktionary, WordNet and other free word lists, under CC BY-SA 4.0. Each one says in itself what it
         * is made of, and the app shows that.
         */
        private const val Releases = "https://github.com/DanielGregorini/koreader-dicts/releases/latest/download"

        /** What is there: a pair of languages, and its size in tenths of a megabyte. */
        private val Sizes = """
        en-ru:62 de-de:342 en-en:953 ru-ru:476 ru-en:107 de-en:133 de-ru:71 en-de:66 fr-fr:747 fr-en:139
        en-fr:64 es-es:117 es-en:126 en-es:153 it-it:65 it-en:122 en-it:142 pt-pt:81 pt-en:112 en-pt:149
        pl-pl:131 pl-en:129 en-pl:154 nl-nl:296 nl-en:92 en-nl:135 uk-en:29 en-uk:26 cs-cs:57 cs-en:45
        en-cs:31 sv-en:42 en-sv:39 da-en:14 en-da:24 nb-en:14 en-nb:22 fi-en:273 en-fi:179 el-el:189 el-en:72
        en-el:138 hu-en:47 en-hu:36 ro-en:91 en-ro:127 bg-en:21 en-bg:37 tr-tr:150 tr-en:86 en-tr:26 ar-ar:29
        ar-en:92 en-ar:123 ja-ja:88 ja-en:145 en-ja:154 ko-ko:54 ko-en:52 en-ko:25 zh-zh:55 zh-en:165
        en-zh:152 la-en:52 en-la:16
        """.trimIndent()

        private const val Tenth = 100_000L

        val All: List<Offered> = Sizes.split(' ', '\n').map { one ->
            val (pair, size) = one.split(':')
            Offered(pair.substringBefore('-'), pair.substringAfter('-'), size.toLong() * Tenth)
        }
    }
}
